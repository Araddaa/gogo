package com.gogo.config;

import jakarta.servlet.*;
import jakarta.servlet.annotation.WebListener;

@WebListener
public class WebConfiguration implements ServletContextListener {
    @Override public void contextInitialized(ServletContextEvent event) {
        var cookie=event.getServletContext().getSessionCookieConfig();
        cookie.setHttpOnly(true);
        cookie.setAttribute("SameSite","Lax");
    }
}
