import desk.*;
import java.util.*;

/** How everything we hold reacts to the market, always up to date. */
public class Exposure {

    /** model works out the Greeks of one contract. It's slow, so call it only when you must. */
    public Exposure(Model model) {
    }

    /** We now have this many contracts in total. Below 0 if we're short. */
    public void position(Contract contract, int contracts) {
    }

    /** We now own this many shares in total. */
    public void shares(String stock, int shares) {
    }

    /** The newest price of one share, in cents. */
    public void sharePrice(String stock, int price) {
    }

    /** The newest volatility of this contract, in points. */
    public void volatility(Contract contract, double points) {
    }

    /** Everything we hold in this stock, options and shares. */
    public Greeks total(String stock) {
        return Greeks.ZERO;
    }

    /** Only the options of this stock with this expiry. */
    public Greeks expiry(String stock, int expiry) {
        return Greeks.ZERO;
    }

    /** The vega of all options of all stocks. */
    public double vega() {
        return 0;
    }
}
