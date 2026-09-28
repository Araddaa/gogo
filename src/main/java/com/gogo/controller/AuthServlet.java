package com.gogo.controller;

import com.gogo.config.*;
import com.gogo.model.User;
import com.gogo.repository.UserRepository;
import com.gogo.service.Passwords;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.sql.SQLException;
import java.util.*;

@WebServlet(urlPatterns={"/api/session","/api/auth/*"})
public class AuthServlet extends HttpServlet {
    private final UserRepository users=new UserRepository();
    private static final String DUMMY_HASH=Passwords.hash("non-account-timing-comparison");
    private static final Map<String,long[]> ATTEMPTS=new LinkedHashMap<>();
    @Override protected void doGet(HttpServletRequest req,HttpServletResponse resp)throws IOException{
        var session=req.getSession();
        if(session.getAttribute("csrfToken")==null)session.setAttribute("csrfToken",UUID.randomUUID().toString());
        User user=(User)session.getAttribute("user");
        Map<String,Object> out=new LinkedHashMap<>();out.put("csrfToken",session.getAttribute("csrfToken"));out.put("user",user);out.put("preferences",session.getAttribute("sessionPreference"));out.put("tripCondition",session.getAttribute("tripCondition"));
        out.put("lastRecommendation",session.getAttribute("lastRecommendation"));
        resp.getWriter().write(Json.GSON.toJson(out));
    }
    @Override protected void doPost(HttpServletRequest req,HttpServletResponse resp)throws IOException{
        if("/logout".equals(req.getPathInfo())){req.getSession().invalidate();resp.getWriter().write("{\"ok\":true}");return;}
        if(!Set.of("/login","/register").contains(Objects.toString(req.getPathInfo(),"")))throw new ApiException(404,"요청한 기능을 찾을 수 없습니다.");
        var body=Json.body(req);String loginId=Json.string(body,"loginId","").strip().toLowerCase(Locale.ROOT);String password=Json.string(body,"password","");String nickname=Json.string(body,"nickname","").strip();
        if(!loginId.matches("[a-z0-9_]{3,40}")||password.length()<10||password.length()>128)throw new ApiException(400,"아이디는 영문·숫자·밑줄 3~40자, 비밀번호는 10~128자로 입력해 주세요.");
        boolean register="/register".equals(req.getPathInfo());
        if(register&&(nickname.isEmpty()||nickname.length()>30))throw new ApiException(400,"별명을 1~30자로 입력해 주세요.");
        rateLimit(req.getRemoteAddr()+":"+loginId);
        try{
            Database.initialize();User user;
            if(register){try{user=users.create(loginId,Passwords.hash(password),nickname);}catch(SQLException e){if(e.getErrorCode()==1062)throw new ApiException(409,"이미 사용 중인 아이디입니다.");throw e;}}
            else{var credentials=users.find(loginId);boolean valid=Passwords.verify(password,credentials==null?DUMMY_HASH:credentials.passwordHash());if(credentials==null||!valid)throw new ApiException(401,"아이디 또는 비밀번호를 확인해 주세요.");user=credentials.user();}
            synchronized(ATTEMPTS){ATTEMPTS.remove(req.getRemoteAddr()+":"+loginId);}
            req.changeSessionId();var session=req.getSession();session.setAttribute("user",user);
            // Preserve guest trip/result so signing in to save does not lose the recommendation.
            if(session.getAttribute("sessionPreference")==null)session.setAttribute("sessionPreference",users.preferences(user.userId()));
            resp.setStatus(register?201:200);resp.getWriter().write(Json.GSON.toJson(Map.of("user",user,"csrfToken",session.getAttribute("csrfToken"),"preferences",session.getAttribute("sessionPreference"))));
        }catch(SQLException e){ApiFilter.databaseError(resp,e);}
    }
    private static void rateLimit(String key){synchronized(ATTEMPTS){long now=System.currentTimeMillis();ATTEMPTS.entrySet().removeIf(e->now-e.getValue()[0]>900_000);if(ATTEMPTS.size()>=2000&&!ATTEMPTS.containsKey(key))throw new ApiException(429,"로그인 요청이 많습니다. 잠시 후 시도해 주세요.");long[] attempt=ATTEMPTS.computeIfAbsent(key,k->new long[]{now,0});if(++attempt[1]>12)throw new ApiException(429,"로그인 시도가 많습니다. 15분 후 다시 시도해 주세요.");}}
}
