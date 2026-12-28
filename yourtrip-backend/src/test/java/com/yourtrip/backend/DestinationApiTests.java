package com.yourtrip.backend;

import java.net.URI;
import java.net.http.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class DestinationApiTests {
    @LocalServerPort int port;
    @Autowired JdbcClient jdbc;
    TestSession adminSession;
    TestSession guest;

    HttpResponse<String> call(String method, String path, String body, boolean admin) throws Exception {
        return (admin ? adminSession : guest).call(method,path,body);
    }

    @Test
    void adminChangesPersistAndGuestsCanFilter() throws Exception {
        String marker = java.util.UUID.randomUUID().toString();
        long area = jdbc.sql("SELECT MIN(id) FROM area WHERE city='Hà Nội'").query(Long.class).single();
        String details = """
                {"name":"Demo","category":"Tour","interest":"%s","estimatedVnd":5000,"areaId":%d}
                """.formatted(marker, area);
        String base = "admin/destinations";
        adminSession=new TestSession(port);
        guest=new TestSession(port);
        try {
            adminSession.signup();
            jdbc.sql("UPDATE app_account SET role='ADMIN' WHERE email=?").param(adminSession.email).update();
            adminSession.login();
            assertEquals(401, call("POST",base,details,false).statusCode());
            assertEquals(200, call("GET","admin/areas","",true).statusCode());
            assertEquals(400, call("POST",base,details.replace("5000","-1"),true).statusCode());
            assertEquals(201, call("POST",base,details,true).statusCode());
            long id = jdbc.sql("SELECT id FROM destination WHERE interest=?").param(marker).query(Long.class).single();
            String item = base + "/" + id;
            assertEquals(401, call("PUT",item,details,false).statusCode());
            assertEquals(401, call("PATCH",item+"/status","{\"open\":false}",false).statusCode());
            assertEquals(204, call("PUT",item,details.replace("Demo","Edited"),true).statusCode());
            for (boolean open : new boolean[]{false,true}) {
                assertEquals(204, call("PATCH",item+"/status","{\"open\":"+open+"}",true).statusCode());
                var result = call("GET","destinations?interest="+marker+"&category=Tour","",false);
                assertEquals(200,result.statusCode());
                assertTrue(result.body().contains("Edited"));
                assertTrue(result.body().contains("\"open\":"+open));
            }
            assertEquals("[]",call("GET","destinations?interest="+marker+"&city=absent","",false).body());
        } finally {
            jdbc.sql("DELETE FROM app_account WHERE email=?").param(adminSession.email).update();
            jdbc.sql("DELETE FROM destination WHERE interest=?").param(marker).update();
        }
    }
}
