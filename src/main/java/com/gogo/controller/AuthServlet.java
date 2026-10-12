package com.gogo.controller;

import com.gogo.config.*;
import com.gogo.model.User;
import com.gogo.repository.UserRepository;
import com.gogo.service.Passwords;
import com.gogo.service.RememberMeService;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.sql.SQLException;
import java.util.*;

@WebServlet(urlPatterns={"/api/session","/api/auth/*"})
public class AuthServlet extends HttpServlet {
    private final UserRepository users=new UserRepository();
    private final RememberMeService remember=new RememberMeService();
    private static final String DUMMY_HASH=Passwords.hash("non-account-timing-comparison");
    private static final Map<String,long[]> ATTEMPTS=new LinkedHashMap<>();
    private static final Map<String,long[]> IP_ATTEMPTS=new LinkedHashMap<>();
    private static final int MAX_PER_ACCOUNT=12,MAX_PER_IP=40,MAX_TRACKED=5000;
    private static final long WINDOW=900_000;
    @Override protected void doGet(HttpServletRequest req,HttpServletResponse resp)throws IOException{
        var session=req.getSession();
        if(session.getAttribute("csrfToken")==null)session.setAttribute("csrfToken",UUID.randomUUID().toString());
        User user=(User)session.getAttribute("user");
        Map<String,Object> out=new LinkedHashMap<>();out.put("csrfToken",session.getAttribute("csrfToken"));out.put("user",user);out.put("preferences",session.getAttribute("sessionPreference"));out.put("tripCondition",session.getAttribute("tripCondition"));
        out.put("lastRecommendation",session.getAttribute("lastRecommendation"));
        out.put("admin",user!=null&&Boolean.TRUE.equals(session.getAttribute(AdminAccess.SESSION_KEY)));
        resp.getWriter().write(Json.GSON.toJson(out));
    }
    @Override protected void doPost(HttpServletRequest req,HttpServletResponse resp)throws IOException{
        if("/logout".equals(req.getPathInfo())){
            try{remember.revoke(req,resp);req.getSession().invalidate();resp.getWriter().write("{\"ok\":true}");}
            catch(SQLException e){req.getSession().invalidate();ApiFilter.databaseError(resp,e);}
            return;
        }
        if(Set.of("/change-id","/change-password","/deactivate-account").contains(Objects.toString(req.getPathInfo(),""))){
            changeAccount(req,resp);return;
        }
        if(!Set.of("/login","/register").contains(Objects.toString(req.getPathInfo(),"")))throw new ApiException(404,"요청한 기능을 찾을 수 없습니다.");
        var body=Json.body(req);String loginId=Json.string(body,"loginId","").strip().toLowerCase(Locale.ROOT);String password=Json.string(body,"password","");String nickname=Json.string(body,"nickname","").strip();
        if(!loginId.matches("[a-z0-9_]{3,40}")||password.length()<10||password.length()>128)throw new ApiException(400,"아이디는 영문·숫자·밑줄 3~40자, 비밀번호는 10~128자로 입력해 주세요.");
        boolean register="/register".equals(req.getPathInfo());
        boolean rememberLogin=false;
        if(body.has("rememberMe")){
            var value=body.get("rememberMe");
            if(!value.isJsonPrimitive()||!value.getAsJsonPrimitive().isBoolean())throw new ApiException(400,"자동 로그인 선택을 확인해 주세요.");
            rememberLogin=!register&&value.getAsBoolean();
        }
        if(register&&(nickname.isEmpty()||nickname.length()>30))throw new ApiException(400,"별명을 1~30자로 입력해 주세요.");
        rateLimit(req.getRemoteAddr(),req.getRemoteAddr()+":"+loginId);
        try{
            Database.initialize();User user;String passwordHash;
            if(register){passwordHash=Passwords.hash(password);try{user=users.create(loginId,passwordHash,nickname);}catch(SQLException e){if(e.getErrorCode()==1062)throw new ApiException(409,"이미 사용 중인 아이디입니다.");throw e;}}
            else{var credentials=users.find(loginId);boolean valid=Passwords.verify(password,credentials==null?DUMMY_HASH:credentials.passwordHash());if(credentials==null||!valid)throw new ApiException(401,"아이디 또는 비밀번호를 확인해 주세요.");user=credentials.user();passwordHash=credentials.passwordHash();}
            remember.login(req,resp,user,passwordHash,rememberLogin);
            // 성공한 시도는 세지 않는다: 같은 공유기·학교망 뒤의 여러 사람이 정상 로그인만으로 막히지 않게.
            synchronized(ATTEMPTS){ATTEMPTS.remove(req.getRemoteAddr()+":"+loginId);long[] ip=IP_ATTEMPTS.get(req.getRemoteAddr());if(ip!=null&&ip[1]>0)ip[1]--;}
            req.changeSessionId();var session=req.getSession();session.setAttribute("user",user);
            boolean admin=AdminAccess.refresh(session,user.userId());
            // Preserve guest trip/result so signing in to save does not lose the recommendation.
            if(session.getAttribute("sessionPreference")==null)session.setAttribute("sessionPreference",users.preferences(user.userId()));
            resp.setStatus(register?201:200);resp.getWriter().write(Json.GSON.toJson(Map.of("user",user,"csrfToken",session.getAttribute("csrfToken"),"preferences",session.getAttribute("sessionPreference"),"admin",admin)));
        }catch(SQLException e){ApiFilter.databaseError(resp,e);}
    }
    private void changeAccount(HttpServletRequest req,HttpServletResponse resp)throws IOException{
        var session=req.getSession(false);
        User user=session==null?null:(User)session.getAttribute("user");
        if(user==null)throw new ApiException(401,"로그인이 필요합니다.");
        var body=Json.body(req);
        String currentPassword=Json.string(body,"currentPassword","");
        if(currentPassword.isEmpty())throw new ApiException(400,"현재 비밀번호를 입력해 주세요.");
        String path=req.getPathInfo();
        String newLoginId=null,newPassword=null;
        if("/change-id".equals(path)){
            newLoginId=Json.string(body,"newLoginId","").strip().toLowerCase(Locale.ROOT);
            if(!newLoginId.matches("[a-z0-9_]{3,40}"))throw new ApiException(400,"아이디는 영문·숫자·밑줄 3~40자로 입력해 주세요.");
        }else if("/change-password".equals(path)){
            newPassword=Json.string(body,"newPassword","");
            if(newPassword.length()<10||newPassword.length()>128)throw new ApiException(400,"새 비밀번호는 10~128자로 입력해 주세요.");
            if(!newPassword.equals(Json.string(body,"newPasswordConfirm","")))throw new ApiException(400,"새 비밀번호 확인이 일치하지 않습니다.");
            if(newPassword.equals(currentPassword))throw new ApiException(400,"현재와 다른 비밀번호를 입력해 주세요.");
        }else if(!"탈퇴".equals(Json.string(body,"confirmation",""))){
            throw new ApiException(400,"확인란에 '탈퇴'를 입력해 주세요.");
        }
        rateLimit(req.getRemoteAddr(),req.getRemoteAddr()+":account:"+user.userId());
        try{
            Database.initialize();
            var credentials=users.findById(user.userId());
            if(credentials==null||!Passwords.verify(currentPassword,credentials.passwordHash()))throw new ApiException(401,"현재 비밀번호가 올바르지 않습니다.");
            if("/change-id".equals(path)){
                if(newLoginId.equals(credentials.user().loginId()))throw new ApiException(400,"현재 아이디와 다른 아이디를 입력해 주세요.");
                User changed;
                try{changed=users.changeLoginId(user.userId(),newLoginId);}catch(SQLException e){if(e.getErrorCode()==1062)throw new ApiException(409,"이미 사용 중인 아이디입니다.");throw e;}
                session.setAttribute("user",changed);
                remember.clear(req,resp);
                SessionRegistry.invalidateUserSessions(user.userId(),session);
                resp.getWriter().write(Json.GSON.toJson(Map.of("user",changed)));
            }else if("/change-password".equals(path)){
                users.changePassword(user.userId(),Passwords.hash(newPassword));
                remember.clear(req,resp);
                SessionRegistry.invalidateUserSessions(user.userId(),session);
                session.invalidate();
                resp.getWriter().write("{\"ok\":true}");
            }else{
                users.deactivateAccount(user.userId());
                remember.clear(req,resp);
                SessionRegistry.invalidateUserSessions(user.userId(),session);
                session.invalidate();
                resp.getWriter().write("{\"ok\":true}");
            }
            synchronized(ATTEMPTS){ATTEMPTS.remove(req.getRemoteAddr()+":account:"+user.userId());}
        }catch(SQLException e){ApiFilter.databaseError(resp,e);}
    }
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
