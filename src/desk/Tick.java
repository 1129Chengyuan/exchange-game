package desk;

/** A price seen on an exchange. */
public record Tick(
        long millis,   // when, in milliseconds since the market opened
        String venue,  // which exchange, such as "NYSE"
        int price      // in cents, so 2505 means 25.05
) {}
