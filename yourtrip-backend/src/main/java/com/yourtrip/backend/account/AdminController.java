package com.yourtrip.backend.account;

import static com.yourtrip.backend.destination.DefaultRegion.REGION;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin")
public class AdminController {
    private final Accounts accounts;
    private final JdbcClient db;
    public AdminController(Accounts accounts, JdbcClient db) {
        this.accounts=accounts;
        this.db=db;
    }

    public record Customer(long id,String email,String displayName,boolean locked) {}
    public record Access(Boolean locked) {}
    public record Popular(long id,String name,String city,long trips) {}
    public record Overview(long customers,long trips,List<Popular> popular) {}

    @GetMapping("/customers")
    public List<Customer> customers(@RequestParam(defaultValue="") String q,@RequestParam(required=false) Boolean locked) {
        accounts.requireAdmin();
        return db.sql("""
                SELECT id,email,display_name,locked FROM app_account
                WHERE role='CUSTOMER' AND (LOCATE(:q,email)>0 OR LOCATE(:q,display_name)>0)
                AND (:locked IS NULL OR locked=:locked) ORDER BY id DESC
                """).param("q",q.strip()).param("locked",locked).query(Customer.class).list();
    }

    @PatchMapping("/customers/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void access(@PathVariable long id,@RequestBody Access input) {
        accounts.requireAdmin();
        if(input.locked()==null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        // Incrementing the version also revokes sessions that stay idle through an unlock.
        int changed=db.sql("""
                UPDATE app_account SET session_version=session_version+1,locked=?
                WHERE id=? AND role='CUSTOMER' AND locked<>?
                """).params(input.locked(),id,input.locked()).update();
        if(changed==0) throw new ResponseStatusException(HttpStatus.CONFLICT);
    }

    @GetMapping("/overview")
    public Overview overview() {
        accounts.requireAdmin();
        return new Overview(
            db.sql("SELECT COUNT(*) FROM app_account WHERE role='CUSTOMER'").query(Long.class).single(),
            db.sql("SELECT COUNT(*) FROM trip").query(Long.class).single(),
            db.sql("""
                SELECT d.id,d.name,r.city,COUNT(DISTINCT td.trip_id) AS trips
                FROM activity a JOIN trip_day td ON td.id=a.day_id
                JOIN destination d ON d.id=a.destination_id JOIN area r ON r.id=d.area_id
                WHERE d.region_verified AND r.city=?
                GROUP BY d.id,d.name,r.city ORDER BY trips DESC,d.id LIMIT 10
                """).param(REGION.city()).query(Popular.class).list());
    }
}
