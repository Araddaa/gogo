package com.gogo.ai;

import com.google.gson.*;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TarotSlmClientTest {
    @Test void acceptsLocalJsonCompletionAndSendsNonThinkingInstructions()throws Exception{
        HttpServer server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/v1/chat/completions",exchange->{
            var request=JsonParser.parseString(new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8)).getAsJsonObject();
            assertFalse(request.get("stream").getAsBoolean());assertFalse(request.getAsJsonObject("chat_template_kwargs").get("enable_thinking").getAsBoolean());
            byte[] bytes="{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"{\\\"ok\\\":true}\"}}]}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200,bytes.length);exchange.getResponseBody().write(bytes);exchange.close();
        });server.start();
        try{var gateway=TarotSlmClient.gateway("http://127.0.0.1:"+server.getAddress().getPort()+"/v1/chat/completions","fixture");
            assertTrue(gateway.complete("test",new JsonObject(),System.nanoTime()+TimeUnit.SECONDS.toNanos(3)).get("ok").getAsBoolean());
        }finally{server.stop(0);}
    }
    @Test void rejectsRemoteEndpointsAndExpiredDeadline(){
        for(String endpoint:new String[]{"https://127.0.0.1/v1/chat/completions","http://example.com/v1/chat/completions","http://user:pass@localhost/v1/chat/completions"})
            assertThrows(IllegalArgumentException.class,()->TarotSlmClient.gateway(endpoint,"fixture"));
        assertThrows(TimeoutException.class,()->TarotSlmClient.gateway("http://127.0.0.1:1/v1/chat/completions","fixture").complete("test",new JsonObject(),System.nanoTime()-1));
    }
    @Test void oversizedBodiesAndHttpFailuresAreRejected()throws Exception{
        HttpServer server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/large",exchange->{byte[] bytes=new byte[70000];exchange.sendResponseHeaders(200,bytes.length);try{exchange.getResponseBody().write(bytes);}finally{exchange.close();}});
        server.createContext("/error",exchange->{exchange.sendResponseHeaders(503,-1);exchange.close();});server.start();
        try{for(String path:new String[]{"/large","/error"})assertThrows(Exception.class,()->TarotSlmClient.gateway("http://127.0.0.1:"+server.getAddress().getPort()+path,"fixture").complete("test",new JsonObject(),System.nanoTime()+TimeUnit.SECONDS.toNanos(3)));}
        finally{server.stop(0);}
    }
    @Test void deadlineCoversAStalledResponseBody()throws Exception{
        HttpServer server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/stall",exchange->{exchange.sendResponseHeaders(200,100);exchange.getResponseBody().write(' ');exchange.getResponseBody().flush();
            try{Thread.sleep(1200);}catch(InterruptedException e){Thread.currentThread().interrupt();}finally{exchange.close();}});server.start();
        try{long started=System.nanoTime();assertThrows(Exception.class,()->TarotSlmClient.gateway("http://127.0.0.1:"+server.getAddress().getPort()+"/stall","fixture").complete("test",new JsonObject(),System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(200)));
            assertTrue(System.nanoTime()-started<TimeUnit.SECONDS.toNanos(1));
        }finally{server.stop(0);}
    }
}
