import desk.*;
import java.util.*;

/** Matches people who want to buy with people who want to sell. */
public class Exchange {

    /** Orders still waiting to trade, oldest first. */
    private final List<Order> buyers = new ArrayList<>();
    private final List<Order> sellers = new ArrayList<>();

    /** Called once for every order. Returns the trade it caused, or an empty list. */
    public List<Trade> submit(Order order) {
        if (order.side() == Side.BUY) {
            return buy(order);
        } else {
            return sell(order);
        }
    }
    
    /** 
     * Private helper method to find the cheapest seller.
     * */
    private Order cheapestSeller() {
        if (sellers.isEmpty()) {
            return null;
        }
        return Collections.min(sellers, Comparator.comparingInt(Order::price));
    }
    
    private Order highestBuyer() {
      if (buyers.isEmpty()) {
          return null;
      }
      return Collections.max(buyers, Comparator.comparingInt(Order::price));
  }


    /** Trades a BUY order with the cheapest waiting seller, or adds it to buyers. */
    private List<Trade> buy(Order order) {
        List<Trade> records = new ArrayList<>();
        int left = order.shares();
        
        while (left > 0) {
            Order best = cheapestSeller();
            if (best == null || best.price() > order.price()) {
                break;
            }
            
            int sharesSold = Math.min(best.shares(), order.shares());
            if (sharesSold == best.shares()) {
                sellers.remove(best);
            } else {
                sellers.set(sellers.indexOf(best), best.withShares(best.shares() - sharesSold));
            }
            
        }
        if (left > 0) {
            buyers.add(order.withShares(left));
        }
        return records;
    }

    /** Trades a SELL order with the highest waiting buyer, or adds it to sellers. */
    private List<Trade> sell(Order order) {
      List<Trade> records = new ArrayList<>();
      int left = order.shares();

      while (left > 0) {
          Order best = highestBuyer();
          if (best == null || best.price() < order.price()) {
              break;
          }

          int sharesSold = Math.min(left, best.shares());
          records.add(new Trade(best.id(), order.id(), best.price(), sharesSold));
          left -= sharesSold;

          if (sharesSold == best.shares()) {
              buyers.remove(best);
          } else {
              buyers.set(buyers.indexOf(best), best.withShares(best.shares() - sharesSold));
          }
      }

      if (left > 0) {
          sellers.add(order.withShares(left));
      }
      return records;
  }

    /** Takes a waiting order off the exchange. Returns true if it was still waiting. */
    public boolean cancel(long id) {
        boolean result = (buyers.removeIf(o -> o.id() == id) || sellers.removeIf(o -> o.id() == id));
        return result;
    }

    /** The highest price any waiting buyer will pay, or 0 if nobody is waiting. */
    public int bestBid() {
        return 0;
    }

    /** The lowest price any waiting seller will accept, or 0 if nobody is waiting. */
    public int bestAsk() {
        return 0;
    }

    /** Trades at any price, best first. Shares that find nobody are dropped. */
    public List<Trade> submitMarket(Order order) {
        return List.of();
    }

    /** Sets the shares a waiting order still wants. Growing sends it to the back of the line at its price. */
    public boolean change(long id, int shares) {
        return false;
    }

    /** The best prices on one side, best first, with all the shares waiting at each. At most `levels` of them. */
    public List<PriceLevel> depth(Side side, int levels) {
        return List.of();
    }
}
