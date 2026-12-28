package com.yourtrip.backend;

import com.sun.net.httpserver.HttpServer;
import com.yourtrip.backend.destination.pricing.TicketCatalog;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.core.io.ByteArrayResource;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.ObjectMapper;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT)
class WeekFourTests {
    static HttpServer provider;
    static final AtomicReference<String> reply=new AtomicReference<>(), prompt=new AtomicReference<>();
    static final ObjectMapper json=new ObjectMapper();
    @LocalServerPort int port;
    @Autowired JdbcClient db;

    @DynamicPropertySource static void model(DynamicPropertyRegistry properties) throws Exception {
        provider=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        provider.createContext("/chat",ex->{
            prompt.set(new String(ex.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));
            var body=json.createObjectNode();
            body.putArray("choices").addObject().putObject("message").put("content",reply.get());
            var bytes=json.writeValueAsBytes(body);
            ex.sendResponseHeaders(200,bytes.length);
            try(var out=ex.getResponseBody()){out.write(bytes);}
        });
        provider.start();
        properties.add("YOURTRIP_LLM_URL",()->"http://127.0.0.1:"+provider.getAddress().getPort()+"/chat");
        properties.add("YOURTRIP_LLM_MODEL",()->"fixture");
    }
    @AfterAll static void stop(){if(provider!=null) provider.stop(0);}

    @TestConfiguration
    static class TestPrices {
        @Bean @Primary TicketCatalog fixturePrices() throws Exception {
            var rows=json.createArrayNode();
            for(String type:new String[]{"FIXED","FROM","FREE","VARIABLE"}) {
                var row=rows.addObject().put("geoapifyPlaceId","test-"+type).put("priceType",type)
                        .put("perPerson",true).put("currency","VND").put("ticketLabel","Adult")
                        .put("sourceUrl","https://example.org").put("checkedAt","2026-01-01");
                if (!type.equals("VARIABLE")) row.put("amount",switch(type) {
                    case "FREE" -> 0; case "FROM" -> 150000; default -> 40000;
                });
            }
            return new TicketCatalog(json,new ByteArrayResource(json.writeValueAsBytes(rows)));
        }
    }

    private void ensureHanoi() {
        db.sql("INSERT IGNORE INTO area(city,name) VALUES('Hà Nội','Khu vực Geoapify')").update();
    }

    @Test void approvedReviewsAndSavedTripsOrderCandidates() throws Exception {
        var user=new TestSession(port);
        String prefix="selection-"+java.util.UUID.randomUUID();
        try{
            user.signup(); user.login(); ensureHanoi();
            var ids=new java.util.ArrayList<Long>();
            for(String suffix:new String[]{"Unknown","Popular","Rated"}){
                db.sql("""
                  INSERT INTO destination(area_id,name,category,interest,estimated_vnd,cost_confirmed)
                  SELECT MIN(id),?,'Tour',?,0,false FROM area WHERE city='Hà Nội'
                  """).params(prefix+suffix,prefix).update();
                ids.add(db.sql("SELECT id FROM destination WHERE name=?").param(prefix+suffix).query(Long.class).single());
            }
            db.sql("""
                INSERT INTO destination_review(destination_id,account_id,stars,comment_text,status)
                SELECT ?,id,5,'private review text',? FROM app_account WHERE email=?
                """).params(ids.get(2),"APPROVED",user.email).update();
            String input="""
                {"days":1,"budget":1000,"name":"Example","preferences":"%s"}
                """.formatted(prefix);
            reply.set("""
                {"days":[{"day":1,"activities":[%d]}]}
                """.formatted(ids.get(1)));
            var preview=user.ok("POST","plans/preview",input,200);
            assertFalse(prompt.get().contains("private review text"));
            user.ok("POST","plans/"+preview.path("id").asString()+"/save","{}",200);
            var again=user.ok("POST","plans/preview",input,200);
            assertEquals(1,again.path("days").get(0).path("activities").get(0).path("trips").asInt());
            String sent=prompt.get();
            assertTrue(sent.indexOf(prefix+"Rated")>=0 && sent.indexOf(prefix+"Rated")<sent.indexOf(prefix+"Popular"));
            assertTrue(sent.indexOf(prefix+"Popular")<sent.indexOf(prefix+"Unknown"));
        } finally {
            db.sql("DELETE FROM plan_preview WHERE owner_id IN (SELECT id FROM app_account WHERE email=?)").param(user.email).update();
            db.sql("DELETE FROM trip WHERE owner_id IN (SELECT id FROM app_account WHERE email=?)").param(user.email).update();
            db.sql("DELETE FROM destination WHERE name LIKE ?").param(prefix+"%").update();
            db.sql("DELETE FROM app_account WHERE email=?").param(user.email).update();
        }
    }

    @Test void incompletePreviewSurvivesSaveAndManualExpenses() throws Exception {
        var user=new TestSession(port);
        var title="estimate-"+java.util.UUID.randomUUID();
        try {
            user.signup(); user.login();
            ensureHanoi();
            var ids=new java.util.ArrayList<Long>();
            for(String type:new String[]{"FIXED","FROM","FREE","VARIABLE","UNKNOWN"}) {
                db.sql("""
                    INSERT INTO destination(area_id,name,category,interest,estimated_vnd,cost_confirmed,geoapify_id)
                    SELECT MIN(id),?,'Tour','test',0,false,? FROM area WHERE city='Hà Nội'
                    """).params(title+type,"test-"+type).update();
                ids.add(db.sql("SELECT id FROM destination WHERE name=?").param(title+type).query(Long.class).single());
            }
            reply.set("""
                {"days":[{"day":1,"activities":[{"id":%d,"cost":999999},%d,%d,%d,%d],"total":0}],"total":0}
                """.formatted(ids.toArray()));
            String input="""
                {"name":"Test","days":1,"preferences":"test","budget":390000,"guests":2}
                """;
            var preview=user.ok("POST","plans/preview",input,200);
            assertTrue(prompt.get().contains("Hà Nội"));
            assertFalse(prompt.get().contains("Mỹ Khê"));
            assertTrue(prompt.get().contains(title+"UNKNOWN"));
            assertTrue(prompt.get().contains("minimumCost"));
            var estimate=preview.get("estimate");
            assertEquals("80000",estimate.path("confirmed").asString());
            assertEquals("380000",estimate.path("minimum").asString());
            assertEquals(3,estimate.path("missing").size());
            assertEquals("INCOMPLETE",estimate.path("status").asString());
            var activities=preview.path("days").get(0).path("activities");
            assertTrue(activities.get(1).get("cost").isNull());
            assertEquals(0,activities.get(2).get("cost").asLong());
            assertEquals("FREE",activities.get(2).path("quote").path("priceType").asString());
            assertTrue(activities.get(4).get("cost").isNull());
            var saved=user.ok("POST","plans/"+preview.get("id").asString()+"/save","{}",200);
            String path="trips/"+saved.get("id").asString();
            var read=user.ok("GET",path,"",200);
            assertEquals(2,read.get("guests").asInt());
            assertEquals(estimate,read.get("estimate"));
            var charged=user.ok("POST",path+"/days/1/expenses","{\"label\":\"Taxi\",\"amount\":20000}",200);
            assertEquals("OVER",charged.path("estimate").path("status").asString());
            assertEquals("100000",charged.path("estimate").path("confirmed").asString());
            assertEquals("400000",charged.path("estimate").path("minimum").asString());
            var noCount=user.ok("POST","plans/preview",input.replace(",\"guests\":2",""),200);
            assertEquals("0",noCount.path("estimate").path("minimum").asString());
            assertEquals("GUESTS",noCount.path("estimate").path("missing").get(0).path("reason").asString());
            assertEquals(charged,user.ok("GET",path,"",200));
            String manual=user.ok("POST","trips",input.replace(",\"preferences\":\"test\"",""),201)
                    .get("id").asString();
            String added="trips/"+manual+"/days/1/activities";
            user.ok("POST",added,"{\"destinationId\":"+ids.get(1)+"}",200);
            user.ok("POST","plans/preview",input,200);
            var manualTrip=user.ok("GET","trips/"+manual,"",200);
            assertEquals("300000",manualTrip.path("estimate").path("minimum").asString());
            assertEquals("INCOMPLETE",manualTrip.path("estimate").path("status").asString());
        } finally {
            db.sql("DELETE FROM plan_preview WHERE owner_id IN (SELECT id FROM app_account WHERE email=?)").param(user.email).update();
            db.sql("DELETE FROM trip WHERE owner_id IN (SELECT id FROM app_account WHERE email=?)").param(user.email).update();
            db.sql("DELETE FROM destination WHERE name LIKE ?").param(title+"%").update();
            db.sql("DELETE FROM app_account WHERE email=?").param(user.email).update();
        }
    }

    @Test void modelPreviewSaveAndCrowdReport() throws Exception {
        var user=new TestSession(port); var admin=new TestSession(port);
        ensureHanoi();
        var area=db.sql("SELECT MIN(id) FROM area WHERE city='Hà Nội'").query(Long.class).single();
        var title="week4-"+java.util.UUID.randomUUID();
        try {
            user.signup();user.login();admin.signup();
            db.sql("UPDATE app_account SET role='ADMIN' WHERE email=?").param(admin.email).update();admin.login();
            String report="""
                    {"areaId":%d,"period":"MONTH","start":"2080-03-01","level":"BUSY","source":"%s"}
                    """.formatted(area,title);
            assertEquals(403,user.call("PUT","admin/crowd",report).statusCode());
            assertEquals(400,admin.call("PUT","admin/crowd",report.replace("03-01","03-02")).statusCode());
            assertEquals(200,admin.call("PUT","admin/crowd",report).statusCode());
            assertEquals("QUIET",admin.ok("PUT","admin/crowd",report.replace("BUSY","QUIET"),200).get("level").asString());
            assertTrue(admin.call("GET","admin/crowd","").body().contains(title));
            db.sql("INSERT INTO destination(area_id,name,category,interest,estimated_vnd) VALUES(?,?,'Tour','art',50)").params(area,title).update();
            long place=db.sql("SELECT id FROM destination WHERE name=?").param(title).query(Long.class).single();
            String input="{\"name\":\"Week four\",\"days\":1,\"budget\":50,\"preferences\":\"art\"}";
            String valid="{\"days\":[{\"day\":1,\"activities\":["+place+"]}]}";
            long outside=db.sql("SELECT id FROM destination WHERE name='Bãi biển Mỹ Khê'").query(Long.class).single();
            for(String invalid:new String[]{valid.replace("["+place+"]","["+outside+"]"),"wrong","{\"days\":[]}",valid.replace("["+place+"]","[999999999]")}) {
                reply.set(invalid);assertEquals(422,user.call("POST","plans/preview",input).statusCode());
            }
            assertEquals(1,user.ok("POST","plans/preview",input.replace("{","{\"demo\":true,"),200).get("days").size());
            reply.set(valid);
            var over=user.ok("POST","plans/preview",input.replace("\"budget\":50","\"budget\":1"),200);
            assertEquals("OVER",over.path("estimate").path("status").asString());
            var preview=user.ok("POST","plans/preview",input,200);
            assertTrue(prompt.get().contains(title));assertEquals(50,preview.get("total").asLong());
            var quietInput=input.replace("{","{\"quiet\":true,\"startDate\":\"2080-03-06\",");
            user.ok("POST","plans/preview",quietInput,200);
            assertTrue(json.readTree(prompt.get()).path("messages").get(1).path("content").asString().contains("QUIET"));
            user.ok("POST","plans/preview",quietInput.replace("2080-03-06","2080-04-06"),200);
            assertFalse(json.readTree(prompt.get()).path("messages").get(1).path("content").asString().contains("QUIET"));
            assertTrue(prompt.get().contains("30000"));
            var path="plans/"+preview.get("id").asString()+"/save";
            assertEquals(404,admin.call("POST",path,"{}").statusCode());
            db.sql("UPDATE destination SET is_open=false WHERE id=?").param(place).update();
            assertEquals(422,user.call("POST","plans/preview",input).statusCode());
            assertFalse(prompt.get().contains(title));
            assertEquals(409,user.call("POST",path,"{}").statusCode());
            assertEquals(0,user.ok("GET","trips","",200).size());
            db.sql("UPDATE destination SET is_open=true WHERE id=?").param(place).update();
            var saved=user.ok("POST",path,"{}",200);
            assertEquals(saved,user.ok("POST",path,"{}",200));
            assertEquals("50",user.ok("GET","trips/"+saved.get("id").asString(),"",200).get("total").asString());
        } finally {
            db.sql("DELETE FROM plan_preview WHERE owner_id IN (SELECT id FROM app_account WHERE email=?)").param(user.email).update();
            db.sql("DELETE FROM trip WHERE owner_id IN (SELECT id FROM app_account WHERE email=?)").param(user.email).update();
            db.sql("DELETE FROM destination WHERE name=?").param(title).update();
            db.sql("DELETE FROM crowd_report WHERE source=?").param(title).update();
            db.sql("DELETE FROM app_account WHERE email IN (?,?)").params(user.email,admin.email).update();
        }
    }
}
