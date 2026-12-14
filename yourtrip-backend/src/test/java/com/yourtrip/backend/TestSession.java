package com.yourtrip.backend;

import java.net.*;
import java.net.http.*;
import java.util.UUID;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.JsonNode;
import static org.junit.jupiter.api.Assertions.*;

class TestSession {
    final String email=UUID.randomUUID()+"@example.test";
    final String credentials="{\"email\":\""+email+"\",\"password\":\"test-password\"}";
    final HttpClient client=HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL)).build();
    final int port;
    TestSession(int port){this.port=port;}

    HttpResponse<String> call(String method,String path,String body) throws Exception {
        var req=HttpRequest.newBuilder(URI.create("http://localhost:"+port+"/api/"+path))
                .header("Content-Type","application/json")
                .method(method,HttpRequest.BodyPublishers.ofString(body)).build();
        return client.send(req,HttpResponse.BodyHandlers.ofString());
    }

    void signup() throws Exception { assertEquals(201,call("POST","auth/register",credentials).statusCode()); }
    void login() throws Exception { assertEquals(200,call("POST","auth/login",credentials).statusCode()); }
    JsonNode ok(String method,String path,String body,int status) throws Exception {
        var response=call(method,path,body);
        assertEquals(status,response.statusCode(),response.body());
        return new ObjectMapper().readTree(response.body());
    }
}
