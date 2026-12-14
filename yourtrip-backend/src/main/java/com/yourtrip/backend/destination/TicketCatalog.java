package com.yourtrip.backend.destination;

import java.io.IOException;
import java.net.URI;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

@Service
public class TicketCatalog {
    public enum PriceType { FIXED, FROM, FREE, VARIABLE, UNKNOWN }
    public enum Unit { PERSON, VISIT, UNSPECIFIED }
    public enum Validity { CURRENT, EXPIRED, UPCOMING, UNDATED }
    private static LocalDate today() { return LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")); }

    public record Ticket(String geoapifyPlaceId, PriceType priceType, Long amount, String currency,
                         Boolean perPerson, String ticketLabel, String sourceUrl, LocalDate checkedAt, Unit unit,
                         LocalDate effectiveFrom, LocalDate effectiveTo, String fareCode, String audience, Integer tariffYear,
                         String admissionGroup) {
        public Ticket {
            // Existing rows describe standard admission. Other fares never replace it.
            if (fareCode == null || fareCode.isBlank()) fareCode = "STANDARD";
            if (unit == null) unit = Boolean.TRUE.equals(perPerson) ? Unit.PERSON : Unit.UNSPECIFIED;
            if (perPerson != null && perPerson != (unit == Unit.PERSON))
                throw new IllegalArgumentException("Conflicting ticket units");
            perPerson = unit == Unit.PERSON;
            if (geoapifyPlaceId == null || geoapifyPlaceId.isBlank() || priceType == null ||
                switch (priceType) {
                    case VARIABLE, UNKNOWN -> amount != null;
                    case FREE -> amount == null || amount != 0;
                    case FIXED, FROM -> amount == null || amount <= 0 || amount > 9007199254740991L;
                } ||
                !"VND".equals(currency) || ticketLabel == null || ticketLabel.isBlank() ||
                (effectiveFrom != null && effectiveTo != null && effectiveTo.isBefore(effectiveFrom)) || !webUrl(sourceUrl))
                throw new IllegalArgumentException("Invalid ticket entry");
        }

        public Validity validityOn(LocalDate date) {
            if (tariffYear != null && date.getYear() != tariffYear)
                return date.getYear() < tariffYear ? Validity.UPCOMING : Validity.EXPIRED;
            if (effectiveTo != null && date.isAfter(effectiveTo)) return Validity.EXPIRED;
            if (effectiveFrom != null && date.isBefore(effectiveFrom)) return Validity.UPCOMING;
            return checkedAt == null ? Validity.UNDATED : Validity.CURRENT;
        }

        @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.READ_ONLY)
        public Validity validity() { return validityOn(today()); }
    }

    private final Map<String,Map<String,List<Ticket>>> tickets = new HashMap<>();

    public TicketCatalog(ObjectMapper json, @Value("classpath:place-enrichment.json") Resource file) throws IOException {
        try (var stream = file.getInputStream()) {
            for (Ticket ticket : json.readValue(stream, Ticket[].class)) {
                tickets.computeIfAbsent(ticket.geoapifyPlaceId(), ignored -> new LinkedHashMap<>())
                        .computeIfAbsent(ticket.fareCode(), ignored -> new ArrayList<>()).add(ticket);
            }
        }
    }

    // A recheck of an older published schedule does not make it a newer schedule.
    private static LocalDate versionDate(Ticket ticket) {
        if (ticket.effectiveFrom() != null) return ticket.effectiveFrom();
        if (ticket.tariffYear() != null) return LocalDate.of(ticket.tariffYear(),1,1);
        return ticket.checkedAt();
    }

    private static final Comparator<Ticket> LATEST = Comparator
            .comparing(TicketCatalog::versionDate, Comparator.nullsFirst(Comparator.naturalOrder()))
            .thenComparing(Ticket::checkedAt, Comparator.nullsFirst(Comparator.naturalOrder()));

    private static Ticket select(List<Ticket> history, LocalDate date) {
        // A failed lookup (UNKNOWN) must not erase an earlier verified observation.
        var usable = history.stream().filter(t -> t.priceType() != PriceType.UNKNOWN).toList();
        // A later published rate supersedes older open-ended rates of this fare.
        // Do not reactivate an old rate after its replacement expires.
        LocalDate replacement = usable.stream()
                .filter(t -> t.checkedAt() != null && t.validityOn(date) != Validity.UPCOMING)
                .map(TicketCatalog::versionDate).max(LocalDate::compareTo).orElse(null);
        return usable.stream()
                .filter(t -> replacement == null || t.checkedAt() == null || t.effectiveTo() != null ||
                        t.tariffYear() != null || !versionDate(t).isBefore(replacement))
                .max(Comparator.<Ticket>comparingInt(t -> switch (t.validityOn(date)) {
                    case CURRENT -> 4;
                    case EXPIRED -> t.checkedAt() == null ? 0 : 3;
                    case UPCOMING -> t.checkedAt() == null ? 0 : 2;
                    case UNDATED -> 1;
                }).thenComparing(LATEST)).orElse(null);
    }

    public Ticket find(String id) { return find(id,today()); }

    public Ticket find(String id, LocalDate visitDate) {
        var fares = tickets.get(id);
        return fares == null ? null : select(fares.getOrDefault("STANDARD",List.of()),visitDate);
    }

    public List<Ticket> alternatives(String id) {
        var fares = tickets.get(id);
        if (fares == null) return List.of();
        var date = today();
        return fares.entrySet().stream().filter(e -> !e.getKey().equals("STANDARD"))
                .map(e -> select(e.getValue(),date)).filter(Objects::nonNull).toList();
    }

    public record Quote(PriceType priceType, Ticket price, Long cost, Long minimumCost) {
        // cost_vnd is NOT NULL. Only the storage adapter uses zero as a placeholder.
        public long stored() { return cost == null ? 0L : cost; }
    }

    public Quote quote(String id, boolean confirmed, long amount, Integer guests) {
        return quote(id,confirmed,amount,guests,today());
    }

    public Quote quote(String id, boolean confirmed, long amount, Integer guests, LocalDate visitDate) {
        Ticket ticket = find(id,visitDate);
        if (ticket != null && ticket.validityOn(visitDate) != Validity.CURRENT)
            return new Quote(PriceType.UNKNOWN,ticket,null,null);
        PriceType type = ticket == null ? PriceType.UNKNOWN : ticket.priceType();
        // An existing local activity estimate is a single charge, not an extra admission fee.
        if (confirmed) return new Quote(type,ticket,amount,amount);
        if (type == PriceType.FREE) return new Quote(type,ticket,0L,0L);
        if (ticket == null || ticket.amount() == null || ticket.unit() == Unit.UNSPECIFIED ||
                (ticket.perPerson() && guests == null)) return new Quote(type,ticket,null,null);
        int count = ticket.perPerson() ? guests : 1;
        if (count < 1 || ticket.amount() > 9007199254740991L / count)
            throw new IllegalArgumentException("Invalid ticket quantity");
        long minimum = ticket.amount() * count;
        return new Quote(type,ticket,type == PriceType.FIXED ? minimum : null,minimum);
    }

    public Long estimate(String id, boolean confirmed, long amount) {
        return quote(id,confirmed,amount,null).cost();
    }

    static boolean webUrl(String value) {
        if (value == null) return false;
        try {
            URI uri = URI.create(value);
            return uri.getHost() != null && uri.getUserInfo() == null &&
                    ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()));
        } catch (IllegalArgumentException e) { return false; }
    }
}
