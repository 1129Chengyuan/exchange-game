package desk;

/** The answer from a safety check. Use Verdict.OK or Verdict.no("why") to make one. */
public record Verdict(
        boolean allowed,  // true if the order may go out
        String reason     // why not, in your own words. Empty when it's allowed
) {
    /** The order may go out. */
    public static final Verdict OK = new Verdict(true, "");

    /** The order is refused, for this reason. */
    public static Verdict no(String reason) {
        return new Verdict(false, reason);
    }
}
