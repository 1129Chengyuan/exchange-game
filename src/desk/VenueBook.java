package desk;

import java.util.List;

/** What one exchange is offering right now. Traders call an exchange a venue. */
public record VenueBook(
        String venue,           // the exchange's name, such as "North"
        int fee,                // tenths of a cent for each share, so 3 means 0.3 cents. Can be negative
        List<PriceLevel> bids,  // waiting buyers, highest price first. You sell to these
        List<PriceLevel> asks   // waiting sellers, lowest price first. You buy from these
) {}
