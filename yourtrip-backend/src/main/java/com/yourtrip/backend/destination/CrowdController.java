package com.yourtrip.backend.destination;

import static com.yourtrip.backend.destination.DefaultRegion.REGION;
import com.yourtrip.backend.account.Accounts;
import java.time.LocalDate;
import java.time.DayOfWeek;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/crowd")
public class CrowdController {
    public enum Period { WEEK, MONTH }
    public enum Level { BUSY, QUIET }
    public record Report(Long areaId, Period period, LocalDate start, Level level, String source) {}
    private final Accounts accounts;
    private final JdbcClient db;
    public CrowdController(Accounts accounts, JdbcClient db) { this.accounts=accounts; this.db=db; }

    @GetMapping
    public List<Report> list() {
        accounts.requireAdmin();
        return db.sql("""
                SELECT area_id, period_type, period_start, crowd_level, source FROM crowd_report
                WHERE area_id IN (SELECT id FROM area WHERE city=?)
                ORDER BY period_start DESC, area_id, period_type
                """).param(REGION.city()).query((r,n)->new Report(r.getLong(1),Period.valueOf(r.getString(2)),
                        r.getDate(3).toLocalDate(),Level.valueOf(r.getString(4)),r.getString(5))).list();
    }

    @PutMapping
    public Report put(@RequestBody Report r) {
        accounts.requireAdmin();
        if(r.areaId()==null || r.period()==null || r.level()==null || r.start()==null
                || r.source()==null || r.source().isBlank() || r.source().strip().length()>250
                || (r.period()==Period.MONTH && r.start().getDayOfMonth()!=1)
                || (r.period()==Period.WEEK && r.start().getDayOfWeek()!=DayOfWeek.MONDAY)
                || db.sql("SELECT id FROM area WHERE id=? AND city=?").params(r.areaId(),REGION.city()).query(Long.class).optional().isEmpty())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        String source=r.source().strip();
        db.sql("""
                INSERT INTO crowd_report(area_id,period_type,period_start,crowd_level,source) VALUES(?,?,?,?,?)
                ON DUPLICATE KEY UPDATE crowd_level=?,source=?
                """).params(r.areaId(),r.period().name(),r.start(),r.level().name(),source,r.level().name(),source).update();
        return new Report(r.areaId(),r.period(),r.start(),r.level(),source);
    }
}
