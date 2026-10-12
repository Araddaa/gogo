package com.gogo.service;

import com.gogo.config.Database;
import com.gogo.repository.PlaceFoodInfoRepository;
import com.gogo.repository.PlaceFoodInfoRepository.Pending;
import com.gogo.service.PlaceFoodInfoService.FoodInfo;
import java.io.IOException;
import java.sql.SQLException;
import java.time.*;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 관광공사 음식점 메뉴·영업 정보(detailIntro2)를 하루 최대 700곳씩 미리 채운다.
 * 공공데이터포털 개발계정 하루 한도(보통 1,000건)를 다 쓰지 않도록, 오늘(서울 기준) 이미 받은 건수(상세 창 조회 포함)를
 * 700에서 빼고 남은 만큼만 부른다. 여러 서버가 같은 DB를 쓰면 JOB_LEASE 임대를 가진 한 곳에서만 돈다.
 * 원격 DB 연결이 끊겨도 버티도록 연결을 오래 잡지 않고, 20곳씩 모아 짧은 연결 하나로 저장한다.
 */
public final class FoodInfoBackfill {
    public static final int DAILY_LIMIT = 700;
    static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    static final int MAX_CONSECUTIVE_FAILURES = 3, SAVE_BATCH = 20;
    static final Duration LEASE = Duration.ofMinutes(15);
    static final String JOB = "food-info-backfill";

    public interface Store {
        List<Pending> pending(Instant staleBefore, int limit) throws SQLException;
        long pendingCount(Instant staleBefore) throws SQLException;
        long fetchedSince(Instant since) throws SQLException;
        void saveAll(Map<Long, FoodInfo> rows) throws SQLException;
        /** 임대를 새로 얻거나 연장한다. 다른 곳이 유효한 임대를 가지고 있으면 false. */
        boolean lease(String job, String holder, Duration ttl) throws SQLException;
        void release(String job, String holder) throws SQLException;
    }
    public interface Sleeper { void sleep(long millis) throws InterruptedException; }
    public record Result(long remainingBefore, int budget, int fetched, int withMenu, int failed, String stopReason) {
        @Override public String toString() {
            return "음식점 메뉴 적재: 대상 " + remainingBefore + "곳, 오늘 예산 " + budget + "건, 저장 " + fetched + "곳(메뉴 있음 " + withMenu + "), 실패 " + failed
                + (stopReason == null ? "" : ", 중단: " + stopReason);
        }
    }

    private final Store store;
    private final PlaceFoodInfoService.Fetcher fetcher;
    private final Clock clock;
    private final Sleeper sleeper;
    private final long pauseMillis;

    public FoodInfoBackfill(Store store, PlaceFoodInfoService.Fetcher fetcher, Clock clock, Sleeper sleeper, long pauseMillis) {
        this.store = store; this.fetcher = fetcher; this.clock = clock; this.sleeper = sleeper; this.pauseMillis = pauseMillis;
    }

    /** limit은 DAILY_LIMIT 이하로 잘린다. dryRun이면 대상과 예산만 계산한다. 다른 곳에서 실행 중이면 null. */
    public Result run(int limit, boolean dryRun) throws SQLException, InterruptedException {
        String holder = UUID.randomUUID().toString();
        if (!dryRun && !store.lease(JOB, holder, LEASE)) return null;
        try { return work(limit, dryRun, holder); }
        finally { if (!dryRun) try { store.release(JOB, holder); } catch (SQLException ignored) { /* 만료되면 풀린다 */ } }
    }

    private Result work(int limit, boolean dryRun, String holder) throws SQLException, InterruptedException {
        Instant now = clock.instant();
        Instant staleBefore = now.minus(PlaceFoodInfoService.FRESH);
        Instant today = LocalDate.ofInstant(now, SEOUL).atStartOfDay(SEOUL).toInstant();
        long remaining = store.pendingCount(staleBefore);
        int budget = (int) Math.max(0, Math.min(Math.min(limit, DAILY_LIMIT), DAILY_LIMIT - store.fetchedSince(today)));
        if (dryRun || budget == 0 || remaining == 0)
            return new Result(remaining, budget, 0, 0, 0, budget == 0 && remaining > 0 ? "오늘 호출 예산을 다 썼어요" : null);
        var batch = new Batch(holder);
        int failed = 0, failuresInRow = 0, calls = 0;
        String stop = null;
        for (Pending place : store.pending(staleBefore, budget)) {
            if (calls++ > 0) sleeper.sleep(pauseMillis);
            try {
                batch.rows.put(place.placeId(), PlaceFoodInfoService.parse(fetcher.intro(place.contentId()), clock.instant()));
                failuresInRow = 0;
            } catch (PlaceFoodInfoService.QuotaException e) {
                stop = "API 하루 호출 한도 초과"; break;
            } catch (IOException | RuntimeException e) {
                failed++;
                if (++failuresInRow >= MAX_CONSECUTIVE_FAILURES) { stop = "연속 " + failuresInRow + "번 실패 (" + e.getMessage() + ")"; break; }
            }
            if (batch.rows.size() >= SAVE_BATCH && (stop = batch.flush()) != null) break;
        }
        // 멈췄더라도 이미 받은 결과는 저장한다 (API 호출을 헛되이 쓰지 않도록).
        String last = batch.flush();
        if (stop == null) stop = last;
        return new Result(remaining, budget, batch.saved, batch.withMenu, failed, stop);
    }

    /** 받은 결과를 모아 두었다가 짧은 연결 하나로 저장하고 임대를 연장한다. */
    private final class Batch {
        final Map<Long, FoodInfo> rows = new LinkedHashMap<>();
        final String holder;
        int saved, withMenu;
        Batch(String holder) { this.holder = holder; }

        /** 실패하면 3초 뒤 한 번 더 시도하고, 그래도 안 되면 멈출 이유를 돌려준다. */
        String flush() throws InterruptedException {
            if (rows.isEmpty()) return null;
            for (int attempt = 1; ; attempt++) {
                try {
                    store.saveAll(rows);
                    saved += rows.size();
                    withMenu += (int) rows.values().stream().filter(info -> !info.empty()).count();
                    rows.clear();
                    return store.lease(JOB, holder, LEASE) ? null : "다른 서버가 작업을 가져갔어요";
                } catch (SQLException e) {
                    if (attempt >= 2) return "DB 저장 실패 (" + e.getClass().getSimpleName() + ")";
                    sleeper.sleep(3000);
                }
            }
        }
    }

    /** 서버 예약 작업·배치 공용. 다른 곳에서 이미 돌고 있으면 null. 키가 없으면 IllegalStateException. */
    public static Result runShared(int limit, boolean dryRun) throws SQLException, IOException, InterruptedException {
        var fetcher = PlaceFoodInfoService.tourApi(Database.settings().get("TOUR_API_KEY"));
        if (fetcher == null) throw new IllegalStateException(".env에 TOUR_API_KEY가 없어요.");
        Database.initialize();
        return new FoodInfoBackfill(new PlaceFoodInfoRepository(), fetcher, Clock.systemUTC(), Thread::sleep, 300).run(limit, dryRun);
    }
}
