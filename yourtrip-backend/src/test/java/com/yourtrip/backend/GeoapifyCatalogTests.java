package com.yourtrip.backend;

import com.yourtrip.backend.destination.*;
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
    @Test void importsOnceAndPreservesAdminEdits() {
        String external="test-"+UUID.randomUUID();
        var places=List.of(new GeoapifyController.Place(external,"Real place","Da Nang",List.of("tourism")));
        catalog.store(places);
        long id=db.sql("SELECT id FROM destination WHERE geoapify_id=?").param(external).query(Long.class).single();
        assertFalse(db.sql("SELECT cost_confirmed FROM destination WHERE id=?").param(id).query(Boolean.class).single());
        db.sql("UPDATE destination SET is_open=false,estimated_vnd=100,cost_confirmed=true WHERE id=?").param(id).update();
        catalog.store(places);
        assertEquals(1,db.sql("SELECT COUNT(*) FROM destination WHERE geoapify_id=?").param(external).query(Integer.class).single());
        assertFalse(db.sql("SELECT is_open FROM destination WHERE id=?").param(id).query(Boolean.class).single());
        assertEquals(100L,db.sql("SELECT estimated_vnd FROM destination WHERE id=?").param(id).query(Long.class).single());
    }
}
