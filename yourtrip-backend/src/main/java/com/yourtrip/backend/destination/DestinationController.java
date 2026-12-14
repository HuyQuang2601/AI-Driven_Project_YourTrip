package com.yourtrip.backend.destination;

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

    public DestinationController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record Destination(long id, String name, String city, String area, String category, String interest, long areaId,
                              Long estimatedVnd, boolean open, boolean costConfirmed, String geoapifyPlaceId, TicketCatalog.Ticket price, List<TicketCatalog.Ticket> otherPrices) {
        @com.fasterxml.jackson.annotation.JsonProperty
        public TicketCatalog.PriceType priceType() {
            return price == null || price.validity() != TicketCatalog.Validity.CURRENT
                    ? TicketCatalog.PriceType.UNKNOWN : price.priceType();
        }
    }

    @GetMapping("/api/destinations")
    public List<Destination> destinations(@RequestParam(defaultValue = "") String city,
                                          @RequestParam(defaultValue = "") String category, @RequestParam(defaultValue = "") String interest) {
        geoapify.ensureCatalog();
        return jdbc.sql("""
                SELECT d.id, d.name, a.city, a.name AS area, d.category, d.interest, a.id AS area_id, d.estimated_vnd, d.is_open, d.cost_confirmed, d.geoapify_id
                FROM destination d JOIN area a ON a.id = d.area_id
                WHERE (:city = '' OR a.city = :city) AND (:category = '' OR d.category = :category)
                AND (:interest = '' OR d.interest = :interest)
                ORDER BY d.id
                """)
                .param("city", city.trim())
                .param("category", category.trim()).param("interest", interest.trim())
                .query((rs, row) -> {
                    String external = rs.getString("geoapify_id");
                    long stored = rs.getLong("estimated_vnd");
                    Long estimate = tickets.estimate(external,rs.getBoolean("cost_confirmed"),stored);
                    return new Destination(rs.getLong("id"), rs.getString("name"),
                        rs.getString("city"), rs.getString("area"), rs.getString("category"),
                        rs.getString("interest"), rs.getLong("area_id"), estimate,
                        rs.getBoolean("is_open"),estimate != null,external,tickets.find(external),tickets.alternatives(external));
                })
                .list();
    }
}
