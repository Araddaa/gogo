package com.gogo.realtime;
import jakarta.websocket.*;
import jakarta.websocket.server.*;
import java.lang.reflect.Proxy;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class SharedTripEndpointTest {
    @Test void validatesLivePanelPreviewWithoutSaving(){
        var message=com.google.gson.JsonParser.parseString("{\"panel\":\"SEARCH\",\"revision\":3,\"layout\":{\"x\":0.5,\"y\":0.6,\"width\":400,\"height\":350,\"open\":true,\"topAnchored\":true,\"gripAnchored\":true}}").getAsJsonObject();
        var result=SharedTripEndpoint.panelPreview(message,"EDITOR",3);assertEquals(.5,result.get("x").getAsDouble());assertEquals(400,result.get("width").getAsInt());assertFalse(result.has("action"));assertFalse(message.getAsJsonObject("layout").has("action"));
        assertThrows(com.gogo.config.ApiException.class,()->SharedTripEndpoint.panelPreview(message,"VIEWER",3));assertThrows(com.gogo.config.ApiException.class,()->SharedTripEndpoint.panelPreview(message,"OWNER",4));
        message.getAsJsonObject("layout").addProperty("width",900);assertThrows(com.gogo.config.ApiException.class,()->SharedTripEndpoint.panelPreview(message,"OWNER",3));message.getAsJsonObject("layout").addProperty("width",400);message.addProperty("panel","UNKNOWN");assertThrows(com.gogo.config.ApiException.class,()->SharedTripEndpoint.panelPreview(message,"OWNER",3));
    }
    @Test void checksBrowserOriginAtHandshake(){
        for(String origin:List.of("http://localhost:8080","https://evil.example")){
            var config=ServerEndpointConfig.Builder.create(SharedTripEndpoint.class,"/ws/shared-trip/{room}").configurator(new SharedTripEndpoint.Guard()).build();
            var request=(HandshakeRequest)Proxy.newProxyInstance(getClass().getClassLoader(),new Class[]{HandshakeRequest.class},(p,m,a)->m.getName().equals("getHeaders")?Map.of("Origin",List.of(origin),"Host",List.of("localhost:8080")):null);
            new SharedTripEndpoint.Guard().modifyHandshake(config,request,null);assertEquals(origin.equals("http://localhost:8080"),config.getUserProperties().get("allowed"));
        }
    }
    @Test void unauthenticatedSocketIsClosedBeforeDatabaseAccess(){
        var properties=new HashMap<String,Object>();boolean[] closed={false};var socket=(Session)Proxy.newProxyInstance(getClass().getClassLoader(),new Class[]{Session.class},(p,m,a)->switch(m.getName()){case "getUserProperties"->properties;case "close"->{closed[0]=true;yield null;}default->null;});
        var config=ServerEndpointConfig.Builder.create(SharedTripEndpoint.class,"/ws/shared-trip/{room}").configurator(new SharedTripEndpoint.Guard()).build();config.getUserProperties().put("allowed",true);new SharedTripEndpoint().open(socket,config,UUID.randomUUID().toString());assertTrue(closed[0]);
    }
}
