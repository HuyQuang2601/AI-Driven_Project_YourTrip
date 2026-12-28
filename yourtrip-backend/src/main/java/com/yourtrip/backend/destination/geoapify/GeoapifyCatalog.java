package com.yourtrip.backend.destination.geoapify;

import com.yourtrip.backend.destination.pricing.CostKind;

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
    public boolean contains(String id) {
        if (REGION.places().stream().anyMatch(p -> p.id().equals(id))) return true;
        return db.sql("""
            SELECT EXISTS(SELECT 1 FROM destination d JOIN area a ON a.id=d.area_id
                WHERE a.city=? AND d.region_verified AND d.geoapify_key=SHA2(?,256) AND BINARY d.geoapify_id=BINARY ?)
            """).params(REGION.city(),id,id).query(Boolean.class).single();
    }

    public boolean hasOpenPlaces() {
        return db.sql("SELECT EXISTS(SELECT 1 FROM destination d JOIN area a ON a.id=d.area_id WHERE d.region_verified AND d.is_open AND d.geoapify_id IS NOT NULL AND a.city=?)").param(REGION.city())
                .query(Boolean.class).single();
    }
    @Transactional
    public synchronized void store(List<GeoapifyController.Place> places) {
        Map<String,Long> areas=new HashMap<>();
        for(var place:places) {
            // Unidentified results are display-only. Never create a name-based ID.
            if(place.id()==null || place.id().isBlank()) continue;
            String areaName=place.areaName()==null || place.areaName().isBlank()?"Khu vực Geoapify":clip(place.areaName(),120);
            long area=areas.computeIfAbsent(areaName,name->{
                db.sql("INSERT IGNORE INTO area(city,name) VALUES(?,?)").params(REGION.city(),name).update();
                return db.sql("SELECT id FROM area WHERE city=? AND name=?").params(REGION.city(),name).query(Long.class).single();
            });
            String key;
            try {key=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(place.id().getBytes(StandardCharsets.UTF_8)));}
            catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
            String original=place.categories().isEmpty()?"tourism":place.categories().get(0);
            String category=clip(CostKind.representative(place.categories()),80);
            db.sql("""
                    INSERT INTO destination(area_id,name,category,interest,estimated_vnd,is_open,geoapify_id,geoapify_key,cost_confirmed,geo_lon,geo_lat,geo_groups,geo_address)
                    VALUES(?,?,?,'Khám phá',0,true,?,?,false,?,?,?,?) AS incoming
                    ON DUPLICATE KEY UPDATE region_verified=TRUE,
                        geo_lon=incoming.geo_lon, geo_lat=incoming.geo_lat,
                        geo_groups=incoming.geo_groups, geo_address=incoming.geo_address,
                        category=IF(NOT destination.cost_confirmed AND destination.category=?, ?, destination.category)
                    """).params(area,clip(place.name(),180),category,place.id(),key,place.lon(),place.lat(),
                            String.join(",",place.groups()),clip(place.address(),512),clip(original,80),category).update();
        }
    }
    private static String clip(String s,int length){return s.substring(0,Math.min(length,s.length()));}
}
