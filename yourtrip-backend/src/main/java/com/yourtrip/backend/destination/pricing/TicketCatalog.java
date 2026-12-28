package com.yourtrip.backend.destination.pricing;

import java.io.IOException;
import java.nio.file.*;
import java.nio.channels.FileChannel;
import org.springframework.beans.factory.annotation.Autowired;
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
    public enum Unit { PERSON, VISIT, DISH, ROOM_NIGHT, TICKET, UNSPECIFIED }
    public enum Basis { UNIT, AVERAGE, RANGE }
    public enum Validity { CURRENT, EXPIRED, UPCOMING, UNDATED }
    private static LocalDate today() { return LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")); }

    public record Ticket(String geoapifyPlaceId, PriceType priceType, Long amount, String currency,
                         Boolean perPerson, String ticketLabel, String sourceUrl, LocalDate checkedAt, Unit unit,
                         LocalDate effectiveFrom, LocalDate effectiveTo, String fareCode, String audience, Integer tariffYear,
                         String admissionGroup, CostKind costKind, Basis basis, Long maxAmount,
                         String conditions, String menuScope) {
        public Ticket {
            // Existing rows describe standard admission. Other fares never replace it.
            if (fareCode == null || fareCode.isBlank()) fareCode = "STANDARD";
            if (unit == null) unit = Boolean.TRUE.equals(perPerson) ? Unit.PERSON : Unit.UNSPECIFIED;
            if (costKind == null) costKind = switch (fareCode) {
                case "POOL", "COMBO", "ELEVATOR_ONE_WAY", "ELEVATOR_RETURN" -> CostKind.GENERAL;
                default -> CostKind.ADMISSION;
            };
            if (basis == null) basis = Basis.UNIT;
            if ((unit == Unit.DISH) != (costKind == CostKind.DISH)
                    || (unit == Unit.ROOM_NIGHT) != (costKind == CostKind.ROOM)
                    || (costKind == CostKind.CINEMA && unit != Unit.TICKET)
                    || (basis != Basis.UNIT && (costKind != CostKind.DISH || priceType != PriceType.FIXED))
                    || (basis == Basis.RANGE ? maxAmount == null || amount == null || maxAmount <= amount
                        || maxAmount > 9007199254740991L : maxAmount != null)
                    || (menuScope != null && (menuScope.isBlank() || basis != Basis.AVERAGE)))
                throw new IllegalArgumentException("Invalid price basis or unit");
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

    private final ObjectMapper json;
    private final List<Ticket> seed;
    private final Path path;
    private volatile Map<String,Map<String,List<Ticket>>> tickets;

    public TicketCatalog(ObjectMapper json, Resource file) throws IOException {
        this(json,file,"");
    }

    @Autowired
    public TicketCatalog(ObjectMapper json, @Value("classpath:place-enrichment.json") Resource file,
            @Value("${yourtrip.tickets.file:${user.home}/.yourtrip/place-enrichment.json}") String location) throws IOException {
        this.json=json;
        this.path=location.isBlank()?null:Path.of(location).toAbsolutePath().normalize();
        try (var stream=file.getInputStream()) {
            seed=List.of(json.readValue(stream,Ticket[].class));
        }
        tickets=index(readUpdates());
    }

    private List<Ticket> readUpdates() throws IOException {
        if(path==null || Files.notExists(path)) return new ArrayList<>();
        return new ArrayList<>(List.of(json.readValue(Files.readAllBytes(path),Ticket[].class)));
    }

    private Map<String,Map<String,List<Ticket>>> index(List<Ticket> updates) {
        var result=new HashMap<String,Map<String,List<Ticket>>>();
        // Newest edits come first to break ties for corrections on the same day.
        for(var rows:List.of(updates,seed)) for(Ticket ticket:rows)
            result.computeIfAbsent(ticket.geoapifyPlaceId(), ignored -> new LinkedHashMap<>())
                    .computeIfAbsent(ticket.fareCode(), ignored -> new ArrayList<>()).add(ticket);
        return result;
    }

    private static final Object WRITE_LOCK = new Object();

    public boolean save(Ticket ticket,Ticket expected) throws IOException {
        if(path==null) throw new IOException("Ticket storage disabled");
        synchronized(WRITE_LOCK) {
            Files.createDirectories(path.getParent());
            try(var channel=FileChannel.open(path.resolveSibling(path.getFileName()+".lock"),
                    StandardOpenOption.CREATE,StandardOpenOption.WRITE); var lock=channel.lock()) {
                var updates=readUpdates();
                var current=index(updates);
                var date=today();
                var id=ticket.geoapifyPlaceId();
                var code=ticket.fareCode();
                var old=select(current.getOrDefault(id,Map.of()).getOrDefault(code,List.of()),date);
                if(!Objects.equals(old,expected)) {
                    tickets=current;
                    return false;
                }
                updates.add(0,ticket);
                var next=index(updates);
                if(!ticket.equals(select(next.get(id).get(code),date))) return false;
                var tmp=Files.createTempFile(path.getParent(),"prices-", ".tmp");
                try {
                    Files.write(tmp,json.writerWithDefaultPrettyPrinter().writeValueAsBytes(updates));
                    Files.move(tmp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
                    tickets=next;
                    return true;
                } finally { Files.deleteIfExists(tmp); }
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

    public record Quote(PriceType priceType, Ticket price, Long cost, Long minimumCost, CostKind costKind) {
        public Quote withCategory(String category) {
            return price == null ? new Quote(priceType,null,cost,minimumCost,CostKind.of(category)) : this;
        }
        @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.READ_ONLY)
        public String missingReason() {
            if (cost != null) return null;
            if (price == null) return "UNKNOWN";
            if (priceType == PriceType.UNKNOWN) return "REFERENCE";
            if (price.conditions() != null && !price.conditions().isBlank()) return "CONDITIONS";
            if (price.basis() != Basis.UNIT) return "INDICATIVE";
            if (priceType == PriceType.VARIABLE) return "VARIABLE";
            if (minimumCost != null) return "FROM";
            return switch(price.unit()) {
                case PERSON -> "GUESTS";
                case DISH -> "DISHES";
                case ROOM_NIGHT -> "ROOM_NIGHTS";
                case TICKET -> "TICKETS";
                default -> "UNIT";
            };
        }
        // cost_vnd is NOT NULL. Only the storage adapter uses zero as a placeholder.
        public long stored() { return cost == null ? 0L : cost; }
    }

    public Quote quote(String id, boolean confirmed, long amount, Integer guests) {
        return quote(id,confirmed,amount,guests,today());
    }

    public Quote quote(String id, boolean confirmed, long amount, Integer guests, LocalDate visitDate) {
        return calculate(find(id,visitDate),confirmed,amount,new Quantities(guests,null,null,null,null),visitDate);
    }

    // Counts are independent. A trip's guest count never supplies tickets, rooms, nights or dishes.
    public record Quantities(Integer guests, Integer dishes, Integer rooms, Integer nights, Integer tickets) {
        private static long positive(Integer count) { return count == null || count < 1 ? 0 : count; }
        long count(Unit unit) {
            return switch(unit) {
                case PERSON -> positive(guests);
                case VISIT -> 1;
                case TICKET -> positive(tickets);
                case DISH -> positive(dishes);
                case ROOM_NIGHT -> positive(rooms) * positive(nights);
                case UNSPECIFIED -> 0;
            };
        }
    }

    static Quote calculate(Ticket ticket, boolean confirmed, long amount, Quantities quantities, LocalDate date) {
        CostKind kind = ticket == null ? CostKind.GENERAL : ticket.costKind();
        if (ticket != null && ticket.validityOn(date) != Validity.CURRENT)
            return new Quote(PriceType.UNKNOWN,ticket,null,null,kind);
        PriceType type = ticket == null ? PriceType.UNKNOWN : ticket.priceType();
        if (confirmed) return new Quote(type,ticket,amount,amount,kind);
        if (ticket == null || ticket.amount() == null || ticket.basis() != Basis.UNIT
                || (ticket.conditions() != null && !ticket.conditions().isBlank()))
            return new Quote(type,ticket,null,null,kind);
        if (type == PriceType.FREE) return new Quote(type,ticket,0L,0L,kind);
        long count = quantities.count(ticket.unit());
        if (count == 0 || ticket.amount() > 9007199254740991L / count)
            return new Quote(type,ticket,null,null,kind);
        long minimum = ticket.amount() * count;
        return new Quote(type,ticket,type == PriceType.FIXED ? minimum : null,minimum,kind);
    }

    public Long estimate(String id, boolean confirmed, long amount) {
        return quote(id,confirmed,amount,null).cost();
    }

    public static boolean webUrl(String value) {
        if (value == null) return false;
        try {
            URI uri = URI.create(value);
            return uri.getHost() != null && uri.getUserInfo() == null &&
                    ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()));
        } catch (IllegalArgumentException e) { return false; }
    }
}
