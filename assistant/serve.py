"""Runs a language model for the game's Ask tab. It reads one JSON request per line and answers with JSON lines.

It never opens a port, and the game starts it with the network blocked. It ends when the game does.
"""
import copy
import json
import os
import queue
import sys
import threading
import time

os.environ["HF_HUB_OFFLINE"] = os.environ["TRANSFORMERS_OFFLINE"] = "1"
os.environ["TOKENIZERS_PARALLELISM"] = "false"

LONGEST = 750  # tokens in one answer
requests = queue.Queue()
newest = 0            # number of the newest request. Older ones give up
asking = 0            # number of the question being answered, or 0
paused = threading.Event()
working = threading.Event()  # set while the processor may be busy
working.set()
turn = threading.Lock()
out = os.fdopen(os.dup(1), "w", buffering=1)
os.dup2(2, 1)         # anything a library prints goes to the error log instead


def say(**message):
    out.write(json.dumps(message) + "\n")
    out.flush()


def listen():
    global newest, asking
    for line in sys.stdin:
        r = json.loads(line)
        if r["do"] == "pause":
            with turn:
                paused.set()
                if not working.is_set():
                    say(quiet=True)
        elif r["do"] == "resume":
            paused.clear()
        else:
            # Reading a level ahead of time never cancels a question. It waits its turn.
            if r["do"] != "warm" or asking != newest:
                newest += 1
            if r["do"] == "ask":
                asking = newest
            r["number"] = newest
            requests.put(r)
    os._exit(0)  # the game is gone


class Replaced(Exception):
    pass


def main():
    global asking
    model_folder = sys.argv[1]
    threading.Thread(target=listen, daemon=True).start()
    import mlx.core as mx
    from mlx_lm import load, stream_generate
    from mlx_lm.models.cache import make_prompt_cache
    from mlx_lm.sample_utils import make_sampler
    model, tokens = load(model_folder)
    sampler = make_sampler(temp=0.0)
    levels = {}  # what the model has already read, so each level is only read once

    def prompt(system, turns):
        return tokens.apply_chat_template([{"role": "system", "content": system}, *turns],
                                          add_generation_prompt=True, enable_thinking=False)

    def check(number):
        if paused.is_set():
            mx.synchronize()  # also waits for what was already sent to the graphics chip
            say(quiet=True)
            while paused.is_set():
                time.sleep(0.05)
        if number != newest:
            raise Replaced

    def read(system, number):
        """The model's state after the system text, which is the same for every question in a level."""
        if system not in levels:
            a, b = prompt(system, [{"role": "user", "content": "A"}]), prompt(system, [{"role": "user", "content": "B"}])
            same = next(i for i, (x, y) in enumerate(zip(a, b)) if x != y)
            cache = make_prompt_cache(model)
            for at in range(0, same, 128):
                check(number)
                model(mx.array(a[at:min(at + 128, same)])[None], cache=cache)
                mx.eval([c.state for c in cache])
            while len(levels) >= 2:
                levels.pop(next(iter(levels)))
            levels[system] = (a[:same], cache)
        start, cache = levels[system]
        return start, copy.deepcopy(cache)

    while True:
        with turn:
            working.clear()
            if paused.is_set():
                say(quiet=True)
        r = requests.get()
        while paused.is_set():
            time.sleep(0.05)
        working.set()
        number = r["number"]
        try:
            check(number)
            if r["do"] == "stop":
                continue
            if r["do"] == "ask":
                say(id=r["id"], state="reading")
            start, cache = read(r["system"], number)
            if r["do"] != "ask":
                continue
            whole = prompt(r["system"], r["turns"])
            if whole[:len(start)] != start:
                raise ValueError("The prompt doesn't start with the level")
            for piece in stream_generate(model, tokens, whole[len(start):], max_tokens=LONGEST, sampler=sampler,
                                         prompt_cache=cache, prefill_step_size=128,
                                         prompt_progress_callback=lambda *_: check(number)):
                check(number)
                if piece.text:
                    say(id=r["id"], text=piece.text)
            say(id=r["id"], done=True, full=piece.finish_reason == "length")
        except Replaced:
            if r["do"] == "ask":
                say(id=r["id"], done=True, stopped=True)
        except Exception as e:  # tell the page, and stay ready for the next question
            print("Assistant:", repr(e), file=sys.stderr, flush=True)
            if r["do"] == "ask":
                say(id=r["id"], done=True, error=str(e) or repr(e))
        finally:
            if r["do"] == "ask" and asking == number:
                asking = 0


main()
