package com.gogo.config;

import jakarta.servlet.*;
import jakarta.servlet.annotation.WebListener;

@WebListener
public class WebConfiguration implements ServletContextListener {
    @Override public void contextInitialized(ServletContextEvent event) {
        var cookie=event.getServletContext().getSessionCookieConfig();
        cookie.setHttpOnly(true);
        cookie.setAttribute("SameSite","Lax");
        // HTTPS로 배포할 때 GOGO_SECURE_COOKIE=true로 두면 세션 쿠키가 암호화된 연결에서만 오간다. 로컬 HTTP 개발은 기본값(false)으로 둔다.
        try{if(Boolean.parseBoolean(Database.settings().get("GOGO_SECURE_COOKIE")))cookie.setSecure(true);}
        catch(java.io.IOException e){event.getServletContext().log("GOGO_SECURE_COOKIE를 읽지 못해 기본값(false)을 씁니다.");}
    }
}
