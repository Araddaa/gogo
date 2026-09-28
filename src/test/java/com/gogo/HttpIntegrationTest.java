package com.gogo;

import com.gogo.config.*;
import com.google.gson.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import java.net.*;
import java.net.http.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named="gogo.integration",matches="true")
class HttpIntegrationTest {
    private static class Client {
        final HttpClient client=HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL)).build();
        String csrf;
        HttpResponse<String> request(String path,Object body)throws Exception{
            var builder=HttpRequest.newBuilder(URI.create("http://localhost:8080/gogo/api"+path)).timeout(java.time.Duration.ofSeconds(25));
            if(body!=null)builder.header("Content-Type","application/json").header("X-CSRF-Token",csrf==null?"":csrf).POST(HttpRequest.BodyPublishers.ofString(Json.GSON.toJson(body)));
            return client.send(builder.build(),HttpResponse.BodyHandlers.ofString());
        }
        JsonObject session()throws Exception{var r=request("/session",null);assertEquals(200,r.statusCode());var value=JsonParser.parseString(r.body()).getAsJsonObject();csrf=value.get("csrfToken").getAsString();return value;}
        JsonObject post(String path,Object body,int status)throws Exception{var r=request(path,body);assertEquals(status,r.statusCode(),r.body());return JsonParser.parseString(r.body()).getAsJsonObject();}
    }
    @Test void realDatabaseAuthenticationFourGamesAndOwnerScopedArchive()throws Exception{
        var identities=new LinkedHashMap<Long,String>();
        var guest=new Client();var outsider=new Client();
        String login="gogo_test_"+UUID.randomUUID().toString().replace("-","").substring(0,12);
        String password=UUID.randomUUID()+"Aa7!";
        try{
            guest.session();assertEquals(401,guest.request("/saved-recommendations",null).statusCode());
            String token=guest.csrf;guest.csrf="forged";guest.post("/preferences",Map.of("preferences",Map.of()),403);guest.csrf=token;
            var conditions=Map.of("periodCode","DAY_TRIP","theme","SEA","excludedRegionIds",List.of());
            guest.post("/preferences",Map.of("preferences",Map.of(),"tripCondition",conditions),200);
            assertEquals("DAY_TRIP",guest.session().getAsJsonObject("tripCondition").get("periodCode").getAsString());
            guest.post("/preferences",Map.of("preferences",Map.of(),"tripCondition",Map.of("transportCode","forged")),400);
            var catalog=JsonParser.parseString(guest.request("/catalog",null).body()).getAsJsonObject();assertTrue(catalog.get("placeCount").getAsInt()>0);
            long region=catalog.getAsJsonArray("regions").get(0).getAsJsonObject().get("regionId").getAsLong();
            var request=new LinkedHashMap<String,Object>();request.put("gameType","DART");request.put("gamePayload",Map.of("mode","DISTRICT","regionId",region));request.put("sessionPreference",Map.of("SEA",2,"RELAX",2,"NATURE",2));request.put("tripCondition",Map.of());
            var initial=guest.post("/recommendations",request,200);assertFalse(initial.getAsJsonArray("candidates").isEmpty());
            var registered=guest.post("/auth/register",Map.of("loginId",login,"password",password,"nickname","통합 검증"),201);
            long id=registered.getAsJsonObject("user").get("userId").getAsLong();identities.put(id,login);
            var save=Map.of("resultToken",initial.get("resultToken").getAsString(),"saveKey",initial.get("resultToken").getAsString());
            var saved=guest.post("/saved-recommendations",save,200);long savedId=saved.get("savedId").getAsLong();assertEquals(savedId,guest.post("/saved-recommendations",save,200).get("savedId").getAsLong());
            guest.post("/saved-recommendations",Map.of("savedId",savedId,"action","VISITED"),200);
            var rows=JsonParser.parseString(guest.request("/saved-recommendations",null).body()).getAsJsonArray();assertEquals(1,rows.size());assertEquals("VISITED",rows.get(0).getAsJsonObject().get("visitStatus").getAsString());
            guest.post("/preferences",Map.of("preferences",Map.of("SEA",2,"FOOD",1,"RELAX",2)),200);
            request.put("gameType","TAROT");request.put("gamePayload",Map.of("cardId","BLUE_REST"));
            var tarot=guest.post("/recommendations",request,200);assertFalse(tarot.getAsJsonArray("candidates").isEmpty());
            for(var e:tarot.getAsJsonArray("candidates")){String tags=e.getAsJsonObject().getAsJsonArray("themes").toString();assertTrue(tags.contains("SEA")||tags.contains("RELAX"));}
            request.put("tripCondition",Map.of("excludedProvinceCodes",com.gogo.service.NationalAreas.ALL.stream().map(com.gogo.service.NationalAreas.Area::code).toList()));assertTrue(guest.post("/recommendations",request,200).getAsJsonArray("candidates").isEmpty());request.put("tripCondition",Map.of());
            request.put("gamePayload",Map.of("cardId","forged"));guest.post("/recommendations",request,400);
            request.put("gameType","MBTI");request.put("gamePayload",Map.of("answers",Collections.nCopies(12,"A")));
            var mbti=guest.post("/recommendations",request,200);assertEquals("ESTJ",mbti.getAsJsonObject("gameSummary").get("mbtiType").getAsString());
            var spin=guest.post("/roulette",Map.of("tripCondition",Map.of()),200);request.put("gameType","ROULETTE");request.put("gamePayload",Map.of("rouletteToken","forged"));guest.post("/recommendations",request,409);
            request.put("gamePayload",Map.of("rouletteToken",spin.get("rouletteToken").getAsString()));var roulette=guest.post("/recommendations",request,200);
            for(var e:roulette.getAsJsonArray("candidates"))assertEquals(spin.get("regionId").getAsLong(),e.getAsJsonObject().get("regionId").getAsLong());
            request.put("gameType","DART");request.put("gamePayload",Map.of("mode","DISTRICT","regionId",9999999));guest.post("/recommendations",request,400);
            outsider.session();String otherLogin=login+"_b";var other=outsider.post("/auth/register",Map.of("loginId",otherLogin,"password",password,"nickname","권한 검증"),201);identities.put(other.getAsJsonObject("user").get("userId").getAsLong(),otherLogin);
            assertEquals(0,JsonParser.parseString(outsider.request("/saved-recommendations?savedId="+savedId,null).body()).getAsJsonArray().size());outsider.post("/saved-recommendations",Map.of("savedId",savedId,"action","REMOVE"),404);
            guest.post("/auth/logout",Map.of(),200);guest.session();guest.post("/auth/login",Map.of("loginId",login,"password","wrong-password"),401);guest.post("/auth/login",Map.of("loginId",login,"password",password),200);
            assertEquals(1,JsonParser.parseString(guest.request("/saved-recommendations",null).body()).getAsJsonArray().size());
            try(var c=Database.open();var s=c.prepareStatement("SELECT p.MBTI_TYPE_CODE,u.PASSWORD_HASH FROM APP_USER u JOIN USER_PREFERENCE p ON p.USER_ID=u.USER_ID WHERE u.USER_ID=?")){s.setLong(1,id);try(var r=s.executeQuery()){assertTrue(r.next());assertEquals("ESTJ",r.getString(1));assertNotEquals(password,r.getString(2));assertTrue(r.getString(2).startsWith("pbkdf2-sha256$"));}}
            guest.post("/saved-recommendations",Map.of("savedId",savedId,"action","REMOVE"),200);assertEquals(0,JsonParser.parseString(guest.request("/saved-recommendations",null).body()).getAsJsonArray().size());
        }finally{
            // Remove only accounts created in this test, checking both their generated ID and login.
            try(var c=Database.open()) {c.setAutoCommit(false);try{
                for(var identity:identities.entrySet()){
                    try(var verify=c.prepareStatement("SELECT USER_ID FROM APP_USER WHERE USER_ID=? AND LOGIN_ID=?")){verify.setLong(1,identity.getKey());verify.setString(2,identity.getValue());try(var r=verify.executeQuery()){if(!r.next())continue;}}
                    for(String table:List.of("SAVED_RECOMMENDATION","USER_PREFERENCE","APP_USER"))try(var s=c.prepareStatement("DELETE FROM "+table+" WHERE USER_ID=?")){s.setLong(1,identity.getKey());s.executeUpdate();}
                }c.commit();
            }catch(Exception e){c.rollback();throw e;}}
        }
    }
}
