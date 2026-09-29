package com.gogo.realtime;

import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import jakarta.servlet.annotation.WebListener;

/** 웹앱을 내리거나 다시 올릴 때 감귤 배구 경기 스레드가 남지 않게 멈춘다. */
@WebListener
public class VolleyLifecycle implements ServletContextListener {
    @Override public void contextDestroyed(ServletContextEvent event) { VolleyEndpoint.shutdown(); }
}
