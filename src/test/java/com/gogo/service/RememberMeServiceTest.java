package com.gogo.service;

import com.gogo.model.User;
import jakarta.servlet.http.*;
import java.lang.reflect.Proxy;
import java.sql.SQLException;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RememberMeServiceTest {
    private static final User USER=new User(7,"traveler","여행자");
    private static final String PASSWORD_HASH="encoded-password-hash";
    private static final class Store implements RememberMeService.Store {
        record Saved(long userId,String passwordHash,long expiresAt){}
        final Map<String,Saved> tokens=new HashMap<>();
        User user=USER;String passwordHash=PASSWORD_HASH;boolean active=true,fail=false;int finds;
        public void save(String hash,long id,String password,long expiry)throws SQLException{
            if(fail)throw new SQLException();
            tokens.put(hash,new Saved(id,password,expiry));
        }
        public User find(String hash,long now)throws SQLException{
            finds++;if(fail)throw new SQLException();var row=tokens.get(hash);
            return row!=null&&row.expiresAt()>now&&active&&row.passwordHash().equals(passwordHash)?user:null;
        }
        public void delete(String hash)throws SQLException{if(fail)throw new SQLException();tokens.remove(hash);}
        public Map<String,Integer> preferences(long id)throws SQLException{if(fail)throw new SQLException();return Map.of("NATURE",2);}
    }
    private static final class Exchange {
        String method="GET";boolean exists,secure;int rotations;Cookie[] incoming;
        final Map<String,Object> attributes=new HashMap<>();
        final Map<String,String> headers=new HashMap<>();
        final List<Cookie> outgoing=new ArrayList<>();
        final HttpSession session=(HttpSession)Proxy.newProxyInstance(HttpSession.class.getClassLoader(),new Class<?>[]{HttpSession.class},(p,m,a)->switch(m.getName()){
            case "getAttribute"->attributes.get(a[0]);case "setAttribute"->{attributes.put((String)a[0],a[1]);yield null;}default->null;
        });
        final HttpServletRequest request=(HttpServletRequest)Proxy.newProxyInstance(HttpServletRequest.class.getClassLoader(),new Class<?>[]{HttpServletRequest.class},(p,m,a)->switch(m.getName()){
            case "getCookies"->incoming;case "getMethod"->method;case "getContextPath"->"/gogo";case "isSecure"->secure;
            case "getSession"->{if(a==null||Boolean.TRUE.equals(a[0]))exists=true;yield exists?session:null;}
            case "changeSessionId"->{rotations++;yield "rotated";}default->null;
        });
        final HttpServletResponse response=(HttpServletResponse)Proxy.newProxyInstance(HttpServletResponse.class.getClassLoader(),new Class<?>[]{HttpServletResponse.class},(p,m,a)->switch(m.getName()){
            case "addCookie"->{outgoing.add((Cookie)a[0]);yield null;}case "setHeader"->{headers.put((String)a[0],(String)a[1]);yield null;}default->null;
        });
        Cookie lastCookie(){return outgoing.get(outgoing.size()-1);}
        void use(Cookie cookie){incoming=new Cookie[]{cookie};}
    }
    private static Cookie issue(Store store)throws Exception{
        var exchange=new Exchange();new RememberMeService(store,()->1_000L).login(exchange.request,exchange.response,USER,PASSWORD_HASH,true);return exchange.lastCookie();
    }
    @Test void optInUsesUniqueRandomCookiesAndOnlyTheirDigestsAreStored()throws Exception{
        var store=new Store();Cookie first=issue(store),second=issue(store);
        assertNotEquals(first.getValue(),second.getValue());assertEquals(43,first.getValue().length());
        assertEquals(2,store.tokens.size());assertFalse(store.tokens.containsKey(first.getValue()));
        var saved=store.tokens.get(RememberMeService.hash(first.getValue()));
        assertEquals(USER.userId(),saved.userId());assertEquals(1_000L+RememberMeService.MAX_AGE*1000L,saved.expiresAt());
        assertEquals("/gogo",first.getPath());assertEquals(RememberMeService.MAX_AGE,first.getMaxAge());
        assertTrue(first.isHttpOnly());assertEquals("Lax",first.getAttribute("SameSite"));
    }
    @Test void optingOutRevokesThePreviousDeviceLogin()throws Exception{
        var store=new Store();var exchange=new Exchange();exchange.use(issue(store));
        new RememberMeService(store,()->2_000L).login(exchange.request,exchange.response,USER,PASSWORD_HASH,false);
        assertTrue(store.tokens.isEmpty());assertEquals(0,exchange.lastCookie().getMaxAge());
    }
    @Test void restoresAnExpiredSessionAndPreservesGuestTripAndPreferences()throws Exception{
        var store=new Store();var exchange=new Exchange();exchange.use(issue(store));exchange.exists=true;
        exchange.attributes.put("csrfToken","old-token");exchange.attributes.put("lastRecommendation","guest-result");
        exchange.attributes.put("sessionPreference",Map.of("SEA",2));
        new RememberMeService(store,()->2_000L).restore(exchange.request,exchange.response);
        assertEquals(USER,exchange.attributes.get("user"));assertEquals(1,exchange.rotations);
        assertNotEquals("old-token",exchange.attributes.get("csrfToken"));assertEquals("guest-result",exchange.attributes.get("lastRecommendation"));
        assertEquals(Map.of("SEA",2),exchange.attributes.get("sessionPreference"));assertEquals("no-store",exchange.headers.get("Cache-Control"));
        assertTrue(exchange.outgoing.isEmpty(),"Restoration must not extend the absolute expiration");
    }
    @Test void freshBrowserSessionLoadsSavedPreferences()throws Exception{
        var store=new Store();var exchange=new Exchange();exchange.use(issue(store));
        new RememberMeService(store,()->2_000L).restore(exchange.request,exchange.response);
        assertTrue(exchange.exists);assertEquals(USER,exchange.attributes.get("user"));
        assertEquals(Map.of("NATURE",2),exchange.attributes.get("sessionPreference"));
    }
    @Test void expiredUnknownAndMalformedCookiesCannotAuthenticate()throws Exception{
        var store=new Store();Cookie expired=issue(store);
        for(Cookie cookie:List.of(expired,new Cookie(RememberMeService.COOKIE_NAME,"x".repeat(43)),new Cookie(RememberMeService.COOKIE_NAME,"tampered!"))){
            var exchange=new Exchange();exchange.use(cookie);
            new RememberMeService(store,()->1_000L+RememberMeService.MAX_AGE*1000L).restore(exchange.request,exchange.response);
            assertNull(exchange.attributes.get("user"));assertEquals(0,exchange.lastCookie().getMaxAge());assertFalse(exchange.exists);
        }
        assertEquals(2,store.finds,"Malformed cookies must not reach the DB");assertTrue(store.tokens.isEmpty());
    }
    @Test void existingLoginAndUnsafeRequestsNeverRestoreAnotherIdentity()throws Exception{
        var store=new Store();Cookie cookie=issue(store);var service=new RememberMeService(store,()->2_000L);
        var signedIn=new Exchange();signedIn.use(cookie);signedIn.exists=true;var other=new User(8,"other","다른 여행자");signedIn.attributes.put("user",other);
        service.restore(signedIn.request,signedIn.response);assertEquals(other,signedIn.attributes.get("user"));
        var post=new Exchange();post.use(cookie);post.method="POST";service.restore(post.request,post.response);
        assertFalse(post.exists);assertEquals(0,store.finds);
    }
    @Test void logoutRevokesAReplayOfTheCookie()throws Exception{
        var store=new Store();Cookie cookie=issue(store);var service=new RememberMeService(store,()->2_000L);
        var logout=new Exchange();logout.use(cookie);service.revoke(logout.request,logout.response);
        var replay=new Exchange();replay.use(cookie);service.restore(replay.request,replay.response);
        assertNull(replay.attributes.get("user"));assertEquals(0,logout.lastCookie().getMaxAge());
    }
    @Test void changedPasswordOrInactiveAccountCannotRestore()throws Exception{
        for(boolean deactivate:List.of(false,true)){
            var store=new Store();var exchange=new Exchange();exchange.use(issue(store));
            if(deactivate)store.active=false;else store.passwordHash="new-password-hash";
            new RememberMeService(store,()->2_000L).restore(exchange.request,exchange.response);
            assertNull(exchange.attributes.get("user"));assertTrue(store.tokens.isEmpty());
        }
    }
    @Test void databaseFailureKeepsTheCookieForRetryAndDoesNotPartiallyLogin()throws Exception{
        var store=new Store();var exchange=new Exchange();exchange.use(issue(store));store.fail=true;
        assertThrows(SQLException.class,()->new RememberMeService(store,()->2_000L).restore(exchange.request,exchange.response));
        assertNull(exchange.attributes.get("user"));assertFalse(exchange.exists);assertTrue(exchange.outgoing.isEmpty());
    }
    @Test void httpsAlwaysUsesASecureCookie()throws Exception{
        var exchange=new Exchange();exchange.secure=true;
        new RememberMeService(new Store(),()->1_000L).login(exchange.request,exchange.response,USER,PASSWORD_HASH,true);
        assertTrue(exchange.lastCookie().getSecure());
    }
}
