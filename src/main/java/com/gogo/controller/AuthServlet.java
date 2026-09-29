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
        rateLimit(req.getRemoteAddr(),req.getRemoteAddr()+":"+loginId);
        try{
            Database.initialize();User user;
            if(register){try{user=users.create(loginId,Passwords.hash(password),nickname);}catch(SQLException e){if(e.getErrorCode()==1062)throw new ApiException(409,"이미 사용 중인 아이디입니다.");throw e;}}
            else{var credentials=users.find(loginId);boolean valid=Passwords.verify(password,credentials==null?DUMMY_HASH:credentials.passwordHash());if(credentials==null||!valid)throw new ApiException(401,"아이디 또는 비밀번호를 확인해 주세요.");user=credentials.user();}
            // 성공한 시도는 세지 않는다: 같은 공유기·학교망 뒤의 여러 사람이 정상 로그인만으로 막히지 않게.
            synchronized(ATTEMPTS){ATTEMPTS.remove(req.getRemoteAddr()+":"+loginId);long[] ip=IP_ATTEMPTS.get(req.getRemoteAddr());if(ip!=null&&ip[1]>0)ip[1]--;}
            req.changeSessionId();var session=req.getSession();session.setAttribute("user",user);
            // Preserve guest trip/result so signing in to save does not lose the recommendation.
            if(session.getAttribute("sessionPreference")==null)session.setAttribute("sessionPreference",users.preferences(user.userId()));
            resp.setStatus(register?201:200);resp.getWriter().write(Json.GSON.toJson(Map.of("user",user,"csrfToken",session.getAttribute("csrfToken"),"preferences",session.getAttribute("sessionPreference"))));
        }catch(SQLException e){ApiFilter.databaseError(resp,e);}
    }
    /** 한 IP에서 여러 아이디로 시도하는 것까지 막는 IP 단위 한도. 비밀번호 해시(PBKDF2)는 비싸서 CPU 소모 공격도 함께 막는다. */
    private static final Map<String,long[]> IP_ATTEMPTS=new LinkedHashMap<>();
    static final int MAX_PER_ACCOUNT=12,MAX_PER_IP=40,MAX_TRACKED=5000;
    static final long WINDOW=900_000;
    /**
     * 15분 동안 (IP, 아이디)마다 12번, IP마다 40번까지. 기록이 너무 많아지면 가장 오래된 기록부터 지운다.
     * 예전에는 기록이 가득 차면 모든 사람의 로그인을 막아서, 한 사람이 아이디만 바꿔 요청해도 전체 로그인이 멈췄다.
     */
    private static void rateLimit(String ip,String key){
        long now=System.currentTimeMillis();
        synchronized(ATTEMPTS){
            count(IP_ATTEMPTS,ip,now,MAX_PER_IP);
            count(ATTEMPTS,key,now,MAX_PER_ACCOUNT);
        }
    }
    private static void count(Map<String,long[]> attempts,String key,long now,int limit){
        attempts.entrySet().removeIf(e->now-e.getValue()[0]>WINDOW);
        var oldest=attempts.keySet().iterator();
        while(attempts.size()>=MAX_TRACKED&&!attempts.containsKey(key)&&oldest.hasNext()){oldest.next();oldest.remove();}
        long[] attempt=attempts.computeIfAbsent(key,k->new long[]{now,0});
        if(++attempt[1]>limit)throw new ApiException(429,"로그인 시도가 많습니다. 15분 후 다시 시도해 주세요.");
    }
}
