package com.gogo.service;

import com.gogo.config.Database;
import com.gogo.model.User;
import com.gogo.repository.RememberMeRepository;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.security.*;
import java.sql.SQLException;
import java.util.*;
import java.util.function.LongSupplier;

/** A device login lasts at most 30 days; the password is never stored in a cookie. */
public final class RememberMeService {
    public static final String COOKIE_NAME="gogo_remember";
    public static final int MAX_AGE=30*24*60*60;
    private static final SecureRandom RANDOM=new SecureRandom();
    public interface Store {
        void save(String hash,long userId,String passwordHash,long expiresAt) throws SQLException;
        User find(String hash,long now) throws SQLException;
        void delete(String hash) throws SQLException;
        Map<String,Integer> preferences(long userId) throws SQLException;
    }
    private final Store store;
    private final LongSupplier clock;
    public RememberMeService(){this(new RememberMeRepository(),System::currentTimeMillis);}
    public RememberMeService(Store store,LongSupplier clock){this.store=store;this.clock=clock;}

    public void login(HttpServletRequest request,HttpServletResponse response,User user,String passwordHash,boolean remember) throws SQLException {
        revoke(request,response);
        if(!remember)return;
        byte[] bytes=new byte[32];RANDOM.nextBytes(bytes);
        String token=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        store.save(hash(token),user.userId(),passwordHash,clock.getAsLong()+MAX_AGE*1000L);
        response.addCookie(cookie(request,token,MAX_AGE));
    }
    public void restore(HttpServletRequest request,HttpServletResponse response) throws SQLException {
        // Unsafe requests must still obtain a session and its CSRF token through GET first.
        if(!Set.of("GET","HEAD").contains(request.getMethod()))return;
        var existing=request.getSession(false);
        if(existing!=null&&existing.getAttribute("user")!=null)return;
        String token=token(request);
        if(token==null)return;
        if(!valid(token)){clear(request,response);return;}
        User user=store.find(hash(token),clock.getAsLong());
        if(user==null){store.delete(hash(token));clear(request,response);return;}
        // Load data before authenticating, so a DB failure cannot leave a partial login.
        var preferences=store.preferences(user.userId());
        var session=request.getSession();
        synchronized(session) {
            if(session.getAttribute("user")!=null)return;
            request.changeSessionId();
            session.setAttribute("user",user);
            session.setAttribute("csrfToken",UUID.randomUUID().toString());
            if(session.getAttribute("sessionPreference")==null)session.setAttribute("sessionPreference",preferences);
        }
        response.setHeader("Cache-Control","no-store");
    }
    public void revoke(HttpServletRequest request,HttpServletResponse response) throws SQLException {
        String token=token(request);
        // Clear locally even if the DB fails; callers must not report successful revocation on failure.
        clear(request,response);
        if(valid(token))store.delete(hash(token));
    }
    public void clear(HttpServletRequest request,HttpServletResponse response){response.addCookie(cookie(request,"",0));}
    private static String token(HttpServletRequest request){
        Cookie[] cookies=request.getCookies();if(cookies==null)return null;
        for(Cookie cookie:cookies)if(COOKIE_NAME.equals(cookie.getName()))return cookie.getValue();
        return null;
    }
    private static boolean valid(String token){return token!=null&&token.matches("[A-Za-z0-9_-]{43}");}
    static String hash(String token){
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(java.nio.charset.StandardCharsets.US_ASCII)));}
        catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    private static Cookie cookie(HttpServletRequest request,String value,int age){
        Cookie cookie=new Cookie(COOKIE_NAME,value);
        cookie.setPath(request.getContextPath().isEmpty()?"/":request.getContextPath());
        cookie.setMaxAge(age);cookie.setHttpOnly(true);cookie.setAttribute("SameSite","Lax");
        boolean secure=request.isSecure();
        try{secure|=Boolean.parseBoolean(Database.settings().get("GOGO_SECURE_COOKIE"));}catch(IOException ignored){}
        cookie.setSecure(secure);return cookie;
    }
}
