package com.gogo;

import com.gogo.config.Database;
import com.gogo.config.Json;
import com.google.gson.JsonObject;
import java.net.*;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import static org.junit.jupiter.api.Assertions.*;

/** Opt-in real HTTP + MySQL test; deletes only its uniquely named disposable account. */
@EnabledIfSystemProperty(named="gogo.auth.integration",matches="true")
class RememberMeIntegrationTest {
    private static final String BASE=System.getProperty("gogo.auth.base","http://127.0.0.1:9088/gogo");
    private static final String COOKIE="gogo_remember";
    private static final HttpClient HTTP=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    static final class Browser {
        final Map<String,String> cookies=new LinkedHashMap<>();String csrf;
        HttpResponse<String> send(String path,JsonObject body)throws Exception {
            var request=HttpRequest.newBuilder(URI.create(BASE+path)).timeout(Duration.ofSeconds(30));
            if(!cookies.isEmpty())request.header("Cookie",String.join("; ",cookies.entrySet().stream().map(e->e.getKey()+"="+e.getValue()).toList()));
            if(body==null)request.GET();
            else {
                request.header("Content-Type","application/json");
                if(csrf!=null)request.header("X-CSRF-Token",csrf);
                request.POST(HttpRequest.BodyPublishers.ofString(body.toString()));
            }
            var response=HTTP.send(request.build(),HttpResponse.BodyHandlers.ofString());
            for(String header:response.headers().allValues("Set-Cookie"))for(HttpCookie cookie:HttpCookie.parse(header)){
                if(cookie.getMaxAge()==0)cookies.remove(cookie.getName());else cookies.put(cookie.getName(),cookie.getValue());
            }
            return response;
        }
        JsonObject session()throws Exception{
            var response=send("/api/session",null);assertEquals(200,response.statusCode());
            var out=Json.GSON.fromJson(response.body(),JsonObject.class);csrf=out.get("csrfToken").getAsString();return out;
        }
        static Browser withToken(String token){var browser=new Browser();browser.cookies.put(COOKIE,token);return browser;}
    }
    private static JsonObject data(String login,String password,boolean remember){
        var body=new JsonObject();body.addProperty("loginId",login);body.addProperty("password",password);body.addProperty("rememberMe",remember);return body;
    }
    private static void login(Browser browser,String login,String password,boolean remember)throws Exception{
        browser.session();assertEquals(200,browser.send("/api/auth/login",data(login,password,remember)).statusCode());
    }
    @Test void persistedDeviceLoginRestoresAndAllRevocationPathsRejectOldCookies()throws Exception{
        String login="autologin_test_"+UUID.randomUUID().toString().replace("-","").substring(0,18);
        String password=UUID.randomUUID()+"Aa7!",newPassword=UUID.randomUUID()+"Bb8!";
        long userId=0;
        try{
            var browser=new Browser();assertTrue(browser.session().get("user").isJsonNull());
            var registration=data(login,password,false);registration.addProperty("nickname","자동 로그인 검증");
            var registered=browser.send("/api/auth/register",registration);assertEquals(201,registered.statusCode());
            userId=Json.GSON.fromJson(registered.body(),JsonObject.class).getAsJsonObject("user").get("userId").getAsLong();
            assertFalse(browser.cookies.containsKey(COOKIE));
            assertEquals(200,browser.send("/api/auth/logout",new JsonObject()).statusCode());
            browser.session();var response=browser.send("/api/auth/login",data(login,password,true));assertEquals(200,response.statusCode());
            String token=browser.cookies.get(COOKIE);assertNotNull(token);assertEquals(43,token.length());
            String header=response.headers().allValues("Set-Cookie").stream().filter(h->h.startsWith(COOKIE+"=")&&!h.contains("Max-Age=0")).findFirst().orElseThrow();
            assertTrue(header.toLowerCase(Locale.ROOT).contains("httponly"));assertTrue(header.contains("SameSite=Lax"));
            try(var c=Database.open();var s=c.prepareStatement("SELECT TOKEN_HASH,EXPIRES_AT FROM REMEMBER_LOGIN WHERE USER_ID=?")){
                s.setLong(1,userId);try(var r=s.executeQuery()){assertTrue(r.next());assertEquals(64,r.getString(1).length());assertNotEquals(token,r.getString(1));assertTrue(r.getLong(2)>System.currentTimeMillis());}
            }
            var restored=Browser.withToken(token);assertEquals(login,restored.session().getAsJsonObject("user").get("loginId").getAsString());
            assertTrue(restored.cookies.containsKey("JSESSIONID"));assertNotEquals(browser.csrf,restored.csrf);
            var unsafe=Browser.withToken(token);assertEquals(403,unsafe.send("/api/auth/logout",new JsonObject()).statusCode());
            assertEquals(200,restored.send("/api/auth/logout",new JsonObject()).statusCode());assertFalse(restored.cookies.containsKey(COOKIE));
            assertTrue(Browser.withToken(token).session().get("user").isJsonNull());
            login(browser,login,password,true);String oldToken=browser.cookies.get(COOKIE);
            login(browser,login,password,false);assertFalse(browser.cookies.containsKey(COOKIE));assertTrue(Browser.withToken(oldToken).session().get("user").isJsonNull());
            login(browser,login,password,true);String passwordToken=browser.cookies.get(COOKIE);
            var change=new JsonObject();change.addProperty("currentPassword",password);change.addProperty("newPassword",newPassword);change.addProperty("newPasswordConfirm",newPassword);
            assertEquals(200,browser.send("/api/auth/change-password",change).statusCode());
            assertTrue(Browser.withToken(passwordToken).session().get("user").isJsonNull());
            login(browser,login,newPassword,true);String renameToken=browser.cookies.get(COOKIE);
            var rename=new JsonObject();String newLogin=login+"_x";rename.addProperty("currentPassword",newPassword);rename.addProperty("newLoginId",newLogin);
            assertEquals(200,browser.send("/api/auth/change-id",rename).statusCode());login=newLogin;
            assertFalse(browser.cookies.containsKey(COOKIE));assertTrue(Browser.withToken(renameToken).session().get("user").isJsonNull());
            login(browser,login,newPassword,true);String expiredToken=browser.cookies.get(COOKIE);
            try(var c=Database.open();var s=c.prepareStatement("UPDATE REMEMBER_LOGIN SET EXPIRES_AT=0 WHERE USER_ID=?")){s.setLong(1,userId);s.executeUpdate();}
            assertTrue(Browser.withToken(expiredToken).session().get("user").isJsonNull());
            login(browser,login,newPassword,true);String inactiveToken=browser.cookies.get(COOKIE);
            var deactivate=new JsonObject();deactivate.addProperty("currentPassword",newPassword);deactivate.addProperty("confirmation","탈퇴");
            assertEquals(200,browser.send("/api/auth/deactivate-account",deactivate).statusCode());
            assertTrue(Browser.withToken(inactiveToken).session().get("user").isJsonNull());
        }finally{
            if(userId>0)try(var c=Database.open()){
                // Verify ownership before touching rows; existing account IDs are never used.
                try(var s=c.prepareStatement("SELECT LOGIN_ID FROM APP_USER WHERE USER_ID=?")){
                    s.setLong(1,userId);try(var r=s.executeQuery()){assertTrue(r.next());assertEquals(login,r.getString(1));}
                }
                c.setAutoCommit(false);
                try{
                    for(String table:List.of("REMEMBER_LOGIN","USER_PREFERENCE","APP_USER"))try(var s=c.prepareStatement("DELETE FROM "+table+" WHERE USER_ID=?")){s.setLong(1,userId);s.executeUpdate();}
                    c.commit();
                }catch(Exception e){c.rollback();throw e;}
            }
        }
    }
}
