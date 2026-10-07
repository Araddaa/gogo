package com.gogo.config;

import com.gogo.service.FoodInfoBackfill;
import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import jakarta.servlet.annotation.WebListener;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * 서버가 켜져 있는 동안 음식점 메뉴를 하루 700곳까지 채운다. 시작 2분 뒤 한 번, 이후 3시간마다 확인하며,
 * 오늘 예산을 다 썼으면 바로 끝난다. GOGO_FOOD_INFO_BACKFILL=false 이거나 TOUR_API_KEY가 없으면 돌지 않는다.
 */
@WebListener
public class FoodInfoBackfillScheduler implements ServletContextListener {
    private ScheduledExecutorService executor;

    @Override public void contextInitialized(ServletContextEvent event) {
        try {
            var settings = Database.settings();
            if ("false".equalsIgnoreCase(settings.getOrDefault("GOGO_FOOD_INFO_BACKFILL", "true"))) return;
            if (settings.getOrDefault("TOUR_API_KEY", "").isBlank() || settings.getOrDefault("GOGO_DB_URL", "").isBlank()) return;
        } catch (java.io.IOException e) { return; }
        executor = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "food-info-backfill");
            thread.setDaemon(true);
            return thread;
        });
        executor.scheduleWithFixedDelay(FoodInfoBackfillScheduler::runOnce, 2, 180, TimeUnit.MINUTES);
    }

    static void runOnce() {
        try {
            var result = FoodInfoBackfill.runShared(FoodInfoBackfill.DAILY_LIMIT, false);
            if (result != null && (result.fetched() > 0 || result.failed() > 0 || result.stopReason() != null)) System.out.println("[food-info-backfill] " + result);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            System.err.println("[food-info-backfill] skipped: " + e.getClass().getSimpleName());
        }
    }

    @Override public void contextDestroyed(ServletContextEvent event) {
        if (executor != null) executor.shutdownNow();
    }
}
