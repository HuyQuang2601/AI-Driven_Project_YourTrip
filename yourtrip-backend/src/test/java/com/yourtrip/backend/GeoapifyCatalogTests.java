package com.yourtrip.backend;

import com.yourtrip.backend.destination.geoapify.GeoapifyCatalog;
import com.yourtrip.backend.destination.geoapify.GeoapifyController;

import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
class GeoapifyCatalogTests {
    @Autowired GeoapifyCatalog catalog;
    @Autowired JdbcClient db;
    @Test void upgradesImportedParentCategoryWithoutChangingManualEdits() {
        String external="test-"+UUID.randomUUID();
        catalog.store(List.of(new GeoapifyController.Place(external,"Lotte Cinema Thăng Long","Hà Nội",List.of("entertainment"))));
        var places=List.of(new GeoapifyController.Place(external,"Lotte Cinema Thăng Long","Hà Nội",List.of("entertainment","entertainment.cinema")));
        catalog.store(places);
        var sql="SELECT category FROM destination WHERE geoapify_id=?";
        assertEquals("entertainment.cinema",db.sql(sql).param(external).query(String.class).single());
        db.sql("UPDATE destination SET category='Rạp phim' WHERE geoapify_id=?").param(external).update();
        catalog.store(places);
        assertEquals("Rạp phim",db.sql(sql).param(external).query(String.class).single());
    }

    @Test void importsOnceAndPreservesAdminEdits() {
        String external="test-"+UUID.randomUUID();
        var places=List.of(new GeoapifyController.Place(external,"Real place","Hà Nội",List.of("tourism")));
        catalog.store(places);
        long id=db.sql("SELECT id FROM destination WHERE geoapify_id=?").param(external).query(Long.class).single();
        assertFalse(db.sql("SELECT cost_confirmed FROM destination WHERE id=?").param(id).query(Boolean.class).single());
        db.sql("UPDATE destination SET is_open=false,estimated_vnd=100,cost_confirmed=true WHERE id=?").param(id).update();
        db.sql("UPDATE destination SET region_verified=false WHERE id=?").param(id).update();
        assertFalse(catalog.contains(external));
        catalog.store(places);
        assertTrue(catalog.contains(external));
        assertEquals(1,db.sql("SELECT COUNT(*) FROM destination WHERE geoapify_id=?").param(external).query(Integer.class).single());
        assertFalse(db.sql("SELECT is_open FROM destination WHERE id=?").param(id).query(Boolean.class).single());
        assertEquals(100L,db.sql("SELECT estimated_vnd FROM destination WHERE id=?").param(id).query(Long.class).single());
    }
}
