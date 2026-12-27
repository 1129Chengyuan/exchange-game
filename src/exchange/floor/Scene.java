package exchange.floor;

import java.util.List;

/** One station of the firm, open for business: the player's class does its real job for a day, and makes or loses money. See docs/floor.md. */
public abstract class Scene {
    public static final List<String> DAYS = List.of("Monday", "Tuesday", "Wednesday", "Thursday", "Friday");

    /** The set this station belongs to, "1" to "8". Also the scene's id. */
    public abstract String set();
    /** Name on the map, one or two words, such as "Prices". */
    public abstract String station();
    /** What happens, such as "The headline". */
    public abstract String title();
    /** Two or three short sentences: the job, how it earns money, and what can cost money. */
    public abstract String about();
    /** The class to look at when it goes badly, without ".java". */
    public abstract String file();
    /** Levels whose code can run here, earliest first. The latest one passed is used. */
    public abstract List<String> levels();
    /** What's different about each of the five days, one short sentence each. */
    public abstract List<String> days();

    /** A weak version to watch in a demo: a folder in levels/wrong/floor-<set>, and the day it struggles on. */
    public abstract String struggle();
    public abstract int struggleDay();

    /** Runs the player's code for shift.day (1 to 5) and records everything the page will show. */
    public abstract void play(Shift shift) throws Exception;
}
