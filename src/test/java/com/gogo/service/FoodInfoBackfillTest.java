package com.gogo.service;

import static org.junit.jupiter.api.Assertions.*;

import com.gogo.repository.PlaceFoodInfoRepository.Pending;
import com.gogo.service.PlaceFoodInfoService.FoodInfo;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.sql.SQLException;
import java.sql.SQLTransientConnectionException;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class FoodInfoBackfillTest {
    // 2026-10-07 12:00 서울
    static final Instant NOW = Instant.parse("2026-10-07T03:00:00Z");

    static final class MemoryStore implements FoodInfoBackfill.Store {
        final List<Pending> places = new ArrayList<>();
        final Map<Long, FoodInfo> saved = new LinkedHashMap<>();
        long fetchedToday;
        Instant askedSince;
        String leaseHolder;
        int saveCalls, failSaves, leaseCalls;
        public List<Pending> pending(Instant staleBefore, int limit) { return places.stream().filter(p -> !saved.containsKey(p.placeId())).limit(limit).toList(); }
        public long pendingCount(Instant staleBefore) { return places.size() - saved.size(); }
        public long fetchedSince(Instant since) { askedSince = since; return fetchedToday + saved.size(); }
        public void saveAll(Map<Long, FoodInfo> rows) throws SQLException {
            saveCalls++;
            if (failSaves > 0) { failSaves--; throw new SQLTransientConnectionException("Communications link failure"); }
            saved.putAll(rows);
        }
        public boolean lease(String job, String holder, Duration ttl) {
            leaseCalls++;
            if (leaseHolder != null && !leaseHolder.equals(holder)) return false;
            leaseHolder = holder; return true;
        }
        public void release(String job, String holder) { if (holder.equals(leaseHolder)) leaseHolder = null; }
    }

    static MemoryStore store(int count) {
        var store = new MemoryStore();
        for (long i = 1; i <= count; i++) store.places.add(new Pending(i, String.valueOf(1000 + i)));
        return store;
    }

    static FoodInfoBackfill backfill(MemoryStore store, PlaceFoodInfoService.Fetcher fetcher, List<Long> sleeps) {
        return new FoodInfoBackfill(store, fetcher, Clock.fixed(NOW, ZoneOffset.UTC), sleeps::add, 300);
    }

    static JsonObject menu(String first) { var o = new JsonObject(); if (first != null) o.addProperty("firstmenu", first); return o; }

    @Test void neverFetchesMoreThan700PerSeoulDay() throws Exception {
        var store = store(1000);
        var calls = new AtomicInteger();
        var sleeps = new ArrayList<Long>();
        var result = backfill(store, id -> { calls.incrementAndGet(); return menu(id.endsWith("0") ? null : "국밥"); }, sleeps).run(5000, false);
        assertEquals(700, result.budget());
        assertEquals(700, calls.get());
        assertEquals(700, result.fetched());
        assertEquals(630, result.withMenu());
        assertEquals(699, sleeps.size(), "pauses between calls");
        assertEquals(35, store.saveCalls, "saved 20 at a time");
        assertEquals(Instant.parse("2026-10-06T15:00:00Z"), store.askedSince, "today starts at midnight in Seoul");
        assertNull(store.leaseHolder, "lease is released at the end");
        var again = backfill(store, id -> fail("budget is used up"), sleeps).run(700, false);
        assertEquals(0, again.budget());
        assertEquals("오늘 호출 예산을 다 썼어요", again.stopReason());
    }

    @Test void onDemandFetchesTodayCountAgainstTheBudget() throws Exception {
        var store = store(1000);
        store.fetchedToday = 650;
        var result = backfill(store, id -> menu("국밥"), new ArrayList<>()).run(700, false);
        assertEquals(50, result.budget());
        assertEquals(50, result.fetched());
    }

    @Test void respectsASmallerLimitAndDryRun() throws Exception {
        var store = store(10);
        var dry = backfill(store, id -> fail("dry run must not call the API"), new ArrayList<>()).run(700, true);
        assertEquals(10, dry.remainingBefore());
        assertEquals(0, dry.fetched());
        assertEquals(0, store.leaseCalls, "dry run does not take the lease");
        assertEquals(3, backfill(store, id -> menu("국밥"), new ArrayList<>()).run(3, false).fetched());
    }

    @Test void onlyOneServerRunsAtATime() throws Exception {
        var store = store(10);
        store.leaseHolder = "another-server";
        assertNull(backfill(store, id -> fail("must not run while another server holds the lease"), new ArrayList<>()).run(700, false));
        assertEquals("another-server", store.leaseHolder);
    }

    @Test void stopsImmediatelyWhenTheDailyQuotaIsExceededButKeepsWhatItGot() throws Exception {
        var store = store(10);
        var calls = new AtomicInteger();
        var result = backfill(store, id -> { if (calls.incrementAndGet() == 3) throw new PlaceFoodInfoService.QuotaException("limit"); return menu("국밥"); }, new ArrayList<>()).run(700, false);
        assertEquals(3, calls.get());
        assertEquals(2, result.fetched());
        assertEquals(2, store.saved.size());
        assertEquals("API 하루 호출 한도 초과", result.stopReason());
    }

    @Test void skipsSingleFailuresButStopsAfterThreeInARow() throws Exception {
        var store = store(10);
        var calls = new AtomicInteger();
        var result = backfill(store, id -> {
            int n = calls.incrementAndGet();
            if (n == 2 || n >= 4) throw new IOException("HTTP 500");
            return menu("국밥");
        }, new ArrayList<>()).run(700, false);
        assertEquals(6, calls.get());
        assertEquals(2, result.fetched());
        assertEquals(4, result.failed());
        assertTrue(result.stopReason().startsWith("연속 3번 실패"));
    }

    @Test void retriesADroppedDatabaseConnectionOnce() throws Exception {
        var store = store(25);
        store.failSaves = 1;
        var sleeps = new ArrayList<Long>();
        var result = backfill(store, id -> menu("국밥"), sleeps).run(700, false);
        assertEquals(25, result.fetched());
        assertNull(result.stopReason());
        assertTrue(sleeps.contains(3000L));
    }

    @Test void stopsWhenTheDatabaseStaysDown() throws Exception {
        var store = store(50);
        store.failSaves = 100;
        var calls = new AtomicInteger();
        var result = backfill(store, id -> { calls.incrementAndGet(); return menu("국밥"); }, new ArrayList<>()).run(700, false);
        assertEquals(20, calls.get(), "stops after the first batch cannot be saved");
        assertEquals(0, result.fetched());
        assertTrue(result.stopReason().startsWith("DB 저장 실패"));
        assertNull(store.leaseHolder);
    }
}
