package com.yourtrip.backend.destination.community;

import com.yourtrip.backend.account.Accounts;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static com.yourtrip.backend.destination.DefaultRegion.REGION;

@RestController
@RequestMapping("/api")
public class ReviewController {
    private final Accounts accounts;
    private final JdbcClient db;
    private final PlaceRatings ratings;
    public ReviewController(Accounts accounts,JdbcClient db,PlaceRatings ratings){
        this.accounts=accounts; this.db=db; this.ratings=ratings;
    }
    public record Input(java.math.BigDecimal stars,String comment) {}
    public record Decision(String status,Long revision) {}
    public record Review(long id,String name,int stars,String comment,String status,long revision,
                         boolean mine,String destination,long destinationId,String updated) {}
    public record ThreadView(String role,List<Review> reviews,PlaceRatings.Rating rating) {}
    private static final String SQL="""
        SELECT r.id,COALESCE(u.display_name,'Khách YourTrip'),r.stars,r.comment_text,r.status,r.revision,
               r.account_id,d.name,d.id,r.updated_at
        FROM destination_review r JOIN app_account u ON r.account_id=u.id
        JOIN destination d ON d.id=r.destination_id JOIN area a ON a.id=d.area_id
        WHERE d.region_verified AND a.city=?
        """;
    private List<Review> list(Long place,long user) {
        var q=db.sql(SQL+(place==null?"":" AND d.id=? AND (r.status='APPROVED' OR r.account_id=?)")
                +" ORDER BY r.updated_at DESC,r.id DESC").param(REGION.city());
        if(place!=null)q=q.params(place,user);
        return q.query((rs,n)->new Review(rs.getLong(1),rs.getString(2),rs.getInt(3),rs.getString(4),
                rs.getString(5),rs.getLong(6),rs.getLong(7)==user,rs.getString(8),rs.getLong(9),
                rs.getTimestamp(10).toInstant().toString())).list();
    }
    private long customer(){
        var user=accounts.current();
        if(!user.role().equals("CUSTOMER"))throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return user.id();
    }
    @GetMapping("/destinations/{id}/reviews")
    public ThreadView reviews(@PathVariable long id,jakarta.servlet.http.HttpServletResponse response){
        response.setHeader("Cache-Control","private, no-store");
        ratings.key(id);
        var viewer=accounts.viewer();
        var entries=list(id,viewer==null?0:viewer.id());
        var stars=entries.stream().filter(r->r.status().equals("APPROVED")).mapToInt(Review::stars).summaryStatistics();
        return new ThreadView(viewer==null?"GUEST":viewer.role(),entries,stars.getCount()==0?null:
                new PlaceRatings.Rating(stars.getAverage(),stars.getCount()));
    }
    @PutMapping("/destinations/{id}/reviews/me")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void save(@PathVariable long id,@RequestBody Input input){
        long owner=customer();
        ratings.key(id);
        String text=input.comment()==null?"":input.comment().strip();
        if(input.stars()==null || input.stars().stripTrailingZeros().scale()>0 || input.stars().doubleValue()<1 || input.stars().doubleValue()>5 || text.length()>1000)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        db.sql("""
            INSERT INTO destination_review(destination_id,account_id,stars,comment_text) VALUES(?,?,?,?)
            ON DUPLICATE KEY UPDATE stars=?,comment_text=?,status='PENDING',revision=revision+1,updated_at=CURRENT_TIMESTAMP
            """).params(id,owner,input.stars(),text,input.stars(),text).update();
    }
    @DeleteMapping("/destinations/{id}/reviews/me")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long id){
        long owner=customer();
        if(db.sql("DELETE FROM destination_review WHERE destination_id=? AND account_id=?").params(id,owner).update()==0)
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
    @GetMapping("/admin/reviews")
    public List<Review> admin(){accounts.requireAdmin();return list(null,0);}

    @PatchMapping("/admin/reviews/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void moderate(@PathVariable long id,@RequestBody Decision input){
        accounts.requireAdmin();
        if(input.revision()==null || !("APPROVED".equals(input.status()) || "HIDDEN".equals(input.status())))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        if(db.sql("""
            UPDATE destination_review r JOIN destination d ON d.id=r.destination_id JOIN area a ON a.id=d.area_id
            SET r.status=?,r.revision=r.revision+1 WHERE r.id=? AND r.revision=? AND d.region_verified AND a.city=?
            """).params(input.status(),id,input.revision(),REGION.city()).update()==0)
            throw new ResponseStatusException(HttpStatus.CONFLICT);
    }
}
