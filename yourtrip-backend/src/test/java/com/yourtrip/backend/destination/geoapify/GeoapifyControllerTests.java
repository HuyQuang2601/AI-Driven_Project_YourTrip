package com.yourtrip.backend.destination.geoapify;

import com.yourtrip.backend.destination.DefaultRegion;
import com.yourtrip.backend.destination.community.PlaceRatings;
import com.yourtrip.backend.destination.pricing.TicketCatalog;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import static org.junit.jupiter.api.Assertions.*;

class GeoapifyControllerTests {
    @Test void distanceGroupsAndRatings() {
        var region=DefaultRegion.REGION;
        assertEquals(0,region.meters(region.lon(),region.lat()));
        assertTrue(region.meters(region.lon(),region.lat()+0.269)<region.radius());
        assertTrue(region.meters(region.lon(),region.lat()+0.271)>region.radius());
        assertEquals(2,region.matching(java.util.List.of("entertainment.cinema","tourism.attraction")).size());
        assertTrue(new PlaceRatings.Rating(4.7,3000).score()>
                new PlaceRatings.Rating(5,1).score());
    }

    @Test void translatesAndPaginatesGeoJson() throws Exception {
        var json=new ObjectMapper();
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        var observedKey=new AtomicReference<String>();
        server.createContext("/",exchange->{
            observedKey.set(exchange.getRequestHeaders().getFirst("x-api-key"));
            var query=json.readTree(exchange.getRequestBody().readAllBytes());
            assertEquals(105.8525357,query.path("filter").path("lon").asDouble());
            assertEquals(21.0288313,query.path("filter").path("lat").asDouble());
            assertEquals(30000,query.path("filter").path("radius").asInt());
            var body=json.createObjectNode();
            var features=body.putArray("features");
            int count=query.get("offset").asInt()==0?40:1;
            for(int i=0;i<count;i++) {
                var props=features.addObject().putObject("properties");
                props.put("place_id","place-"+(i+query.get("offset").asInt())).put("name","Museum").put("city","Hà Nội");
                props.put("lon",105.8525357).put("lat",21.0288313);
                if(i==3)props.put("lat",21.30);
                if(i==7)props.put("place_id","place-0");
                if(i==8)props.remove("lat");
                if(i==4)props.put("state","Tỉnh Hưng Yên").put("lat",21.29);
                if(i==5)props.remove("city");
                if(i==6)props.put("city","Hanoi");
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
            assertEquals(37,first.places().size());
            assertEquals("place-4",first.places().get(first.places().size()-1).id());
            assertTrue(first.places().get(first.places().size()-1).distanceMeters()>28000);
            assertEquals(1,first.places().stream().filter(p->"place-0".equals(p.id())).count());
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

    @Test void isolatesDetailsFromListAndValidatesMedia() throws Exception {
        var json = new ObjectMapper();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        var image = new AtomicReference<>("https://example.org/photo.jpg");
        var placeId = new AtomicReference<>("a&b");
        var observed = new AtomicReference<String>();
        server.createContext("/v2/place-details",exchange -> {
            observed.set(exchange.getRequestMethod()+" "+exchange.getRequestURI()+" "+exchange.getRequestHeaders().getFirst("x-api-key"));
            String body = """
                {"features":[{"properties":{"feature_type":"nearby","wiki_and_media":{"image":"https://wrong.org"}}},
                  {"properties":{"feature_type":"details","place_id":"%s","wiki_and_media":{
                  "image":"%s","wikimedia_commons":"%s","image_author":"Author"}}}]}
                """.formatted(placeId.get(),image.get(),image.get().endsWith("photo.jpg")?"File:A B.jpg":"");
            var bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(image.get().equals("error") ? 503 : 200,bytes.length);
            try (var out=exchange.getResponseBody()) { out.write(bytes); }
        });
        server.start();
        try {
            var endpoint = URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/v2/places");
            var controller = new GeoapifyController(json,"test-key",endpoint);
            var result = controller.details("a&b");
            assertEquals("GET /v2/place-details?id=a%26b test-key",observed.get());
            assertEquals(image.get(),result.image());
            assertEquals(image.get(),json.valueToTree(result).path("imageUrl").asString());
            placeId.set("different-place");
            assertNull(controller.details("a&b").imageUrl());
            placeId.set("a&b");
            assertEquals("Author",result.credit());
            assertEquals("https://commons.wikimedia.org/wiki/File:A_B.jpg",result.sourceUrl());
            for (String invalid : new String[]{"","javascript:bad","https://","error","https://example.org/photo.jpg?apiKey=secret",
                    "https://example.org/test-key.png","https://example.org/%74est-key.png"}) {
                image.set(invalid);
                assertNull(controller.details("a&b").image());
            }
        } finally { server.stop(0); }
    }
}
