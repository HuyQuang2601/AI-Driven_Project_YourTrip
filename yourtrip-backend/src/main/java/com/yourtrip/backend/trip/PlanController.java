package com.yourtrip.backend.trip;

import static com.yourtrip.backend.destination.DefaultRegion.REGION;
import com.yourtrip.backend.account.Accounts;
import java.math.BigInteger;
import com.yourtrip.backend.destination.pricing.TicketCatalog.Quote;
import java.util.*;
import java.time.LocalDate;
import com.yourtrip.backend.destination.community.PlaceRatings;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.*;

@RestController
@RequestMapping("/api/plans")
public class PlanController {
    public record Input(String name,Integer days,Long budget,String preferences,Boolean demo,Integer guests,Boolean quiet,LocalDate startDate) {}
    public record Place(long id,String name,String category,String interest,Long cost,Quote quote,
                        Double lon,Double lat,String groups,Double rank,long areaId,long trips,long selections) {
        double distance() {return lon==null || lat==null?Double.MAX_VALUE:REGION.meters(lon,lat);}
    }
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
    private com.yourtrip.backend.destination.geoapify.GeoapifyController geoapify;
    private final JdbcClient db;
    private final Accounts accounts;
    private final TripController trips;
    private final PlanModel model;
    private final ObjectMapper json;
    public PlanController(JdbcClient db,Accounts accounts,TripController trips,PlanModel model,ObjectMapper json) {
        this.db=db;this.accounts=accounts;this.trips=trips;this.model=model;this.json=json;
    }
    @org.springframework.beans.factory.annotation.Autowired
    private com.yourtrip.backend.destination.pricing.TicketCatalog tickets;
    @org.springframework.beans.factory.annotation.Autowired
    private PlaceRatings ratings;
    private static final String PLACES="SELECT id,name,category,interest,estimated_vnd,cost_confirmed,geoapify_id,geo_lon,geo_lat,geo_groups,area_id FROM destination WHERE is_open AND region_verified AND area_id IN (SELECT id FROM area WHERE city=:city)";

    private List<Place> candidates(org.springframework.jdbc.core.simple.JdbcClient.StatementSpec query, Integer guests) {
        var summaries=ratings.summaries();
        return query.query((rs,row) -> {
            Quote quote = tickets.quote(rs.getString("geoapify_id"),rs.getBoolean("cost_confirmed"),rs.getLong("estimated_vnd"),guests).withCategory(rs.getString("category"));
            Double lon=rs.getObject("geo_lon",Double.class),lat=rs.getObject("geo_lat",Double.class);
            long id=rs.getLong("id");
            var stats=summaries.getOrDefault(id,new PlaceRatings.Summary(id,null,null,0,0,0));
            var rating=stats.rating();
            return new Place(rs.getLong("id"),rs.getString("name"),
                    rs.getString("category"),rs.getString("interest"),quote.cost(),quote,lon,lat,
                    rs.getString("geo_groups"),rating==null?null:rating.score(),rs.getLong("area_id"),stats.trips(),stats.selections());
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

    private Map<Long,Map<Integer,String>> crowd(Input in) {
        var result=new HashMap<Long,Map<Integer,String>>();
        if(!Boolean.TRUE.equals(in.quiet()))return result;
        var first=in.startDate();
        if(first==null || first.getYear()<1000 || first.getYear()>9998)
            throw new PlanError(400,"Hãy chọn ngày khởi hành để tra độ đông.");
        var last=first.plusDays(in.days()-1L);
        // Apply the monthly baseline first. A report for a specific week takes precedence.
        return db.sql("""
                SELECT area_id,period_type,period_start,crowd_level FROM crowd_report
                WHERE period_start BETWEEN ? AND ? ORDER BY period_type
                """).params(first.minusDays(31),last).query(rs->{
            while(rs.next()){
                var from=rs.getDate(3).toLocalDate();
                var until=rs.getString(2).equals("WEEK")?from.plusWeeks(1):from.plusMonths(1);
                for(var date=from.isBefore(first)?first:from;date.isBefore(until)&&!date.isAfter(last);date=date.plusDays(1))
                    result.computeIfAbsent(rs.getLong(1),k->new HashMap<>())
                            .put((int)(date.toEpochDay()-first.toEpochDay())+1,rs.getString(4));
            }
            return result;
        });
    }

    private static int quietOrder(String level) {
        return "QUIET".equals(level)?0:"BUSY".equals(level)?2:1;
    }

    private List<Place> shortlist(Input input,List<Place> places,Map<Long,Map<Integer,String>> levels) {
        String preference=input.preferences().strip().toLowerCase(Locale.ROOT);
        var constraints=Comparator.comparing((Place p)->!preference.contains(p.name().toLowerCase(Locale.ROOT))
                        && !preference.contains(p.interest().toLowerCase(Locale.ROOT))
                        && !preference.contains(p.category().toLowerCase(Locale.ROOT)))
                .thenComparingInt(p->levels.getOrDefault(p.areaId(),Map.of()).values().stream()
                        .mapToInt(PlanController::quietOrder).min().orElse(1))
                .thenComparing(p->p.quote().minimumCost()!=null && p.quote().minimumCost()>input.budget())
                .thenComparing(p->p.cost()==null);
        var order=constraints.thenComparingDouble(p->p.rank()==null?-4.0:-p.rank())
                .thenComparing(Comparator.comparingLong(Place::trips).reversed())
                .thenComparing(Comparator.comparingLong(Place::selections).reversed())
                .thenComparingDouble(Place::distance);
        var ranked=places.stream().sorted(order).toList();
        int limit=Math.max(100,input.days()*3);
        if(ranked.size()<=limit)return ranked;
        // Keep coverage of each group even when many nearby restaurants fill the catalogue.
        var selected=new LinkedHashSet<Place>();
        for(var group:REGION.groups().keySet())
            ranked.stream().filter(p->p.groups()!=null && p.groups().contains(group)).limit(limit/6).forEach(selected::add);
        for(var p:ranked) { if(selected.size()>=limit)break; selected.add(p); }
        return selected.stream().sorted(order).toList();
    }

    private JsonNode demo(Input input,List<Place> ranked,Map<Long,Map<Integer,String>> levels) {
        var result=json.createObjectNode();
        var days=result.putArray("days");
        long remaining=input.budget();
        var used=new HashSet<Long>();
        for(int i=0;i<input.days();i++) {
            long limit=remaining/(input.days()-i);
            var available=ranked.stream().filter(p->p.quote().minimumCost()==null ||
                    p.quote().minimumCost()<=limit).toList();
            int day=i+1;
            var pool=(available.isEmpty()?ranked:available).stream().sorted(Comparator.comparingInt(p->
                    quietOrder(levels.getOrDefault(p.areaId(),Map.of()).get(day)))).toList();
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
        var levels=crowd(in);
        geoapify.ensureCatalog();
        var places=shortlist(in,candidates(db.sql(PLACES+" ORDER BY id").param("city",REGION.city()),in.guests()),levels);
        if(places.size()<in.days()) throw new PlanError(422,"Chưa đủ điểm đang mở tại "+REGION.city()+". Hãy giảm số ngày hoặc tải thêm điểm ở Khám phá.");
        Map<Long,Place> allowed=new HashMap<>();
        places.forEach(p->allowed.put(p.id(),p));
        List<Day> days;
        if(Boolean.TRUE.equals(in.demo())) days=validate(demo(in,places,levels),in,allowed);
        else {
            try { days=validate(model.generate(in,places,levels,false),in,allowed); }
            catch(PlanError e) {
                if(e.status!=422) throw e;
                days=validate(model.generate(in,places,levels,true),in,allowed);
            }
        }
        var selected=days.stream().flatMap(d->d.activities().stream()).distinct().toList();
        var latest=candidates(db.sql(PLACES+" AND id IN (:ids)").param("city",REGION.city()).param("ids",selected.stream().map(Place::id).toList()),in.guests());
        if (latest.size()!=selected.size() || latest.stream().anyMatch(p->
                !p.quote().equals(allowed.get(p.id()).quote()) || !p.name().equals(allowed.get(p.id()).name())))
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
