package com.yourtrip.backend.destination;

import static com.yourtrip.backend.destination.DefaultRegion.REGION;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin")
public class AdminDestinationController {
    private final JdbcClient jdbc;
    private final com.yourtrip.backend.account.Accounts accounts;

    public AdminDestinationController(JdbcClient jdbc, com.yourtrip.backend.account.Accounts accounts) {
        this.jdbc = jdbc;
        this.accounts = accounts;
    }

    public record Area(long id, String city, String name) {}
    public record Details(String name, Long areaId, String category, String interest, Long estimatedVnd) {}
    public record Status(Boolean open) {}

    @GetMapping("/areas")
    public List<Area> areas() {
        accounts.requireAdmin();
        return jdbc.sql("SELECT id, city, name FROM area WHERE city=? ORDER BY name").param(REGION.city())
                .query(Area.class).list();
    }

    private static boolean valid(String value, int limit) {
        return value != null && !value.isBlank() && value.strip().length() <= limit;
    }

    private JdbcClient.StatementSpec details(String sql, Details d) {
        if (!valid(d.name(), 180) || !valid(d.category(), 80) || !valid(d.interest(), 80)
                || d.estimatedVnd() == null || d.estimatedVnd() < 0 || d.areaId() == null
                || jdbc.sql("SELECT id FROM area WHERE id = ? AND city=?").params(d.areaId(),REGION.city()).query(Long.class).optional().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return jdbc.sql(sql).param("name", d.name().strip()).param("area", d.areaId())
                .param("category", d.category().strip()).param("interest", d.interest().strip())
                .param("cost", d.estimatedVnd());
    }

    @PostMapping("/destinations")
    @ResponseStatus(HttpStatus.CREATED)
    public void create( @RequestBody Details d) {
        accounts.requireAdmin();
        details("""
                INSERT INTO destination (name, area_id, category, interest, estimated_vnd)
                VALUES (:name, :area, :category, :interest, :cost)
                """, d).update();
    }

    @PutMapping("/destinations/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void update(
                       @PathVariable long id, @RequestBody Details d) {
        accounts.requireAdmin();
        checkUpdated(details("""
                UPDATE destination SET name=:name, area_id=:area, category=:category,
                    interest=:interest, estimated_vnd=:cost, cost_confirmed=true WHERE id=:id AND region_verified
                    AND area_id IN (SELECT id FROM area WHERE city=:city)
                """, d).param("city",REGION.city()).param("id", id).update());
    }

    @PatchMapping("/destinations/{id}/status")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void status(
                       @PathVariable long id, @RequestBody Status status) {
        accounts.requireAdmin();
        if (status.open() == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        checkUpdated(jdbc.sql("UPDATE destination SET is_open=? WHERE id=? AND region_verified AND area_id IN (SELECT id FROM area WHERE city=?)")
                .params(status.open(), id, REGION.city()).update());
    }

    private static void checkUpdated(int rows) {
        if (rows == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
