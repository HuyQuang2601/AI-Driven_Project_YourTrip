package com.yourtrip.backend.destination;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import static org.junit.jupiter.api.Assertions.*;

class GeoapifyControllerTests {
    @Test void translatesAndPaginatesGeoJson() throws Exception {
        var json=new ObjectMapper();
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        var observedKey=new AtomicReference<String>();
        server.createContext("/",exchange->{
            observedKey.set(exchange.getRequestHeaders().getFirst("x-api-key"));
            var query=json.readTree(exchange.getRequestBody().readAllBytes());
            assertEquals(105.852,query.path("filter").path("lon").asDouble());
            assertEquals(21.0287,query.path("filter").path("lat").asDouble());
            assertEquals(15000,query.path("filter").path("radius").asInt());
            var body=json.createObjectNode();
            var features=body.putArray("features");
            int count=query.get("offset").asInt()==0?40:1;
            for(int i=0;i<count;i++) {
                var props=features.addObject().putObject("properties");
                props.put("place_id","place-"+(i+query.get("offset").asInt())).put("name","Museum").put("formatted","Da Nang");
                if (i==2) props.remove("place_id");
                props.putArray("categories").add("tourism");
            }
            var bytes=json.writeValueAsString(body).getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200,bytes.length);
            try(var out=exchange.getResponseBody()){out.write(bytes);}
        });
        server.start();
        try{
            var endpoint=URI.create("http://127.0.0.1:"+server.getAddress().getPort());
            var fixture = """
                    [{"geoapifyPlaceId":"place-0","priceType":"FIXED","amount":50000,"currency":"VND",
                      "ticketLabel":"Entry","sourceUrl":"https://example.org","checkedAt":"2026-01-01"}]
                    """;
            var tickets = new TicketCatalog(json,new org.springframework.core.io.ByteArrayResource(fixture.getBytes(StandardCharsets.UTF_8)));
            var controller=new GeoapifyController(json,"demo-key",endpoint,tickets);
            var first=(GeoapifyController.Page)controller.list(0,"all").getBody();
            assertEquals("demo-key",observedKey.get());
            assertEquals(40,first.places().size());
            assertEquals(40,first.nextOffset());
            assertEquals(50000L,first.places().get(0).price().amount());
            assertNull(first.places().get(1).price());
            assertNull(first.places().get(2).id());
            assertNull(first.places().get(2).price());
            assertEquals("Museum",first.places().get(2).name());
            var last=(GeoapifyController.Page)controller.list(first.nextOffset(),"tourism").getBody();
            assertEquals("place-40",last.places().get(0).id());
            assertNull(last.nextOffset());
            assertEquals(400,controller.list(-1,"all").getStatusCode().value());
            assertEquals(503,new GeoapifyController(json,"",endpoint).list(0,"all").getStatusCode().value());
        }finally{server.stop(0);}
    }
}
