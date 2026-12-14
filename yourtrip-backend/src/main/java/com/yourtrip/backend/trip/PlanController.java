package com.yourtrip.backend.trip;

import static com.yourtrip.backend.destination.DefaultRegion.REGION;
import com.yourtrip.backend.account.Accounts;
import java.math.BigInteger;
import com.yourtrip.backend.destination.TicketCatalog.Quote;
import java.util.*;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.*;

@RestController
@RequestMapping("/api/plans")
public class PlanController {
    public record Input(String name,Integer days,Long budget,String preferences,Boolean demo,Integer guests) {}
    public record Place(long id,String name,String category,String interest,Long cost,Quote quote) {}
    public record Day(int day,List<Place> activities,BigInteger total) {}
    public record Preview(String id,List<Day> days,BigInteger total,Budget estimate,Integer guests) {}
    private record Draft(String name,long budget,String itinerary,String savedTrip) {}
    static class PlanError extends RuntimeException {
        final int status;
        PlanError(int status,String message){super(message);this.status=status;}
    }

    @ExceptionHandler(PlanError.class)
    ResponseEntity<Map<String,String>> error(PlanError e) {
        return ResponseEntity.status(e.status).body(Map.of("message",e.getMessage()));
    }

    @org.springframework.beans.factory.annotation.Autowired
    private com.yourtrip.backend.destination.GeoapifyController geoapify;
    private final JdbcClient db;
    private final Accounts accounts;
    private final TripController trips;
    private final PlanModel model;
    private final ObjectMapper json;
    public PlanController(JdbcClient db,Accounts accounts,TripController trips,PlanModel model,ObjectMapper json) {
        this.db=db;this.accounts=accounts;this.trips=trips;this.model=model;this.json=json;
    }
    @org.springframework.beans.factory.annotation.Autowired
    private com.yourtrip.backend.destination.TicketCatalog tickets;
    private static final String PLACES="SELECT id,name,category,interest,estimated_vnd,cost_confirmed,geoapify_id FROM destination WHERE is_open AND area_id IN (SELECT id FROM area WHERE city=:city)";

    private List<Place> candidates(org.springframework.jdbc.core.simple.JdbcClient.StatementSpec query, Integer guests) {
        return query.query((rs,row) -> {
            Quote quote = tickets.quote(rs.getString("geoapify_id"),rs.getBoolean("cost_confirmed"),rs.getLong("estimated_vnd"),guests);
            return new Place(rs.getLong("id"),rs.getString("name"),
                    rs.getString("category"),rs.getString("interest"),quote.cost(),quote);
        }).list();
    }
    private static PlanError invalid() {return new PlanError(422,"Lịch AI sai cấu trúc, sai số ngày hoặc chứa điểm không hợp lệ.");}

    private List<Day> validate(JsonNode plan,Input in,Map<Long,Place> places) {
        if(plan==null || !plan.isObject() || !plan.path("days").isArray()
                || plan.get("days").size()!=in.days()) throw invalid();
        List<Day> result=new ArrayList<>();

        for(var day:plan.get("days")) {
            var number=day.path("day");
            var ids=day.path("activities");
            if(!day.isObject() || !number.isIntegralNumber() || !number.canConvertToInt()
                    || number.asInt()!=result.size()+1 || !ids.isArray() || ids.isEmpty() || ids.size()>8) throw invalid();
            List<Place> activities=new ArrayList<>();
            var subtotal=new Budget.Calculator();
            for(var activity:ids) {
                var id = activity.isObject() ? activity.path("id") : activity;
                if(!id.isIntegralNumber() || !id.canConvertToLong()) throw invalid();
                Place p=places.get(id.asLong());
                if(p==null || activities.contains(p)) throw invalid();
                activities.add(p);
                subtotal.activity(number.asInt(),p.name(),p.quote());
            }
            result.add(new Day(number.asInt(),activities,subtotal.result(in.budget()).total()));
        }
        return result;
    }

    private JsonNode demo(Input input,List<Place> places) {
        var result=json.createObjectNode();
        var days=result.putArray("days");
        long remaining=input.budget();
        String preference=input.preferences().strip().toLowerCase(Locale.ROOT);
        var ranked=places.stream().sorted(Comparator
                .comparing((Place p)->!preference.contains(p.name().toLowerCase(Locale.ROOT))
                        && !preference.contains(p.interest().toLowerCase(Locale.ROOT))
                        && !preference.contains(p.category().toLowerCase(Locale.ROOT)))
                .thenComparing(p->p.cost()==null)
                .thenComparing(p->p.quote().minimumCost(),Comparator.nullsLast(Long::compare))).toList();
        var used=new HashSet<Long>();
        for(int i=0;i<input.days();i++) {
            long limit=remaining/(input.days()-i);
            var available=ranked.stream().filter(p->p.quote().minimumCost()==null ||
                    p.quote().minimumCost()<=limit).toList();
            var pool=available.isEmpty()?ranked:available;
            Place p=pool.stream().filter(x->!used.contains(x.id())).findFirst().orElseGet(()->{
                used.clear();
                return pool.get(0);
            });
            used.add(p.id());
            if (p.quote().minimumCost()!=null) remaining=Math.max(0,remaining-p.quote().minimumCost());
            days.addObject().put("day",i+1).putArray("activities").add(p.id());
        }
        return result;
    }

    @PostMapping("/preview")
    public Preview preview(@RequestBody Input in) {
        long owner=accounts.current().id();
        if(in.name()==null || in.name().isBlank() || in.name().strip().length()>180 || in.days()==null || in.days()<1
                || in.days()>365 || in.budget()==null || in.budget()<0 || in.budget()>9007199254740991L
                || (in.guests()!=null && in.guests()<1) || in.preferences()==null || in.preferences().length()>500) throw new PlanError(400,"Kiểm tra tên chuyến, số ngày, ngân sách và sở thích.");
        geoapify.ensureCatalog();
        var places=candidates(db.sql(PLACES+" ORDER BY id").param("city",REGION.city()),in.guests());
        if(places.size()<in.days()) throw new PlanError(422,"Chưa đủ điểm đang mở tại "+REGION.city()+". Hãy giảm số ngày hoặc tải thêm điểm ở Khám phá.");
        Map<Long,Place> allowed=new HashMap<>();
        places.forEach(p->allowed.put(p.id(),p));
        List<Day> days;
        if(Boolean.TRUE.equals(in.demo())) days=validate(demo(in,places),in,allowed);
        else {
            try { days=validate(model.generate(in,places,false),in,allowed); }
            catch(PlanError e) {
                if(e.status!=422) throw e;
                days=validate(model.generate(in,places,true),in,allowed);
            }
        }
        var selected=days.stream().flatMap(d->d.activities().stream()).distinct().toList();
        var latest=candidates(db.sql(PLACES+" AND id IN (:ids)").param("city",REGION.city()).param("ids",selected.stream().map(Place::id).toList()),in.guests());
        if (!new HashSet<>(latest).equals(new HashSet<>(selected)))
            throw new PlanError(409,"Danh mục đã thay đổi trong lúc tạo lịch. Hãy thử lại.");
        var calculator=new Budget.Calculator();
        for(var day:days) for(var p:day.activities()) calculator.activity(day.day(),p.name(),p.quote());
        var estimate=calculator.result(in.budget());
        var result=new Preview(UUID.randomUUID().toString(),days,estimate.total(),estimate,in.guests());
        // A saved itinerary with a guest count remains the quantity source for its trip.
        db.sql("""
                DELETE FROM plan_preview WHERE expires_at<CURRENT_TIMESTAMP
                AND (saved_trip IS NULL OR NOT (JSON_TYPE(JSON_EXTRACT(itinerary,'$.guests')) <=> 'INTEGER')
                    OR NOT EXISTS (SELECT 1 FROM trip WHERE trip.public_id=plan_preview.saved_trip))
                """).update();
        db.sql("""
                INSERT INTO plan_preview(id,owner_id,name,budget,itinerary,expires_at)
                VALUES(?,?,?,?,?,DATE_ADD(CURRENT_TIMESTAMP,INTERVAL 1 HOUR))
                """).params(result.id(),owner,in.name().strip(),in.budget(),json.writeValueAsString(result)).update();
        return result;
    }

    @Transactional
    @PostMapping("/{id}/save")
    public Map<String,String> save(@PathVariable String id) {
        var draft=db.sql("""
                SELECT name,budget,itinerary,saved_trip FROM plan_preview WHERE id=? AND owner_id=?
                AND expires_at>=CURRENT_TIMESTAMP FOR UPDATE
                """).params(id,accounts.current().id()).query(Draft.class).optional()
                .orElseThrow(()->new PlanError(404,"Bản xem trước đã hết hạn hoặc không tồn tại."));
        if(draft.savedTrip()!=null) return Map.of("id",draft.savedTrip());
        var preview=json.readValue(draft.itinerary(),Preview.class);
        var ids=preview.days().stream().flatMap(d->d.activities().stream()).map(Place::id).distinct().sorted().toList();
        var current=new HashMap<Long,Place>();
        candidates(db.sql(PLACES+" AND id IN (:ids) ORDER BY id FOR SHARE").param("city",REGION.city()).param("ids",ids),preview.guests()).forEach(p->current.put(p.id(),p));
        for(var day:preview.days()) for(var p:day.activities()) {
            if(!current.containsKey(p.id()) || (p.quote()==null
                    ? !Objects.equals(current.get(p.id()).cost(),p.cost())
                    : !current.get(p.id()).quote().equals(p.quote())))
                throw new PlanError(409,"Điểm đến đã đóng hoặc giá đã đổi. Hãy tạo bản xem trước mới.");
        }
        var trip=trips.create(new TripController.Create(draft.name(),preview.days().size(),BigInteger.valueOf(draft.budget())));
        for(var day:preview.days()) {
            int position=0;
            for(var p:day.activities()) db.sql("""
                    INSERT INTO activity(day_id,destination_id,position,cost_vnd)
                    SELECT d.id,?,?,? FROM trip_day d JOIN trip t ON t.id=d.trip_id WHERE t.public_id=? AND d.day_number=?
                    """).params(p.id(),++position,current.get(p.id()).quote().stored(),trip.id(),day.day()).update();
        }
        // After saving only the party size is needed to price subsequent additions.
        db.sql("UPDATE plan_preview SET saved_trip=?,itinerary=JSON_OBJECT('guests',?) WHERE id=?")
                .params(trip.id(),preview.guests(),id).update();
        return Map.of("id",trip.id());
    }
}
