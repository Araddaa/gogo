package com.gogo.config;

import com.gogo.repository.TravelRepository;
import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import jakarta.servlet.annotation.WebListener;

/** 서버가 켜지면 장소 목록을 뒤에서 미리 읽어 둔다. 첫 방문자가 원격 DB에서 3만 곳을 받는 동안 기다리지 않게 한다. */
@WebListener
public class PlaceCacheWarmup implements ServletContextListener {
    @Override public void contextInitialized(ServletContextEvent event) {
        try {
            if (Database.settings().getOrDefault("GOGO_DB_URL", "").isBlank()) return;
        } catch (java.io.IOException e) { return; }
        TravelRepository.warmUp();
    }
}
