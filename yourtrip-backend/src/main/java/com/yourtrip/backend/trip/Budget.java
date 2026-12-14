package com.yourtrip.backend.trip;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.yourtrip.backend.destination.TicketCatalog.Quote;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import com.yourtrip.backend.destination.TicketCatalog.PriceType;

public record Budget(
        @JsonFormat(shape=JsonFormat.Shape.STRING) BigInteger confirmed,
        @JsonFormat(shape=JsonFormat.Shape.STRING) BigInteger minimum,
        List<Missing> missing, Status status) {
    public enum Status { OVER, INCOMPLETE, WITHIN }
    public record Missing(int day, String name, String reason) {}

    public BigInteger total() { return missing.isEmpty() ? confirmed : null; }

    static final class Calculator {
        private BigInteger confirmed = BigInteger.ZERO;
        private BigInteger minimum = BigInteger.ZERO;
        private final List<Missing> missing = new ArrayList<>();

        private record Admission(int day, String group, Long cost, Long minimum) {}
        private final Map<Admission,String> admissions = new HashMap<>();

        void expense(long amount) {
            confirmed = confirmed.add(BigInteger.valueOf(amount));
            minimum = minimum.add(BigInteger.valueOf(amount));
        }

        void activity(int day, String name, Quote quote) {
            // Different Geoapify features can refer to the same admission (site and peak).
            // Match only explicitly linked fares on the same day. Expenses remain independent.
            var ticket = quote.price();
            if (ticket != null && ticket.admissionGroup() != null && !ticket.admissionGroup().isBlank()
                    && quote.priceType() == PriceType.FIXED) {
                var key = new Admission(day,ticket.admissionGroup(),quote.cost(),quote.minimumCost());
                String previous = admissions.putIfAbsent(key,ticket.geoapifyPlaceId());
                if (previous != null && !previous.equals(ticket.geoapifyPlaceId())) return;
            }
            if (quote.cost() != null) {
                expense(quote.cost());
                return;
            }
            if (quote.minimumCost() != null)
                minimum = minimum.add(BigInteger.valueOf(quote.minimumCost()));
            String reason = quote.price()!=null && quote.priceType()==PriceType.UNKNOWN
                    ? "REFERENCE" : switch (quote.priceType()) {
                case FROM, FIXED -> quote.minimumCost() != null ? "FROM" :
                        (quote.price().perPerson() ? "GUESTS" : "UNIT");
                default -> quote.priceType().name();
            };
            missing.add(new Missing(day,name,reason));
        }

        Budget result(long limit) {
            Status status = minimum.compareTo(BigInteger.valueOf(limit)) > 0 ? Status.OVER
                    : missing.isEmpty() ? Status.WITHIN : Status.INCOMPLETE;
            return new Budget(confirmed,minimum,List.copyOf(missing),status);
        }
    }
}
