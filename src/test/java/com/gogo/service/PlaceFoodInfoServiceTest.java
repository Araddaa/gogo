package com.gogo.service;

import static org.junit.jupiter.api.Assertions.*;

import com.gogo.service.PlaceFoodInfoService.FoodInfo;
import com.gogo.service.PlaceFoodInfoService.Target;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class PlaceFoodInfoServiceTest {
    static final Instant NOW = Instant.parse("2026-10-07T03:00:00Z");

    static final class MemoryStore implements PlaceFoodInfoService.Store {
        final Map<Long, Target> targets = new HashMap<>();
        final Map<Long, FoodInfo> rows = new HashMap<>();
        int saves;
        public Optional<Target> target(long id) { return Optional.ofNullable(targets.get(id)); }
        public Optional<FoodInfo> cached(long id) { return Optional.ofNullable(rows.get(id)); }
        public void save(long id, FoodInfo info) { rows.put(id, info); saves++; }
    }

    static JsonObject intro() {
        return JsonParser.parseString("{\"firstmenu\":\"닭매운탕\",\"treatmenu\":\"닭곰탕 / 닭무침<br>초계국수 등\",\"opentimefood\":\"11:00-22:30<br />준비시간 15:00-17:00\","
            + "\"restdatefood\":\"매주 일요일\",\"infocenterfood\":\"0507-1353-5445\",\"packing\":\"\",\"parkingfood\":\"불가\"}").getAsJsonObject();
    }

    @Test void fetchesOnceThenServesCache() throws Exception {
        var store = new MemoryStore(); store.targets.put(1L, new Target("KTO_TOURAPI", "4117837", "39"));
        var calls = new AtomicInteger();
        var service = new PlaceFoodInfoService(store, id -> { calls.incrementAndGet(); assertEquals("4117837", id); return intro(); }, Clock.fixed(NOW, ZoneOffset.UTC));
        FoodInfo info = service.lookup(1).orElseThrow();
        assertEquals("닭매운탕", info.firstMenu());
        assertEquals("닭곰탕 / 닭무침\n초계국수 등", info.treatMenu());
        assertEquals("11:00-22:30\n준비시간 15:00-17:00", info.openTime());
        assertNull(info.packing());
        assertEquals(info, service.lookup(1).orElseThrow());
        assertEquals(1, calls.get());
        assertEquals(1, store.saves);
    }

    @Test void skipsPlacesThatAreNotTourApiRestaurants() throws Exception {
        var store = new MemoryStore();
        store.targets.put(1L, new Target("KTO_TOURAPI", "126508", "12"));
        store.targets.put(2L, new Target("VISIT_BUSAN", "123", "39"));
        var service = new PlaceFoodInfoService(store, id -> fail("must not call the API"), Clock.fixed(NOW, ZoneOffset.UTC));
        assertTrue(service.lookup(1).isEmpty());
        assertTrue(service.lookup(2).isEmpty());
        assertTrue(service.lookup(3).isEmpty());
    }

    @Test void refreshesStaleRowsAndKeepsThemWhenTheApiFails() throws Exception {
        var store = new MemoryStore(); store.targets.put(1L, new Target("KTO_TOURAPI", "1", "39"));
        var old = new FoodInfo("옛 메뉴", null, null, null, null, null, null, null, NOW.minus(Duration.ofDays(31)));
        store.rows.put(1L, old);
        var calls = new AtomicInteger();
        var service = new PlaceFoodInfoService(store, id -> { calls.incrementAndGet(); throw new IOException("quota"); }, Clock.fixed(NOW, ZoneOffset.UTC));
        assertEquals(old, service.lookup(1).orElseThrow());
        assertEquals(old, service.lookup(1).orElseThrow());
        assertEquals(1, calls.get(), "after a failure the API is paused instead of being called on every open");
    }

    @Test void restaurantsWithoutDetailsAreCachedAsEmpty() throws Exception {
        var store = new MemoryStore(); store.targets.put(1L, new Target("KTO_TOURAPI", "1", "39"));
        var calls = new AtomicInteger();
        var service = new PlaceFoodInfoService(store, id -> { calls.incrementAndGet(); return new JsonObject(); }, Clock.fixed(NOW, ZoneOffset.UTC));
        assertTrue(service.lookup(1).orElseThrow().empty());
        service.lookup(1);
        assertEquals(1, calls.get());
    }

    @Test void readsTheFirstItemOrNothingFromTheResponse() throws Exception {
        var full = JsonParser.parseString("{\"response\":{\"header\":{\"resultCode\":\"0000\"},\"body\":{\"items\":{\"item\":[{\"firstmenu\":\"진미정식\"}]}}}}").getAsJsonObject();
        assertEquals("진미정식", PlaceFoodInfoService.item(full).get("firstmenu").getAsString());
        var none = JsonParser.parseString("{\"response\":{\"header\":{\"resultCode\":\"0000\"},\"body\":{\"items\":\"\"}}}").getAsJsonObject();
        assertEquals(0, PlaceFoodInfoService.item(none).size());
        var error = JsonParser.parseString("{\"response\":{\"header\":{\"resultCode\":\"22\"},\"body\":{}}}").getAsJsonObject();
        assertThrows(IOException.class, () -> PlaceFoodInfoService.item(error));
    }

    @Test void cleansMarkupAndLimitsLength() {
        var item = JsonParser.parseString("{\"a\":\"  <b>A&amp;B</b>  <br><br>  C  \",\"b\":\"   \",\"c\":\"" + "가".repeat(20) + "\"}").getAsJsonObject();
        assertEquals("A&B\nC", PlaceFoodInfoService.text(item, "a", 100));
        assertNull(PlaceFoodInfoService.text(item, "b", 100));
        assertEquals("가".repeat(9) + "…", PlaceFoodInfoService.text(item, "c", 10));
    }
}
