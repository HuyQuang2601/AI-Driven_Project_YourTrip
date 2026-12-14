package com.yourtrip.backend.destination;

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
    private static final List<String> GROUPS=List.of("tourism","catering","accommodation","entertainment","leisure","beach","natural","religion","commercial","sport");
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
        if(catalog!=null) catalog.store(highlights().places());
        if(key.isBlank()) {
            lastSync=System.currentTimeMillis();
            return;
        }
        var response=list(0,"all");
        if(!response.getStatusCode().is2xxSuccessful() && (catalog==null || !catalog.hasOpenPlaces()))
            throw new org.springframework.web.server.ResponseStatusException(response.getStatusCode(),"Không đồng bộ được danh mục Geoapify.");
        lastSync=System.currentTimeMillis();
    }

    public record Place(String id,String name,String address,List<String> categories,TicketCatalog.Ticket price,List<TicketCatalog.Ticket> otherPrices) {
        @com.fasterxml.jackson.annotation.JsonProperty
        public TicketCatalog.PriceType priceType() {
            return price == null || price.validity() != TicketCatalog.Validity.CURRENT
                    ? TicketCatalog.PriceType.UNKNOWN : price.priceType();
        }
        public Place(String id,String name,String address,List<String> categories) {
            this(id,name,address,categories,null,List.of());
        }
    }
    public record Page(List<Place> places,Integer nextOffset) {}

    @GetMapping("/highlights")
    public Page highlights() {
        var spots = REGION.places().stream().map(p -> new Place(p.id(),p.name(),p.address(),
                p.categories(),tickets.find(p.id()),tickets.alternatives(p.id()))).toList();
        return new Page(spots,null);
    }

    @GetMapping
    public ResponseEntity<?> list(@RequestParam(defaultValue="0") int offset,@RequestParam(defaultValue="all") String group) {
        if(offset<0 || offset>Integer.MAX_VALUE-PAGE_SIZE || (!group.equals("all") && !GROUPS.contains(group)))
            return error(400,"Bộ lọc không hợp lệ.");
        if(key.isBlank()) return error(503,"Chưa cấu hình khóa Geoapify cho YourTrip.");
        var filter=REGION.filter();
        var query=Map.of("filter",filter,"categories",group.equals("all")?GROUPS:List.of(group),
                "lang","vi","limit",PAGE_SIZE,"offset",offset);
        try {
            var request=HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(15))
                    .header("Content-Type","application/json").header("x-api-key",key.strip())
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(query))).build();
            var response=client.send(request,HttpResponse.BodyHandlers.ofString());
            if(response.statusCode()==429) return error(429,"Đã chạm hạn mức Geoapify. Vui lòng thử lại sau.");
            if(response.statusCode()!=200) return error(502,"Geoapify chưa trả được dữ liệu. Kiểm tra khóa API hoặc thử lại sau.");
            var features=json.readTree(response.body()).path("features");
            if(!features.isArray()) return error(502,"Dữ liệu Geoapify không hợp lệ.");
            var places=new ArrayList<Place>();
            for(var feature:features) {
                var p=feature.path("properties");
                var categories=new ArrayList<String>();
                for(var category:p.path("categories")) categories.add(category.asString());
                String id=p.path("place_id").asString("");
                places.add(new Place(id.isBlank()?null:id,p.path("name").asString(p.path("address_line1").asString("Địa điểm")),
                        p.path("formatted").asString(""),categories,tickets == null ? null : tickets.find(id),
                        tickets == null ? List.of() : tickets.alternatives(id)));
            }
            if(catalog!=null) catalog.store(places);
            return ResponseEntity.ok().cacheControl(org.springframework.http.CacheControl.noStore())
                    .body(new Page(places,features.size()==PAGE_SIZE?offset+PAGE_SIZE:null));
        } catch(InterruptedException e) {
            Thread.currentThread().interrupt();return error(503,"Yêu cầu đã gián đoạn.");
        } catch(IOException | tools.jackson.core.JacksonException e) {
            return error(502,"Không tải được địa điểm từ Geoapify.");
        }
    }

    public record Media(String image, String sourceUrl, String credit, String license,
                        String licenseUrl, String title) {}
    private static final Media EMPTY = new Media(null,null,null,null,null,null);

    @GetMapping("/details")
    public Media details(@RequestParam String id) {
        if (id.isBlank() || id.length() > 2048) return EMPTY;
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
                var media = properties.path("wiki_and_media");
                String image = media.path("image").asString("");
                if (!TicketCatalog.webUrl(image) || image.contains(key.strip())) {
                    if (fallback != EMPTY) return fallback;
                    return images.resolve(media).orElse(EMPTY);
                }
                String commons = media.path("wikimedia_commons").asString("");
                String wiki = media.path("wikipedia").asString("");
                String source = image;
                if (commons.startsWith("File:"))
                    source = "https://commons.wikimedia.org/wiki/File:" + encode(commons.substring(5));
                else if (wiki.matches("[a-z-]{2,15}:.+")) {
                    String[] parts = wiki.split(":",2);
                    source = "https://" + parts[0] + ".wikipedia.org/wiki/" + encode(parts[1]);
                }
                return new Media(image,source,media.path("image_attribution").asString(
                    media.path("image_author").asString("")),media.path("image_license").asString(""),null,null);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException | tools.jackson.core.JacksonException | IllegalArgumentException ignored) {
            // Never log upstream bodies, request headers or credentials.
        }
        return fallback;
    }

    private static String encode(String text) {
        return URLEncoder.encode(text,StandardCharsets.UTF_8).replace("+","%20");
    }

    private static ResponseEntity<?> error(int status,String message) {
        return ResponseEntity.status(status).body(Map.of("message",message));
    }
}
