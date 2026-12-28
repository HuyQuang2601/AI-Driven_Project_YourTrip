package com.yourtrip.backend.destination;

import com.yourtrip.backend.destination.community.PlaceImages;
import com.yourtrip.backend.destination.community.PlaceRatings;
import com.yourtrip.backend.destination.geoapify.GeoapifyCatalog;
import com.yourtrip.backend.destination.geoapify.GeoapifyController;
import com.yourtrip.backend.destination.pricing.CostKind;
import com.yourtrip.backend.destination.pricing.TicketCatalog;

import static com.yourtrip.backend.destination.DefaultRegion.REGION;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class DestinationController {
    private final JdbcClient jdbc;
    @org.springframework.beans.factory.annotation.Autowired
    private GeoapifyController geoapify;
    @org.springframework.beans.factory.annotation.Autowired
    private TicketCatalog tickets;
    @org.springframework.beans.factory.annotation.Autowired
    private GeoapifyCatalog catalog;
    @org.springframework.beans.factory.annotation.Autowired
    private PlaceRatings ratings;

    public DestinationController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record Destination(long id, String name, String city, String area, String category, String interest, long areaId,
                              Long estimatedVnd, boolean open, boolean costConfirmed, String geoapifyPlaceId, TicketCatalog.Ticket price, List<TicketCatalog.Ticket> otherPrices,
                              String address, String groups, Long distanceMeters, PlaceRatings.Rating rating, long trips,long selections,long travelers,PlaceImages.Image adminImage) {
        @com.fasterxml.jackson.annotation.JsonProperty
        public CostKind costKind() { return price != null ? price.costKind() : CostKind.of(category); }
        @com.fasterxml.jackson.annotation.JsonProperty
        public TicketCatalog.PriceType priceType() {
            return price == null || price.validity() != TicketCatalog.Validity.CURRENT
                    ? TicketCatalog.PriceType.UNKNOWN : price.priceType();
        }
    }

    @org.springframework.beans.factory.annotation.Autowired
    private PlaceImages images;

    public record Prices(TicketCatalog.Ticket price,List<TicketCatalog.Ticket> otherPrices) {}

    @GetMapping("/api/places/tickets")
    public Prices prices(@RequestParam String id) {
        if(!catalog.contains(id))return new Prices(null,List.of());
        return new Prices(tickets.find(id),tickets.alternatives(id));
    }

    @GetMapping("/api/destinations")
    public List<Destination> destinations(@RequestParam(defaultValue = "") String city,
                                          @RequestParam(defaultValue = "") String category, @RequestParam(defaultValue = "") String interest) {
        if(!city.isBlank() && !REGION.city().equalsIgnoreCase(city.strip()))return List.of();
        geoapify.ensureCatalog();
        var summaries=ratings.summaries();
        return jdbc.sql("""
                SELECT d.id, d.name, a.city, a.name AS area, d.category, d.interest, a.id AS area_id, d.estimated_vnd, d.is_open, d.cost_confirmed, d.geoapify_id,d.geo_address,d.geo_groups,d.geo_lon,d.geo_lat
                FROM destination d JOIN area a ON a.id = d.area_id
                WHERE d.region_verified AND a.city = :city AND (:category = '' OR d.category = :category)
                AND (:interest = '' OR d.interest = :interest)
                ORDER BY d.id
                """)
                .param("city", REGION.city())
                .param("category", category.trim()).param("interest", interest.trim())
                .query((rs, row) -> {
                    long id=rs.getLong("id");
                    var stats=summaries.getOrDefault(id,new PlaceRatings.Summary(id,null,null,0,0,0));
                    String external = rs.getString("geoapify_id");
                    long stored = rs.getLong("estimated_vnd");
                    Long estimate = tickets.estimate(external,rs.getBoolean("cost_confirmed"),stored);
                    return new Destination(rs.getLong("id"), rs.getString("name"),
                        rs.getString("city"), rs.getString("area"), rs.getString("category"),
                        rs.getString("interest"), rs.getLong("area_id"), estimate,
                        rs.getBoolean("is_open"),estimate != null,external,tickets.find(external),tickets.alternatives(external),
                        rs.getString("geo_address"),rs.getString("geo_groups"),
                        rs.getObject("geo_lon")==null ? null : Math.round(REGION.meters(rs.getDouble("geo_lon"),rs.getDouble("geo_lat"))),
                        stats.rating(),stats.trips(),stats.selections(),stats.travelers(),images.find(external,id));
                })
                .list();
    }
}
