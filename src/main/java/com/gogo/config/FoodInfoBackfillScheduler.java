package com.gogo.config;

import com.gogo.service.FoodInfoBackfill;
import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import jakarta.servlet.annotation.WebListener;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 서버가 켜져 있는 동안 음식점 메뉴를 하루 700곳까지 채운다. 시작 2분 뒤 한 번, 이후 3시간마다 확인하며,
 * 오늘 예산을 다 썼으면 바로 끝난다. TOUR_API_KEY가 없으면 돌지 않고, GOGO_FOOD_INFO_BACKFILL=false
 * (.env 또는 관리자 화면의 기능 스위치)이면 그 회차를 건너뛴다. 관리자 화면에서 지금 바로 돌릴 수도 있다.
 */
@WebListener
public class FoodInfoBackfillScheduler implements ServletContextListener {
    public record Status(boolean running, String lastRunAt, String lastResult) {}
    private static final AtomicBoolean RUNNING = new AtomicBoolean();
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("MM-dd HH:mm").withZone(ZoneId.of("Asia/Seoul"));
    private static volatile String lastRunAt, lastResult;
    private ScheduledExecutorService executor;

    @Override public void contextInitialized(ServletContextEvent event) {
        try {
            var settings = Database.settings();
            if (settings.getOrDefault("TOUR_API_KEY", "").isBlank() || settings.getOrDefault("GOGO_DB_URL", "").isBlank()) return;
        } catch (java.io.IOException e) { return; }
        executor = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "food-info-backfill");
            thread.setDaemon(true);
            return thread;
        });
        executor.scheduleWithFixedDelay(FoodInfoBackfillScheduler::scheduledRun, 2, 180, TimeUnit.MINUTES);
    }

    static void scheduledRun() {
        try {
            if ("false".equalsIgnoreCase(Database.settings().getOrDefault("GOGO_FOOD_INFO_BACKFILL", "true").strip())) return;
        } catch (java.io.IOException e) { return; }
        runOnce();
    }

    /** Starts a run in the background (admin page). False when one is already running on this server. */
    public static boolean startNow() {
        if (RUNNING.get()) return false;
        Thread thread = new Thread(FoodInfoBackfillScheduler::runOnce, "food-info-backfill-manual");
        thread.setDaemon(true);
        thread.start();
        return true;
    }

    public static Status status() { return new Status(RUNNING.get(), lastRunAt, lastResult); }

    static void runOnce() {
        if (!RUNNING.compareAndSet(false, true)) return;
        try {
            var result = FoodInfoBackfill.runShared(FoodInfoBackfill.DAILY_LIMIT, false);
            lastResult = result == null ? "다른 곳에서 이미 채우는 중이라 건너뜀"
                    : "가져옴 " + result.fetched() + "곳 (메뉴 있음 " + result.withMenu() + ") · 실패 " + result.failed()
                      + (result.stopReason() == null ? "" : " · " + result.stopReason());
            if (result != null && (result.fetched() > 0 || result.failed() > 0 || result.stopReason() != null)) System.out.println("[food-info-backfill] " + result);
        } catch (InterruptedException e) {
            lastResult = "중단됨";
            Thread.currentThread().interrupt();
        } catch (IllegalStateException e) {
            lastResult = e.getMessage();
        } catch (Exception e) {
            lastResult = "실패 (" + e.getClass().getSimpleName() + ")";
            System.err.println("[food-info-backfill] skipped: " + e.getClass().getSimpleName());
        } finally {
            lastRunAt = TIME.format(Instant.now());
            RUNNING.set(false);
        }
    }

    @Override public void contextDestroyed(ServletContextEvent event) {
        if (executor != null) executor.shutdownNow();
    }
}
