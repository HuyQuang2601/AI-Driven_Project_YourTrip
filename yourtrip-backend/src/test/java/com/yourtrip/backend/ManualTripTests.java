package com.yourtrip.backend;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT)
class ManualTripTests {
    @LocalServerPort int port;
    @Autowired JdbcClient db;

    @Test void opensDaNangAfterHanoiPreview() throws Exception {
        var owner = new TestSession(port);
        try {
            owner.signup();
            owner.login();
            long place = db.sql("SELECT id FROM destination WHERE name='Bảo tàng Điêu khắc Chăm'").query(Long.class).single();
            var old = owner.ok("POST","trips","{\"name\":\"Đà Nẵng\",\"days\":1,\"budget\":90000}",201);
            String path = "trips/"+old.get("id").asString();
            assertEquals(409,owner.call("POST",path+"/days/1/activities","{\"destinationId\":"+place+"}").statusCode());
            // Reproduce an activity saved before the region restriction.
            db.sql("""
                    INSERT INTO activity(day_id,destination_id,position,cost_vnd)
                    SELECT td.id,?,1,60000 FROM trip_day td JOIN trip t ON t.id=td.trip_id WHERE t.public_id=?
                    """).params(place,old.get("id").asString()).update();
            var saved=owner.ok("GET",path,"",200);
            assertEquals("60000",saved.path("total").asString());
            var plan = owner.ok("POST","plans/preview","""
                {"name":"Hà Nội","days":6,"budget":900000,"guests":1,"preferences":"","demo":true}
                """,200);
            assertEquals("190000",plan.path("estimate").path("confirmed").asString());
            assertEquals(3,plan.path("estimate").path("missing").size());
            assertTrue(plan.toString().contains("2026-12-14"));
            assertFalse(plan.toString().contains("Điêu khắc Chăm"));
            assertEquals(saved,owner.ok("GET",path,"",200));
        } finally {
            db.sql("DELETE FROM plan_preview WHERE owner_id IN (SELECT id FROM app_account WHERE email=?)").param(owner.email).update();
            db.sql("DELETE FROM trip WHERE owner_id IN (SELECT id FROM app_account WHERE email=?)").param(owner.email).update();
            db.sql("DELETE FROM app_account WHERE email=?").param(owner.email).update();
        }
    }

    @Test void unknownTicketDoesNotBecomeFree() throws Exception {
        var owner = new TestSession(port);
        var name = "unpriced-" + java.util.UUID.randomUUID();
        try {
            owner.signup();
            owner.login();
            db.sql("""
                INSERT INTO destination(area_id,name,category,interest,estimated_vnd,cost_confirmed,geoapify_id)
                SELECT MIN(id),?,'Tour','art',0,false,? FROM area WHERE city='Hà Nội'
                """).params(name,name).update();
            long id = db.sql("SELECT id FROM destination WHERE geoapify_id=?").param(name).query(Long.class).single();
            var trip = owner.ok("POST","trips","{\"name\":\"Test\",\"days\":1,\"budget\":100}",201);
            String path = "trips/" + trip.get("id").asString() + "/days/1/activities";
            var updated = owner.ok("POST",path,"{\"destinationId\":"+id+"}",200);
            assertTrue(updated.get("total").isNull());
            assertTrue(updated.get("remaining").isNull());
            var day = updated.get("days").get(0);
            assertTrue(day.get("total").isNull());
            assertTrue(day.get("activities").get(0).get("cost").isNull());
            // Legacy activity with a saved cost even though today's catalog has no price.
            db.sql("UPDATE activity SET cost_vnd=420000 WHERE id=?")
                    .param(day.get("activities").get(0).get("id").asLong()).update();
            var reopened=owner.ok("GET","trips/"+trip.get("id").asString(),"",200);
            assertEquals("420000",reopened.path("estimate").path("confirmed").asString());
            assertEquals("420000",reopened.get("total").asString());
        } finally {
            db.sql("DELETE FROM trip WHERE owner_id IN (SELECT id FROM app_account WHERE email=?)").param(owner.email).update();
            db.sql("DELETE FROM app_account WHERE email=?").param(owner.email).update();
            db.sql("DELETE FROM destination WHERE geoapify_id=?").param(name).update();
        }
    }

    @Test
    void personalTripsAndSessionLifecycle() throws Exception {
        var owner=new TestSession(port);
        var other=new TestSession(port);
        try {
            owner.signup(); other.signup();
            assertEquals(409,owner.call("POST","auth/register",owner.credentials).statusCode());
            assertEquals(401,owner.call("POST","auth/login",owner.credentials.replace("test-password","incorrect")).statusCode());
            assertEquals(401,owner.call("GET","trips","").statusCode());
            owner.login(); other.login();
            assertEquals(403,other.call("GET","admin/areas","").statusCode());
            var trip=owner.ok("POST","trips","{\"name\":\"Demo\",\"days\":2,\"budget\":100}",201);
            String path="trips/"+trip.get("id").asString(), day=path+"/days/1/", expenses=path+"/days/2/expenses";
            assertEquals(2,trip.get("days").size());
            assertEquals(1,owner.ok("GET","trips","",200).size());
            assertEquals(0,other.ok("GET","trips","",200).size());
            assertEquals(404,other.call("GET",path,"").statusCode());
            String marker="activity-"+owner.email;
            db.sql("""
                INSERT INTO destination(area_id,name,category,interest,estimated_vnd)
                SELECT MIN(id),?,'Tour','art',60000 FROM area WHERE city='Hà Nội'
                """).param(marker).update();
            var place=db.sql("SELECT id FROM destination WHERE name=?").param(marker).query(Long.class).single();
            String add="{\"destinationId\":"+place+"}";
            assertEquals(404,other.call("POST",day+"activities",add).statusCode());
            owner.ok("POST",day+"activities",add,200);
            var items=owner.ok("POST",day+"activities",add,200).get("days").get(0).get("activities");
            long first=items.get(0).get("id").asLong(), second=items.get(1).get("id").asLong();
            var move="{\"direction\":-1}";
            assertEquals(404,other.call("PATCH",day+"activities/"+second,move).statusCode());
            owner.ok("PATCH",day+"activities/"+second,move,200);
            assertEquals(second,owner.ok("GET",path,"",200).get("days").get(0).get("activities").get(0).get("id").asLong());
            assertEquals(404,other.call("DELETE",day+"activities/"+first,"").statusCode());
            owner.ok("DELETE",day+"activities/"+first,"",200);
            assertEquals(400,owner.call("POST",expenses,"{\"label\":\"Taxi\",\"amount\":-1}").statusCode());
            var cost=items.get(1).get("cost").asLong();
            var charge="{\"label\":\"Taxi\",\"amount\":150}";
            assertEquals(404,other.call("POST",expenses,charge).statusCode());
            var saved=owner.ok("POST",expenses,charge,200);
            assertEquals(Long.toString(cost+150),saved.get("total").asString());
            assertEquals(Long.toString(100-cost-150),saved.get("remaining").asString());
            var dayTwo=saved.get("days").get(1);
            assertEquals("150",dayTwo.get("total").asString());
            var expense=expenses+"/"+dayTwo.get("expenses").get(0).get("id").asLong();
            assertEquals(404,other.call("DELETE",expense,"").statusCode());
            owner.ok("DELETE",expense,"",200);
            owner.ok("DELETE",day+"activities/"+second,"",200);
            assertEquals("100",owner.ok("GET",path,"",200).get("remaining").asString());
            assertEquals(204,owner.call("POST","auth/logout","{}").statusCode());
            assertEquals(401,owner.call("GET",path,"").statusCode());
        } finally {
            db.sql("DELETE FROM trip WHERE owner_id IN (SELECT id FROM app_account WHERE email IN (?,?))").params(owner.email,other.email).update();
            db.sql("DELETE FROM destination WHERE name=?").param("activity-"+owner.email).update();
            db.sql("DELETE FROM app_account WHERE email IN (?,?)").params(owner.email,other.email).update();
        }
    }
}
