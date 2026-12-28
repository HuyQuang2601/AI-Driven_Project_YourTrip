package com.yourtrip.backend;

import com.yourtrip.backend.destination.pricing.TicketCatalog;
import java.nio.file.Path;

import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.ObjectMapper;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT)
class AdministrationTests {
    @TempDir static Path dir;
    @DynamicPropertySource static void settings(DynamicPropertyRegistry props) {
        props.add("yourtrip.images.file",()->dir.resolve("images.json").toString());
        props.add("yourtrip.tickets.file",()->dir.resolve("prices.json").toString());
    }
    @LocalServerPort int port;
    @Autowired JdbcClient db;
    @Autowired ObjectMapper json;

    @Test void manageImagesAndModerateReviews() throws Exception {
        var user=new TestSession(port);
        var admin=new TestSession(port);
        var other=new TestSession(port);
        var guest=new TestSession(port);
        try {
            user.signup();admin.signup();other.signup();
            db.sql("UPDATE app_account SET role='ADMIN' WHERE email=?").param(admin.email).update();
            admin.login();user.login();other.login();
            var p=guest.ok("GET","places/highlights","",200).get("places").get(0);
            long id=p.get("destinationId").asLong();
            String imageUrl="admin/images/"+id;
            String value="""
                {"imageUrl":"https://example.org/abc.jpg","sourceUrl":"https://example.org","credit":"Test","license":"CC BY","licenseUrl":""}
                """;
            String body="{\"image\":"+value+"}";
            assertEquals(403,user.call("PUT",imageUrl,body).statusCode());
            assertEquals(400,admin.call("PUT",imageUrl,body.replace("https://","javascript:")).statusCode());
            assertEquals(204,admin.call("PUT",imageUrl,body).statusCode());
            assertEquals(409,admin.call("PUT",imageUrl,body).statusCode());
            assertEquals("Test",guest.ok("GET","places/highlights","",200).get("places").get(0).path("adminImage").path("credit").asString());
            assertTrue(java.nio.file.Files.readString(dir.resolve("images.json")).contains(p.get("id").asString()));
            assertEquals(204,admin.call("PUT",imageUrl,"{\"expected\":"+value+",\"image\":null}").statusCode());
            String url="destinations/"+id+"/reviews";
            String input="{\"stars\":5,\"comment\":\"Good\"}";
            assertEquals(401,guest.call("PUT",url+"/me",input).statusCode());
            assertEquals(403,admin.call("PUT",url+"/me",input).statusCode());
            assertEquals(403,user.call("GET","admin/reviews","").statusCode());
            for(String stars:new String[]{"0","6","4.1"})assertEquals(400,user.call("PUT",url+"/me",input.replace("5",stars)).statusCode());
            assertEquals(204,user.call("PUT",url+"/me",input).statusCode());
            assertEquals(0,guest.ok("GET",url,"",200).get("reviews").size());
            var mine=user.ok("GET",url,"",200).get("reviews").get(0);
            assertTrue(mine.get("mine").asBoolean());
            String action="admin/reviews/"+mine.get("id").asLong();
            String approve="{\"status\":\"APPROVED\",\"revision\":1}";
            assertEquals(403,user.call("PATCH",action,approve).statusCode());
            assertEquals(204,admin.call("PATCH",action,approve).statusCode());
            assertEquals(5,guest.ok("GET",url,"",200).get("rating").get("stars").asInt());
            assertEquals(1,guest.ok("GET","places/highlights","",200).get("places").get(0).get("rating").get("reviews").asInt());
            assertEquals(404,other.call("DELETE",url+"/me","").statusCode());
            assertEquals(204,user.call("PUT",url+"/me",input.replace("5","3")).statusCode());
            assertEquals(1,user.ok("GET",url,"",200).get("reviews").size());
            assertTrue(guest.ok("GET",url,"",200).get("rating").isNull());
            assertEquals(409,admin.call("PATCH",action,approve).statusCode());
            assertEquals(204,admin.call("PATCH",action,"{\"status\":\"HIDDEN\",\"revision\":3}").statusCode());
            assertEquals("HIDDEN",user.ok("GET",url,"",200).get("reviews").get(0).get("status").asString());
            assertEquals(204,user.call("DELETE",url+"/me","").statusCode());
            assertEquals(0,user.ok("GET",url,"",200).get("reviews").size());
        }finally{
            db.sql("DELETE FROM app_account WHERE email IN (?,?,?)").params(user.email,admin.email,other.email).update();
        }
    }

    @Test void accessStatsAndPrices() throws Exception {
        var user=new TestSession(port);
        var admin=new TestSession(port);
        var idle=new TestSession(port);
        try {
            user.signup();admin.signup();
            db.sql("UPDATE app_account SET role='ADMIN' WHERE email=?").param(admin.email).update();
            admin.login(); user.login();
            idle.ok("POST","auth/login",user.credentials,200);
            var uid=user.ok("GET","auth/me","",200).get("id").asLong();
            var aid=admin.ok("GET","auth/me","",200).get("id").asLong();
            String lock="{\"locked\":true}";
            for(String path:new String[]{"admin/customers","admin/overview"})
                assertEquals(403,user.call("GET",path,"").statusCode());
            assertEquals(403,user.call("PUT","admin/tickets","{}").statusCode());
            assertEquals(403,user.call("PATCH","admin/customers/"+uid,lock).statusCode());
            assertEquals(409,admin.call("PATCH","admin/customers/"+aid,lock).statusCode());
            var base=admin.ok("GET","admin/overview","",200);
            assertEquals(204,admin.call("PATCH","admin/customers/"+uid,lock).statusCode());
            assertEquals(401,user.call("GET","trips","").statusCode());
            assertEquals(403,user.call("POST","auth/login",user.credentials).statusCode());
            assertEquals(1,admin.ok("GET","admin/customers?locked=true&q="+user.email,"",200).size());
            assertEquals(base,admin.ok("GET","admin/overview","",200));
            assertEquals(204,admin.call("PATCH","admin/customers/"+uid,"{\"locked\":false}").statusCode());
            assertEquals(401,idle.call("GET","auth/me","").statusCode());
            user.login();
            var places=admin.ok("GET","places/highlights","",200).get("places");
            String geo=places.get(0).get("id").asString();
            var directory=admin.ok("GET","destinations","",200);
            assertFalse(directory.isEmpty());
            for(var dest:directory) assertEquals("Hà Nội",dest.get("city").asString());
            assertTrue(admin.ok("GET","destinations?city=Danang","",200).isEmpty());
            for(var area:admin.ok("GET","admin/areas","",200))assertEquals("Hà Nội",area.get("city").asString());
            for(var report:admin.ok("GET","admin/crowd","",200))
                assertEquals("Hà Nội",db.sql("SELECT city FROM area WHERE id=?").param(report.get("areaId").asLong()).query(String.class).single());
            long outside=db.sql("SELECT id FROM destination WHERE name='Bãi biển Mỹ Khê'").query(Long.class).single();
            assertEquals(404,admin.call("PATCH","admin/destinations/"+outside+"/status","{\"open\":false}").statusCode());
            var body="""
                    {"geoapifyPlaceId":"%s","fareCode":"STANDARD","ticketLabel":"Test",
                    "priceType":"FIXED","amount":12345,"sourceUrl":"https://example.org",
                    "checkedAt":"2025-01-01","unit":"PERSON"}
                    """.formatted(geo);
            assertEquals(400,admin.call("PUT","admin/tickets",body.replace("12345","-5")).statusCode());
            var write=CompletableFuture.supplyAsync(()->{
                try { return admin.call("PUT","admin/tickets",body).statusCode(); }
                catch(Exception e){throw new RuntimeException(e);}
            });
            admin.ok("PUT","admin/tickets",body.replace("STANDARD","CHILD"),200);
            assertEquals(200,write.get());
            assertEquals(409,admin.call("PUT","admin/tickets",body).statusCode());
            var publicPlace=user.ok("GET","places/highlights","",200).get("places").get(0);
            assertEquals(12345,publicPlace.get("price").get("amount").asInt());
            assertEquals(1,publicPlace.get("otherPrices").size());
            var detail=user.ok("GET","places/tickets?id="+geo,"",200);
            assertEquals(publicPlace.get("price"),detail.get("price"));
            var previous=detail.get("price").toString();
            var edit=body.replace("12345","23456").replace("{","{\"expected\":"+previous+",");
            admin.ok("PUT","admin/tickets",edit,200);
            assertEquals(23456,user.ok("GET","places/tickets?id="+geo,"",200).get("price").get("amount").asInt());
            var reloaded=new TicketCatalog(json,new ClassPathResource("place-enrichment.json"),dir.resolve("prices.json").toString());
            assertEquals(23456L,reloaded.find(geo).amount());
            assertEquals(1,reloaded.alternatives(geo).size());
            long id=db.sql("SELECT id FROM destination WHERE geoapify_id=?").param(geo).query(Long.class).single();
            for(int i=1;i<=2;i++) {
                var trip=user.ok("POST","trips","{\"name\":\"Test\",\"days\":2,\"budget\":50000}",201);
                for(int day=1;day<=i;day++)
                    user.ok("POST","trips/"+trip.get("id").asString()+"/days/"+day+"/activities","{\"destinationId\":"+id+"}",200);
            }
            var stats=admin.ok("GET","admin/overview","",200);
            assertEquals(base.get("trips").asInt()+2,stats.get("trips").asInt());
            assertEquals(2,stats.get("popular").get(0).get("trips").asInt());
        } finally {
            db.sql("DELETE FROM trip WHERE owner_id IN (SELECT id FROM app_account WHERE email=?)").param(user.email).update();
            db.sql("DELETE FROM app_account WHERE email IN (?,?)").params(user.email,admin.email).update();
        }
    }
}
