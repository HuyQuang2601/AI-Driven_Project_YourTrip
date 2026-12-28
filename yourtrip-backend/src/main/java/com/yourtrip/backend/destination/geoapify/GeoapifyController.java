package com.yourtrip.backend.destination.geoapify;

import com.yourtrip.backend.destination.community.PlaceImages;
import com.yourtrip.backend.destination.community.PlaceRatings;
import com.yourtrip.backend.destination.pricing.CostKind;
import com.yourtrip.backend.destination.pricing.TicketCatalog;

import static com.yourtrip.backend.destination.DefaultRegion.REGION;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.ObjectMapper;

@RestController
@RequestMapping("/api/places")
public class GeoapifyController {
    private static final int PAGE_SIZE=40;
    @org.springframework.beans.factory.annotation.Autowired(required=false)
    private PlaceRatings ratings;
    private final java.util.concurrent.ConcurrentMap<String,Long> synced=new java.util.concurrent.ConcurrentHashMap<>();
    private final HttpClient client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final ObjectMapper json;
    private final WikimediaImages images;
    private final String key;
    private final URI endpoint;
    @org.springframework.beans.factory.annotation.Autowired(required=false)
    private GeoapifyCatalog catalog;

    @org.springframework.beans.factory.annotation.Autowired
    public GeoapifyController(ObjectMapper json,@Value("${GEOAPIFY_API_KEY:}") String key,TicketCatalog tickets) {
        this(json,key,URI.create("https://api.geoapify.com/v2/places"),tickets);
    }
    GeoapifyController(ObjectMapper json,String key,URI endpoint) {
        this(json,key,endpoint,null);
    }
    GeoapifyController(ObjectMapper json,String key,URI endpoint,TicketCatalog tickets) {
        this.json=json;this.key=key;this.endpoint=endpoint;this.tickets=tickets;
        this.images=new WikimediaImages(json,client);
    }

    private final TicketCatalog tickets;

    private volatile long lastSync;
    public synchronized void ensureCatalog() {
        if(System.currentTimeMillis()-lastSync<300000) return;
        highlights();
        if(key.isBlank()) {
            lastSync=System.currentTimeMillis();
            return;
        }
        var tasks=REGION.groups().keySet().stream()
                .filter(group->System.currentTimeMillis()-synced.getOrDefault(group,0L)>=300000)
                .map(group->java.util.concurrent.CompletableFuture.runAsync(()->list(0,group))).toList();
        tasks.forEach(java.util.concurrent.CompletableFuture::join);
        lastSync=System.currentTimeMillis();
    }

    public record Place(String id,String name,String address,List<String> categories,TicketCatalog.Ticket price,List<TicketCatalog.Ticket> otherPrices,
                        Double lon,Double lat,List<String> groups,PlaceRatings.Rating rating,String areaName,Long destinationId,long trips,long selections,long travelers,PlaceImages.Image adminImage) {
        @com.fasterxml.jackson.annotation.JsonProperty
        public Long distanceMeters() { return lon==null || lat==null ? null : Math.round(REGION.meters(lon,lat)); }
        @com.fasterxml.jackson.annotation.JsonProperty
        public CostKind costKind() {
            return price != null ? price.costKind() : CostKind.of(CostKind.representative(categories));
        }
        @com.fasterxml.jackson.annotation.JsonProperty
        public TicketCatalog.PriceType priceType() {
            return price == null || price.validity() != TicketCatalog.Validity.CURRENT
                    ? TicketCatalog.PriceType.UNKNOWN : price.priceType();
        }
        public Place(String id,String name,String address,List<String> categories) {
            this(id,name,address,categories,null,List.of(),null,null,REGION.matching(categories),null,null,null,0,0,0,null);
        }
    }
    @org.springframework.beans.factory.annotation.Autowired
    private PlaceImages adminImages;
    public record Page(List<Place> places,Integer nextOffset) {}

    private Page page(List<Place> places,Integer next) {
        if(catalog==null)return new Page(places,next);
        catalog.store(places);
        var byGeo=new HashMap<String,PlaceRatings.Summary>();
        for(var entry:ratings.summaries().values())if(entry.geoId()!=null)byGeo.put(entry.geoId(),entry);
        return new Page(places.stream().map(p->{
            var stats=byGeo.get(p.id());
            if(stats==null)return p;
            return new Place(p.id(),p.name(),p.address(),p.categories(),p.price(),p.otherPrices(),p.lon(),p.lat(),
                    p.groups(),stats.rating(),p.areaName(),stats.destinationId(),stats.trips(),stats.selections(),stats.travelers(),
                    adminImages.find(p.id(),stats.destinationId()));
        }).toList(),next);
    }

    private Place place(String id,String name,String address,List<String> categories,double lon,double lat,String group,String areaName) {
        var groups=new ArrayList<>(REGION.matching(categories));
        if(!group.equals("all") && !groups.contains(group)) groups.add(group);
        return new Place(id,name,address,categories,tickets==null?null:tickets.find(id),
                tickets==null?List.of():tickets.alternatives(id),lon,lat,groups,null,areaName,null,0,0,0,null);
    }

    @GetMapping("/highlights")
    public Page highlights() {
        var spots = REGION.places().stream().map(p -> place(p.id(),p.name(),p.address(),
                p.categories(),p.lon(),p.lat(),"tourism",Arrays.stream(p.address().split(", ")).filter(x->x.startsWith("Phường ")||x.startsWith("Xã ")).findFirst().orElse(null))).toList();
        return page(spots,null);
    }

    @GetMapping
    public ResponseEntity<?> list(@RequestParam(defaultValue="0") int offset,@RequestParam(defaultValue="all") String group) {
        if(offset<0 || offset>Integer.MAX_VALUE-PAGE_SIZE || (!group.equals("all") && !REGION.groups().containsKey(group)))
            return error(400,"Bộ lọc không hợp lệ.");
        if(key.isBlank()) return error(503,"Chưa cấu hình khóa Geoapify cho YourTrip.");
        var filter=REGION.filter();
        var categoriesQuery=group.equals("all") ? REGION.groups().values().stream()
                .flatMap(g->g.categories().stream()).distinct().toList() : REGION.groups().get(group).categories();
        var query=Map.of("filter",filter,"categories",categoriesQuery,
                "bias",Map.of("type","proximity","lon",REGION.lon(),"lat",REGION.lat()),
                "lang","vi","limit",PAGE_SIZE,"offset",offset);
        try {
            var request=HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(15))
                    .header("Content-Type","application/json").header("x-api-key",key.strip())
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(query))).build();
            var response=client.send(request,HttpResponse.BodyHandlers.ofString());
            if(response.statusCode()==429) return error(429,"Đã chạm hạn mức Geoapify. Vui lòng thử lại sau.");
            if(offset>0 && (response.statusCode()==400 || response.statusCode()==422))
                return error(502,"Geoapify không chấp nhận trang tiếp theo. Kết quả hiện có chưa đầy đủ.");
            if(response.statusCode()!=200) return error(502,"Geoapify chưa trả được dữ liệu. Kiểm tra khóa API hoặc thử lại sau.");
            var features=json.readTree(response.body()).path("features");
            if(!features.isArray()) return error(502,"Dữ liệu Geoapify không hợp lệ.");
            var places=new ArrayList<Place>();
            var seen=new HashSet<String>();
            for(var feature:features) {
                var p=feature.path("properties");
                var coordinates=feature.path("geometry").path("coordinates");
                var x=p.path("lon").isNumber()?p.get("lon"):coordinates.path(0);
                var y=p.path("lat").isNumber()?p.get("lat"):coordinates.path(1);
                if(!x.isNumber() || !y.isNumber() || REGION.meters(x.asDouble(),y.asDouble())>REGION.radius())continue;
                var categories=new ArrayList<String>();
                for(var category:p.path("categories")) categories.add(category.asString());
                String id=p.path("place_id").asString("");
                if(!id.isBlank() && !seen.add(id))continue;
                places.add(place(id.isBlank()?null:id,p.path("name").asString(p.path("address_line1").asString("Địa điểm")),
                        p.path("formatted").asString(""),categories,x.asDouble(),y.asDouble(),group,
                        p.path("suburb").asString(p.path("district").asString(p.path("city").asString("")))));
            }
            places.sort(Comparator.comparingLong(Place::distanceMeters));
            var result=page(places,features.size()==PAGE_SIZE?offset+PAGE_SIZE:null);
            if(offset==0)synced.put(group,System.currentTimeMillis());
            return ResponseEntity.ok().cacheControl(org.springframework.http.CacheControl.noStore())
                    .body(result);
        } catch(InterruptedException e) {
            Thread.currentThread().interrupt();return error(503,"Yêu cầu đã gián đoạn.");
        } catch(IOException | tools.jackson.core.JacksonException e) {
            return error(502,"Không tải được địa điểm từ Geoapify.");
        }
    }

    public record Media(String image, String sourceUrl, String credit, String license,
                        String licenseUrl, String title) {
        @com.fasterxml.jackson.annotation.JsonProperty
        public String imageUrl() { return image; }
    }
    private static final Media EMPTY = new Media(null,null,null,null,null,null);

    @GetMapping("/details")
    public Media details(@RequestParam String id) {
        if (id.isBlank() || id.length() > 2048 || (catalog!=null && !catalog.contains(id))) return EMPTY;
        Media fallback = images.reviewed(id).orElse(EMPTY);
        if (key.isBlank()) return fallback;
        try {
            URI uri = endpoint.resolve("/v2/place-details?id=" + encode(id));
            var request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(8))
                    .header("x-api-key", key.strip()).GET().build();
            var response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) return fallback;
            for (var feature : json.readTree(response.body()).path("features")) {
                var properties = feature.path("properties");
                if (!"details".equals(properties.path("feature_type").asString(""))) continue;
                String returnedId=properties.path("place_id").asString("");
                if (!returnedId.isBlank() && !returnedId.equals(id)) continue;
                var media = properties.path("wiki_and_media");
                if (!media.isObject() || media.toString().contains(key.strip()))continue;
                String image=media.path("image").asString("").strip();
                var file=WikimediaImages.commonsFile(image);
                boolean direct=safeUrl(image) && !"commons.wikimedia.org".equalsIgnoreCase(URI.create(image).getHost());
                if(!direct) {
                    var resolved=images.resolve(media);
                    if(resolved.isPresent() && safeMedia(resolved.get()))return resolved.get();
                    continue;
                }
                String credit=media.path("image_attribution").asString("");
                if(credit.isBlank())credit=media.path("image_author").asString("");
                String license=media.path("image_license").asString("");
                String link=media.path("image_license_url").asString("");
                String ref=media.path("wikimedia_commons").asString("");
                String source=media.path("image_source").asString("");
                if(!safeUrl(source))source=WikimediaImages.commonsFile(ref).map(WikimediaImages::source).orElse(image);
                if(file.isPresent()) {
                    var metadata=images.resolve(json.createObjectNode().put("wikimedia_commons","File:"+file.get()));
                    if(metadata.isPresent() && safeMedia(metadata.get())) {
                        var m=metadata.get();
                        return new Media(image,m.sourceUrl(),m.credit(),m.license(),m.licenseUrl(),m.title());
                    }
                    if(credit.isBlank() || license.isBlank())continue;
                    source=WikimediaImages.source(file.get());
                }
                String wiki=media.path("wikipedia").asString("");
                if(source.equals(image) && wiki.matches("[a-z-]{2,15}:.+")) {
                    String[] parts=wiki.split(":",2);
                    source="https://"+parts[0]+".wikipedia.org/wiki/"+encode(parts[1]);
                }
                var result=new Media(image,source,credit,license,safeUrl(link)?link:null,file.orElse(null));
                if(safeMedia(result))return result;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException | tools.jackson.core.JacksonException | IllegalArgumentException ignored) {
            // Never log upstream bodies, request headers or credentials.
        }
        return fallback;
    }

    private boolean safeUrl(String url) {
        if(!TicketCatalog.webUrl(url))return false;
        String decoded=URI.create(url).getSchemeSpecificPart();
        return !decoded.contains(key.strip()) && !url.contains(key.strip())
                && !decoded.matches("(?is).*[?&](?:api[_-]?key|key|access_token|x-api-key)=.*");
    }

    private boolean safeMedia(Media media) {
        return safeUrl(media.image()) && safeUrl(media.sourceUrl())
                && (media.licenseUrl()==null || safeUrl(media.licenseUrl()))
                && !media.toString().contains(key.strip());
    }

    private static String encode(String text) {
        return URLEncoder.encode(text,StandardCharsets.UTF_8).replace("+","%20");
    }

    private static ResponseEntity<?> error(int status,String message) {
        return ResponseEntity.status(status).body(Map.of("message",message));
    }
}
