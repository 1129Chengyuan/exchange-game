package exchange.ide;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Plain-English help for the library methods this game leans on, with what each one costs. */
final class Help {
    private Help() {}

    /** params is the usual parameter names, since the library's class files don't keep them. */
    record Entry(String params, String text, String cost) {}

    private static final Map<String, Entry> ALL = new HashMap<>();

    /** Lines of: Type.method | parameter names | what it does | cost */
    private static final String TABLE = """
        List.of | elements | A list that can never change. Calling add on it throws. | O(n)
        List.get | index | The element at this position, counting from 0. | O(1) for ArrayList
        List.set | index, element | Replaces the element at this position and returns the old one. | O(1) for ArrayList
        List.add | index, element | Adds to the end, or at a position if you give one. | O(1) at the end, O(n) elsewhere
        List.addAll | elements | Adds every element of another collection to the end. | O(size of the other)
        List.remove | index | Removes by position if you pass an int, or the first equal object otherwise. For a List<Long> or List<Integer>, check which one you're calling. | O(n)
        List.removeIf | filter | Removes every element the test is true for. Safe where removing inside a for-each loop is not. | O(n)
        List.contains | o | True if some element equals this one. Looks at each in turn. | O(n)
        List.indexOf | o | Position of the first equal element, or -1. | O(n)
        List.size | | How many elements there are. Python's len(). | O(1)
        List.isEmpty | | True if there is nothing in it. | O(1)
        List.sort | comparator | Sorts in place. Equal elements keep their order. Pass null for natural order. | O(n log n)
        List.subList | from, to | A view of part of the list, like a[from:to] but not a copy. | O(1)
        List.getFirst | | The first element. Throws if the list is empty. | O(1)
        List.getLast | | The last element. Throws if the list is empty. Python's a[-1]. | O(1)
        List.removeFirst | | Removes and returns the first element. Everything else shifts down in an ArrayList. | O(n) for ArrayList
        List.removeLast | | Removes and returns the last element. Python's a.pop(). | O(1)
        List.copyOf | elements | A copy that can never change. | O(n)
        List.clear | | Removes everything. | O(n)
        List.stream | | Starts a pipeline of map, filter and so on. | O(1)
        List.toArray | array | Copies the elements into an array. | O(n)
        Collection.size | | How many elements there are. Python's len(). | O(1)
        Collection.isEmpty | | True if there is nothing in it. | O(1)
        Collection.add | element | Adds an element. |
        Collection.contains | o | True if some element equals this one. |
        Collection.remove | o | Removes one equal element and says whether it found one. |
        Collection.removeIf | filter | Removes every element the test is true for. Safe where removing inside a for-each loop is not. | O(n) or more
        Collection.stream | | Starts a pipeline of map, filter and so on. | O(1)
        Map.get | key | The value for this key, or null if there is none. Putting that null into an int throws. | O(1) for HashMap, O(log n) for TreeMap
        Map.put | key, value | Stores a value, replacing any old one, which it returns. | O(1) for HashMap, O(log n) for TreeMap
        Map.getOrDefault | key, defaultValue | The value for this key, or the default if there is none. Doesn't store anything. | O(1) for HashMap, O(log n) for TreeMap
        Map.containsKey | key | True if the key is present. Python's key in d. | O(1) for HashMap, O(log n) for TreeMap
        Map.containsValue | value | True if some key has this value. Looks at all of them. | O(n)
        Map.remove | key | Removes the key and returns its value, or null if it wasn't there. | O(1) for HashMap, O(log n) for TreeMap
        Map.putIfAbsent | key, value | Stores the value only if the key has none. Returns the old value or null. | O(1) for HashMap, O(log n) for TreeMap
        Map.computeIfAbsent | key, makeValue | Returns the value, creating and storing it first if it's missing. Python's defaultdict. | O(1) for HashMap, O(log n) for TreeMap
        Map.computeIfPresent | key, change | Replaces the value if there is one. Returning null removes the key. | O(1) for HashMap, O(log n) for TreeMap
        Map.compute | key, change | Works out a new value from the old one, which is null if missing. | O(1) for HashMap, O(log n) for TreeMap
        Map.merge | key, value, combine | Stores the value, or combines it with the old one. merge(k, 1, Integer::sum) counts things. | O(1) for HashMap, O(log n) for TreeMap
        Map.keySet | | The keys, as a live view: removing from it removes from the map. | O(1)
        Map.values | | The values, as a live view. | O(1)
        Map.entrySet | | Key and value pairs, to loop over. Python's d.items(). | O(1)
        Map.size | | How many keys there are. | O(1)
        Map.isEmpty | | True if there are no keys. | O(1)
        Map.forEach | action | Runs the action for each key and value. | O(n)
        Map.of | key, value | A map that can never change. | O(n)
        TreeMap.firstKey | | The smallest key. Throws if the map is empty. | O(log n)
        TreeMap.lastKey | | The largest key. Throws if the map is empty. | O(log n)
        TreeMap.firstEntry | | The entry with the smallest key, or null if the map is empty. | O(log n)
        TreeMap.lastEntry | | The entry with the largest key, or null if the map is empty. | O(log n)
        TreeMap.pollFirstEntry | | Removes and returns the entry with the smallest key, or null. | O(log n)
        TreeMap.pollLastEntry | | Removes and returns the entry with the largest key, or null. | O(log n)
        TreeMap.floorKey | key | The largest key that is this or below, or null. | O(log n)
        TreeMap.ceilingKey | key | The smallest key that is this or above, or null. | O(log n)
        TreeMap.floorEntry | key | The entry with the largest key that is this or below, or null. | O(log n)
        TreeMap.ceilingEntry | key | The entry with the smallest key that is this or above, or null. | O(log n)
        TreeMap.lowerKey | key | The largest key strictly below this, or null. | O(log n)
        TreeMap.higherKey | key | The smallest key strictly above this, or null. | O(log n)
        TreeMap.headMap | toKey, inclusive | A live view of the keys below this one. | O(1), then O(log n) per lookup
        TreeMap.tailMap | fromKey, inclusive | A live view of the keys from this one up. | O(1), then O(log n) per lookup
        TreeMap.descendingMap | | A live view in the opposite order. | O(1)
        Entry.getKey | | The key of this pair. | O(1)
        Entry.getValue | | The value of this pair. | O(1)
        Entry.setValue | value | Changes the value inside the map itself. | O(1)
        PriorityQueue.offer | element | Adds an element. Python's heappush. | O(log n)
        PriorityQueue.add | element | Same as offer. | O(log n)
        PriorityQueue.peek | | The smallest element without removing it, or null if empty. | O(1)
        PriorityQueue.poll | | Removes and returns the smallest element, or null if empty. Python's heappop. | O(log n)
        PriorityQueue.remove | o | Removes one equal element. It has to search for it first. | O(n)
        PriorityQueue.contains | o | Looks through everything. | O(n)
        PriorityQueue.iterator | | Goes through the elements in no useful order. Only poll gives them sorted. | O(1)
        ArrayDeque.addFirst | element | Adds to the front. | O(1)
        ArrayDeque.addLast | element | Adds to the back. | O(1)
        ArrayDeque.offer | element | Adds to the back. | O(1)
        ArrayDeque.push | element | Adds to the front, for use as a stack. | O(1)
        ArrayDeque.pop | | Removes and returns the front. Throws if empty. | O(1)
        ArrayDeque.poll | | Removes and returns the front, or null if empty. Python's popleft. | O(1)
        ArrayDeque.pollFirst | | Removes and returns the front, or null if empty. | O(1)
        ArrayDeque.pollLast | | Removes and returns the back, or null if empty. | O(1)
        ArrayDeque.peek | | The front without removing it, or null if empty. | O(1)
        ArrayDeque.peekFirst | | The front without removing it, or null if empty. | O(1)
        ArrayDeque.peekLast | | The back without removing it, or null if empty. | O(1)
        ArrayDeque.remove | o | With no argument, removes the front. With one, searches for it. | O(1) at the front, O(n) to search
        Queue.offer | element | Adds to the queue. |
        Queue.poll | | Removes and returns the next element, or null if empty. |
        Queue.peek | | The next element without removing it, or null if empty. |
        Set.add | element | Adds it, and returns false if it was already there. Handy for spotting duplicates. | O(1) for HashSet, O(log n) for TreeSet
        Set.contains | o | True if it's in the set. | O(1) for HashSet, O(log n) for TreeSet
        Set.remove | o | Removes it, and says whether it was there. | O(1) for HashSet, O(log n) for TreeSet
        Set.of | elements | A set that can never change. | O(n)
        TreeSet.first | | The smallest element. Throws if empty. | O(log n)
        TreeSet.last | | The largest element. Throws if empty. | O(log n)
        TreeSet.floor | element | The largest element that is this or below, or null. | O(log n)
        TreeSet.ceiling | element | The smallest element that is this or above, or null. | O(log n)
        Iterator.hasNext | | True if there is another element. | O(1)
        Iterator.next | | Moves on and returns that element. | O(1)
        Iterator.remove | | Removes the element next() just returned. The safe way to remove inside a loop. | O(1) for a map or deque end, O(n) for ArrayList
        Comparator.comparing | key | Orders by whatever the key gives. Python's key=. | O(1)
        Comparator.comparingInt | key | Orders by an int, lowest first, without boxing. | O(1)
        Comparator.comparingLong | key | Orders by a long, lowest first, without boxing. | O(1)
        Comparator.comparingDouble | key | Orders by a double, lowest first, without boxing. | O(1)
        Comparator.reversed | | The opposite order of everything so far in the chain. | O(1)
        Comparator.thenComparing | key | Breaks ties with another key. | O(1)
        Comparator.thenComparingInt | key | Breaks ties with an int. | O(1)
        Comparator.thenComparingLong | key | Breaks ties with a long. | O(1)
        Comparator.reverseOrder | | Largest first. | O(1)
        Comparator.naturalOrder | | Smallest first. | O(1)
        Comparator.compare | a, b | Negative if a comes first, positive if b does, 0 for a tie. | O(1)
        Collections.sort | list | Sorts in place. Equal elements keep their order. | O(n log n)
        Collections.reverse | list | Reverses in place. | O(n)
        Collections.max | elements | The largest element. Throws if empty. | O(n)
        Collections.min | elements | The smallest element. Throws if empty. | O(n)
        Collections.reverseOrder | | Largest first. | O(1)
        Collections.unmodifiableList | list | A read-only view. It still changes when the original does. | O(1)
        Collections.emptyList | | An empty list that can't change. | O(1)
        Arrays.asList | elements | A list backed by the array. It can't grow. | O(1)
        Arrays.sort | array | Sorts in place. | O(n log n)
        Arrays.fill | array, value | Sets every slot to the same value. | O(n)
        Arrays.copyOf | array, length | A copy that is cut short or padded with zeros. | O(n)
        Arrays.copyOfRange | array, from, to | A copy of part of the array. Python's a[from:to]. | O(n)
        Arrays.toString | array | Readable text. Printing an array directly shows only its address. | O(n)
        Arrays.equals | a, b | True if both have equal elements. Using == only checks for the same array. | O(n)
        Arrays.stream | array | Starts a pipeline over the elements. | O(1)
        Objects.equals | a, b | Compares two values that may be null. | O(1)
        Objects.hash | values | One hash code from several values. | O(n)
        Objects.requireNonNull | value | Returns the value, or throws straight away if it is null. | O(1)
        Optional.isPresent | | True if there is a value. | O(1)
        Optional.orElse | other | The value, or this if there is none. | O(1)
        Integer.compare | a, b | Negative, zero or positive. Safer than a - b, which can overflow. | O(1)
        Long.compare | a, b | Negative, zero or positive. Safer than a - b, which can overflow. | O(1)
        Double.compare | a, b | Negative, zero or positive. | O(1)
        Integer.parseInt | text | Text to int. Throws NumberFormatException if it isn't a number. | O(n)
        Long.parseLong | text | Text to long. Throws NumberFormatException if it isn't a number. | O(n)
        Math.min | a, b | The smaller of two. | O(1)
        Math.max | a, b | The larger of two. | O(1)
        Math.abs | value | Distance from zero. | O(1)
        Math.round | value | To the nearest whole number, as a long. | O(1)
        Math.floorMod | a, b | Remainder that is never negative for a positive b, like Python's %. Java's own % can be negative. | O(1)
        Math.floorDiv | a, b | Rounds down, like Python's //. Java's own / rounds toward zero. | O(1)
        Math.ceilDiv | a, b | Whole division that rounds up. | O(1)
        String.equals | other | True if the text is the same. Never compare strings with ==. | O(n)
        String.length | | How many characters. | O(1)
        String.charAt | index | The character at this position. | O(1)
        String.substring | from, to | Part of the text, up to but not including to. | O(n)
        String.split | regex | Cuts the text at each match of a regular expression. | O(n)
        String.format | pattern, values | Fills in %d, %s and %.2f. | O(n)
        String.join | separator, parts | Joins the parts. Python's sep.join(parts). | O(n)
        String.isEmpty | | True if there are no characters. | O(1)
        StringBuilder.append | value | Adds to the end. Much cheaper than += in a loop. | O(length added)
        StringBuilder.toString | | The finished text. | O(n)
        BlockingQueue.put | element | Adds an element, waiting while the queue is full. |
        BlockingQueue.take | | Removes the next element, waiting until there is one. |
        BlockingQueue.poll | timeout, unit | Removes the next element, or returns null, after waiting at most this long. |
        ExecutorService.submit | task | Runs the task on one of the pool's threads. Its exception hides in the Future until you call get. |
        ExecutorService.shutdown | | Takes no new tasks, and lets the ones it has finish. |
        Future.get | | Waits for the result. |
        AtomicInteger.incrementAndGet | | Adds one safely from any thread and returns the new value. | O(1)
        AtomicLong.incrementAndGet | | Adds one safely from any thread and returns the new value. | O(1)
        Lock.lock | | Waits until this thread has the lock. Unlock in a finally block. |
        Lock.unlock | | Lets another thread in. |
        Thread.start | | Runs the thread. Calling run() instead just runs it here. |
        Thread.join | | Waits until that thread has finished. |
        Stream.filter | test | Keeps the elements the test is true for. | O(1), and O(n) when it runs
        Stream.map | change | Turns each element into something else. | O(1), and O(n) when it runs
        Stream.mapToInt | change | Turns each element into an int, which gives you sum(). | O(1), and O(n) when it runs
        Stream.toList | | Runs the pipeline and collects a list that can't change. | O(n)
        Stream.sorted | comparator | Sorts the elements. | O(n log n)
        Stream.forEach | action | Runs the action on each element. | O(n)
        Files.readAllLines | path | Every line of a text file, as a list. | O(size)
        Files.readString | path | The whole file as text. | O(size)
        Files.writeString | path, text, options | Writes text to a file, replacing it unless you pass APPEND. | O(size)
        Files.exists | path | True if there is a file there. | O(1)
        PrintStream.println | value | Prints a line. It appears in the console next to the event that printed it. | slow in a hot loop
        """;

    /** Types whose help is kept under another name. */
    private static final Map<String, List<String>> ALSO = Map.of(
        "TreeMap", List.of("NavigableMap", "SortedMap"), "TreeSet", List.of("NavigableSet", "SortedSet"),
        "ArrayDeque", List.of("Deque", "LinkedList"), "List", List.of("SequencedCollection"));

    static {
        for (String line : TABLE.split("\n")) {
            String[] c = line.split("\\|", -1);
            String[] key = c[0].strip().split("\\.");
            Entry e = new Entry(c[1].strip(), c[2].strip(), c[3].strip());
            ALL.put(key[0] + "." + key[1], e);
            for (String also : ALSO.getOrDefault(key[0], List.of())) ALL.putIfAbsent(also + "." + key[1], e);
        }
    }

    static Entry of(String type, String method) { return ALL.get(type + "." + method); }
    static int size() { return ALL.size(); }

    /** One line for the types themselves. */
    static final Map<String, String> TYPES = Map.ofEntries(
        Map.entry("List", "An ordered collection. Python's list. Create one with new ArrayList<>()."),
        Map.entry("ArrayList", "The everyday list. Fast at the end, slow to insert or remove at the front."),
        Map.entry("LinkedList", "Rarely the right choice. ArrayDeque and ArrayList are almost always faster."),
        Map.entry("Map", "Keys and values. Python's dict. Create one with new HashMap<>()."),
        Map.entry("HashMap", "The everyday map. O(1) lookups, in no particular order."),
        Map.entry("LinkedHashMap", "A HashMap that remembers the order keys were added, like Python's dict."),
        Map.entry("TreeMap", "A map kept sorted by key. O(log n) lookups, and it can find the nearest key."),
        Map.entry("Set", "A collection with no duplicates. Create one with new HashSet<>()."),
        Map.entry("HashSet", "The everyday set. O(1) lookups, in no particular order."),
        Map.entry("TreeSet", "A set kept sorted. O(log n) lookups."),
        Map.entry("PriorityQueue", "Always hands you the smallest element first. Python's heapq, with a comparator instead of a key."),
        Map.entry("ArrayDeque", "A queue that is fast at both ends. Python's collections.deque."),
        Map.entry("Deque", "A queue with two ends. Create one with new ArrayDeque<>()."),
        Map.entry("Queue", "Things waiting in line. Create one with new ArrayDeque<>()."),
        Map.entry("Iterator", "Walks through a collection, and can remove as it goes."),
        Map.entry("Comparator", "Says which of two things comes first."),
        Map.entry("Optional", "A value that may be missing."),
        Map.entry("String", "Text. It never changes, and you compare it with equals."),
        Map.entry("StringBuilder", "Text you can add to cheaply."),
        Map.entry("Integer", "An int as an object, which collections need. Compare with equals, not ==."),
        Map.entry("Long", "A long as an object, which collections need. Compare with equals, not ==."),
        Map.entry("ConcurrentHashMap", "A HashMap that several threads can use at once."),
        Map.entry("ExecutorService", "A group of threads that you hand tasks to."),
        Map.entry("BlockingQueue", "A queue between threads. Taking from an empty one waits."),
        Map.entry("AtomicInteger", "An int that several threads can change safely."),
        Map.entry("AtomicLong", "A long that several threads can change safely."));
}
