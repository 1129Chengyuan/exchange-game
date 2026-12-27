package desk;

/** One change to an order. It's a class, not a record, so there are no (): a.next */
public final class Amendment {
    public final int number;   // 1 for the first change to the order, 2 for the second, and so on
    public final String text;  // what changed, such as "price up"
    public Amendment next;     // the one after this, or null for the last. You can change it

    public Amendment(int number, String text) {
        this.number = number;
        this.text = text;
    }

    @Override public String toString() { return "#" + number + " " + text; }
}
