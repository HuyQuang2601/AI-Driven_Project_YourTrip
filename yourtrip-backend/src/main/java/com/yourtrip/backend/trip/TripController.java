package com.yourtrip.backend.trip;

import static com.yourtrip.backend.destination.DefaultRegion.REGION;
import com.yourtrip.backend.account.Accounts;
import java.math.BigInteger;
import com.yourtrip.backend.destination.pricing.TicketCatalog.Quote;
import com.fasterxml.jackson.annotation.JsonFormat;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/trips")
@Transactional
public class TripController {
    private final JdbcClient db;
    private final Accounts accounts;
    public TripController(JdbcClient db, Accounts accounts) { this.db = db; this.accounts = accounts; }

    @org.springframework.beans.factory.annotation.Autowired
    private com.yourtrip.backend.destination.pricing.TicketCatalog tickets;

    public record Summary(String id, String name) {}

    @GetMapping
    public List<Summary> list() {
        return db.sql("SELECT public_id AS id,name FROM trip WHERE owner_id=? ORDER BY id DESC")
                .param(accounts.current().id()).query(Summary.class).list();
    }

    public record Create(String name, Integer days, BigInteger budget, Integer guests) {
        public Create(String name, Integer days, BigInteger budget) { this(name,days,budget,null); }
    }
    public record Add(Long destinationId) {}
    public record Move(Integer direction) {}
    public record Charge(String label, BigInteger amount) {}
    public record Item(long id, String name, boolean open, Long cost, Quote quote, String city) {}
    public record Expense(long id, String label, long amount) {}
    public record Day(int number, List<Item> activities, List<Expense> expenses, @JsonFormat(shape=JsonFormat.Shape.STRING) BigInteger total) {}
    public record Trip(String id, String name, long budget, List<Day> days, @JsonFormat(shape=JsonFormat.Shape.STRING) BigInteger total,
                       @JsonFormat(shape=JsonFormat.Shape.STRING) BigInteger remaining, Budget estimate, Integer guests) {}
    private record Header(long id, String name, long budget) {}
    private record DayKey(long id, int number) {}

    private static void require(boolean ok) {
        if (!ok) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }

    private static long money(BigInteger amount) {
        require(amount != null && amount.signum() >= 0 && amount.bitLength() <= 53);
        return amount.longValueExact();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Trip create(@RequestBody Create input) {
        require(input.name() != null && !input.name().isBlank() && input.name().strip().length() <= 180);
        require(input.days() != null && input.days() >= 1 && input.days() <= 365);
        require(input.guests()==null || input.guests()>0);
        String key = UUID.randomUUID().toString();
        db.sql("INSERT INTO trip(public_id,name,budget_vnd,owner_id) VALUES(?,?,?,?)")
                .params(key,input.name().strip(),money(input.budget()),accounts.current().id()).update();
        long tripId = db.sql("SELECT id FROM trip WHERE public_id=?").param(key).query(Long.class).single();
        for (int n=1; n<=input.days(); n++)
            db.sql("INSERT INTO trip_day(trip_id,day_number) VALUES(?,?)").params(tripId,n).update();
        // Manual trips can also keep a guest count in the existing saved itinerary JSON.
        if(input.guests()!=null) db.sql("""
            INSERT INTO plan_preview(id,owner_id,name,budget,itinerary,saved_trip,expires_at)
            VALUES(?,?,?,?,JSON_OBJECT('guests',?),?,CURRENT_TIMESTAMP)
            """).params(UUID.randomUUID().toString(),accounts.current().id(),input.name().strip(),
                    money(input.budget()),input.guests(),key).update();
        return read(key);
    }

    private Integer guests(String key) {
        return db.sql("""
                SELECT JSON_UNQUOTE(JSON_EXTRACT(itinerary,'$.guests')) FROM plan_preview
                WHERE owner_id=? AND saved_trip=? AND JSON_TYPE(JSON_EXTRACT(itinerary,'$.guests'))='INTEGER'
                """).params(accounts.current().id(),key).query(Integer.class).optional().orElse(null);
    }

    private static ResponseStatusException missing() { return new ResponseStatusException(HttpStatus.NOT_FOUND); }

    @GetMapping("/{key}")
    public Trip read(@PathVariable String key) {
        Header trip = db.sql("SELECT id,name,budget_vnd AS budget FROM trip WHERE public_id=? AND owner_id=?")
                .params(key,accounts.current().id()).query(Header.class).optional().orElseThrow(TripController::missing);
        var keys = db.sql("SELECT id,day_number AS number FROM trip_day WHERE trip_id=? ORDER BY day_number")
                .param(trip.id()).query(DayKey.class).list();
        Integer count=guests(key);
        var items = new HashMap<Long,List<Item>>();
        db.sql("""
                SELECT a.day_id,a.id,d.name,d.is_open,a.cost_vnd,d.geoapify_id,d.cost_confirmed,ar.city,d.category FROM activity a
                JOIN destination d ON d.id=a.destination_id JOIN area ar ON ar.id=d.area_id JOIN trip_day t ON t.id=a.day_id
                WHERE t.trip_id=? ORDER BY a.day_id,a.position
                """).param(trip.id()).query(rs -> {
                    while(rs.next()) {
                        long stored=rs.getLong(5);
                        // A saved non-zero charge is a historical total. Never multiply it again.
                        Quote quote=tickets.quote(rs.getString(6),stored!=0 || rs.getBoolean(7),stored,count).withCategory(rs.getString(9));
                        items.computeIfAbsent(rs.getLong(1), ignored -> new ArrayList<>())
                                .add(new Item(rs.getLong(2),rs.getString(3),rs.getBoolean(4),quote.cost(),quote,rs.getString(8)));
                    }
                    return items;
                });
        var expenses = new HashMap<Long,List<Expense>>();
        db.sql("""
                SELECT e.day_id,e.id,e.label,e.amount_vnd FROM expense e JOIN trip_day t ON t.id=e.day_id
                WHERE t.trip_id=? ORDER BY e.day_id,e.id
                """).param(trip.id()).query(rs -> {
                    while(rs.next()) expenses.computeIfAbsent(rs.getLong(1), ignored -> new ArrayList<>())
                            .add(new Expense(rs.getLong(2),rs.getString(3),rs.getLong(4)));
                    return expenses;
                });
        List<Day> days = new ArrayList<>();
        var calculator=new Budget.Calculator();
        for (DayKey k : keys) {
            var activities = items.getOrDefault(k.id(),List.of());
            var charges = expenses.getOrDefault(k.id(),List.of());
            var subtotal=new Budget.Calculator();
            for (Item item : activities) {
                subtotal.activity(k.number(),item.name(),item.quote());
                calculator.activity(k.number(),item.name(),item.quote());
            }
            for (Expense charge : charges) {
                subtotal.expense(charge.amount());
                calculator.expense(charge.amount());
            }
            days.add(new Day(k.number(),activities,charges,subtotal.result(trip.budget()).total()));
        }
        Budget estimate=calculator.result(trip.budget());
        BigInteger total=estimate.total();
        return new Trip(key,trip.name(),trip.budget(),days,total,
                total==null ? null : BigInteger.valueOf(trip.budget()).subtract(total),estimate,count);
    }

    private long lockDay(String key, int day) {
        return db.sql("""
                SELECT t.id FROM trip_day t JOIN trip ON trip.id=t.trip_id
                WHERE trip.public_id=? AND t.day_number=? AND trip.owner_id=? FOR UPDATE
                """).params(key,day,accounts.current().id()).query(Long.class).optional().orElseThrow(TripController::missing);
    }

    @PostMapping("/{key}/days/{day}/activities")
    public Trip add(@PathVariable String key,@PathVariable int day,@RequestBody Add input) {
        long id = lockDay(key,day);
        require(input.destinationId()!=null);
        Integer count=guests(key);
        long cost = db.sql("SELECT estimated_vnd,cost_confirmed,geoapify_id FROM destination WHERE id=? AND is_open AND region_verified AND area_id IN (SELECT id FROM area WHERE city=?) FOR SHARE")
                .params(input.destinationId(),REGION.city()).query((rs,row) ->
                    tickets.quote(rs.getString(3),rs.getBoolean(2),rs.getLong(1),count).stored()).optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT));
        int position = db.sql("SELECT COALESCE(MAX(position),0)+1 FROM activity WHERE day_id=?")
                .param(id).query(Integer.class).single();
        db.sql("INSERT INTO activity(day_id,destination_id,position,cost_vnd) VALUES(?,?,?,?)")
                .params(id,input.destinationId(),position,cost).update();
        return read(key);
    }

    @PatchMapping("/{key}/days/{day}/activities/{activity}")
    public Trip move(@PathVariable String key,@PathVariable int day,@PathVariable long activity,@RequestBody Move input) {
        long id = lockDay(key,day);
        require(input.direction()!=null && (input.direction()==1 || input.direction()==-1));
        var ordered = db.sql("SELECT id FROM activity WHERE day_id=? ORDER BY position").param(id).query(Long.class).list();
        int from = ordered.indexOf(activity);
        if (from<0) throw missing();
        int to = from + input.direction();
        require(to>=0 && to<ordered.size());
        var positions = db.sql("SELECT position FROM activity WHERE day_id=? ORDER BY position")
                .param(id).query(Integer.class).list();
        setPosition(activity,positions.get(positions.size()-1)+1);
        setPosition(ordered.get(to),positions.get(from));
        setPosition(activity,positions.get(to));
        return read(key);
    }

    private void setPosition(long activity,int position) {
        db.sql("UPDATE activity SET position=? WHERE id=?").params(position,activity).update();
    }

    @DeleteMapping("/{key}/days/{day}/activities/{activity}")
    public Trip remove(@PathVariable String key,@PathVariable int day,@PathVariable long activity) {
        long id=lockDay(key,day);
        if(db.sql("DELETE FROM activity WHERE id=? AND day_id=?").params(activity,id).update()==0) throw missing();
        return read(key);
    }

    @PostMapping("/{key}/days/{day}/expenses")
    public Trip charge(@PathVariable String key,@PathVariable int day,@RequestBody Charge input) {
        long id=lockDay(key,day);
        require(input.label()!=null && !input.label().isBlank() && input.label().strip().length()<=160);
        db.sql("INSERT INTO expense(day_id,label,amount_vnd) VALUES(?,?,?)")
                .params(id,input.label().strip(),money(input.amount())).update();
        return read(key);
    }

    @DeleteMapping("/{key}/days/{day}/expenses/{expense}")
    public Trip removeExpense(@PathVariable String key,@PathVariable int day,@PathVariable long expense) {
        long id=lockDay(key,day);
        if(db.sql("DELETE FROM expense WHERE id=? AND day_id=?").params(expense,id).update()==0) throw missing();
        return read(key);
    }
}
