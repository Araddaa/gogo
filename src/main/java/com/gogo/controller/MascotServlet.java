package com.gogo.controller;

import com.gogo.ai.MascotSlmService;
import com.gogo.config.*;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.*;
import java.io.IOException;

@WebServlet("/api/mascot/chat")
public final class MascotServlet extends HttpServlet {
    private final MascotSlmService slm;
    public MascotServlet(){this(new MascotSlmService());}
    public MascotServlet(MascotSlmService slm){this.slm=slm;}
    @Override protected void doPost(HttpServletRequest request,HttpServletResponse response)throws IOException{
        var session=request.getSession();long now=System.currentTimeMillis();
        synchronized(session){
            long[] attempts=(long[])session.getAttribute("mascotChatRate");
            if(attempts==null||now-attempts[0]>600_000){attempts=new long[]{now,0};session.setAttribute("mascotChatRate",attempts);}
            if(++attempts[1]>30)throw new ApiException(429,"감감이 잠깐 쉬는 중이에요. 조금 뒤에 다시 물어봐 주세요.");
        }
        response.getWriter().write(Json.GSON.toJson(slm.answer(Json.body(request),session)));
    }
}
