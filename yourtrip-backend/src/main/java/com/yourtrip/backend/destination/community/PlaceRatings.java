package com.yourtrip.backend.destination.community;

import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import static com.yourtrip.backend.destination.DefaultRegion.REGION;

@Service
public class PlaceRatings {
    public record Rating(double stars,long reviews) {
        @com.fasterxml.jackson.annotation.JsonProperty
        public double score() { return (stars*reviews+4.0*50)/(reviews+50.0); }
    }
    public record Summary(long destinationId,String geoId,Rating rating,long trips,long selections,long travelers) {}
    private final JdbcClient db;
    public PlaceRatings(JdbcClient db){this.db=db;}

    // Aggregate separately so repeated activities cannot inflate the number of reviews.
    public Map<Long,Summary> summaries() {
        return db.sql("""
            SELECT d.id,d.geoapify_id,r.stars,r.reviews,p.trips,p.selections,p.travelers
            FROM destination d JOIN area a ON a.id=d.area_id
            LEFT JOIN (SELECT destination_id,AVG(stars) stars,COUNT(*) reviews
                       FROM destination_review WHERE status='APPROVED' GROUP BY destination_id) r ON r.destination_id=d.id
            LEFT JOIN (SELECT x.destination_id,COUNT(DISTINCT td.trip_id) trips,COUNT(*) selections,COUNT(DISTINCT t.owner_id) travelers
                       FROM activity x JOIN trip_day td ON td.id=x.day_id JOIN trip t ON t.id=td.trip_id GROUP BY x.destination_id) p ON p.destination_id=d.id
            WHERE d.region_verified AND a.city=?
            """).param(REGION.city()).query(rs->{
                var out=new HashMap<Long,Summary>();
                while(rs.next()){
                    long n=rs.getLong(4);
                    out.put(rs.getLong(1),new Summary(rs.getLong(1),rs.getString(2),
                        n==0?null:new Rating(rs.getDouble(3),n),rs.getLong(5),rs.getLong(6),rs.getLong(7)));
                }
                return out;
            });
    }

    public String key(long id) {
        return db.sql("""
            SELECT d.id,d.geoapify_id FROM destination d JOIN area a ON a.id=d.area_id
            WHERE d.id=? AND d.region_verified AND a.city=?
            """).params(id,REGION.city()).query((rs,n)->rs.getString(2)==null?"local:"+id:rs.getString(2))
            .optional().orElseThrow(()->new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND));
    }
}
