package com.yourtrip.backend.destination;

import static com.yourtrip.backend.destination.DefaultRegion.REGION;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GeoapifyCatalog {
    private final JdbcClient db;
    public GeoapifyCatalog(JdbcClient db){this.db=db;}
    public boolean hasOpenPlaces() {
        return db.sql("SELECT EXISTS(SELECT 1 FROM destination d JOIN area a ON a.id=d.area_id WHERE d.is_open AND d.geoapify_id IS NOT NULL AND a.city=?)").param(REGION.city())
                .query(Boolean.class).single();
    }
    @Transactional
    public void store(List<GeoapifyController.Place> places) {
        db.sql("INSERT IGNORE INTO area(city,name) VALUES(?,'Khu vực Geoapify')").param(REGION.city()).update();
        long area=db.sql("SELECT id FROM area WHERE city=? AND name='Khu vực Geoapify'").param(REGION.city()).query(Long.class).single();
        for(var place:places) {
            // Unidentified results are display-only. Never create a name-based ID.
            if(place.id()==null || place.id().isBlank()) continue;
            String key;
            try {key=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(place.id().getBytes(StandardCharsets.UTF_8)));}
            catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
            String category=place.categories().isEmpty()?"tourism":place.categories().get(0);
            db.sql("""
                    INSERT INTO destination(area_id,name,category,interest,estimated_vnd,is_open,geoapify_id,geoapify_key,cost_confirmed)
                    VALUES(?,?,?,'Khám phá',0,true,?,?,false)
                    ON DUPLICATE KEY UPDATE geoapify_id=VALUES(geoapify_id)
                    """).params(area,clip(place.name(),180),clip(category,80),place.id(),key).update();
        }
    }
    private static String clip(String s,int length){return s.substring(0,Math.min(length,s.length()));}
}
