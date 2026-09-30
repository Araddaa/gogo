package com.gogo.ai;

import com.gogo.config.Database;
import com.gogo.service.TravelRules;
import com.gogo.model.*;
import com.google.gson.*;
import java.util.*;
import java.util.concurrent.Semaphore;
import java.util.function.Supplier;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/** The model proposes names; only eligible database records can become recommendations. */
public final class TarotSlmService {
    public record Outcome(List<String> themes, Long regionId, List<Long> primaryPlaceIds,
                          Map<Long, String> reasons, Map<String, Object> metadata) {}
    private static final Semaphore INFERENCE = new Semaphore(1);
    private static final Logger LOG = Logger.getLogger(TarotSlmService.class.getName());
    private static final Pattern UNVERIFIED = Pattern.compile("영업|운영시간|입장료|무료|주차|반려동물|도보\\s*\\d|분\\s*거리|원[에으]|사고[가를]|죽[음을]|불행|반드시|무조건|예언");
    private final Supplier<Map<String, String>> settings;
    private final TarotSlmClient.Gateway injected;
    public TarotSlmService() { this(() -> { try { return Database.settings(); } catch (Exception e) { return Map.of(); } }, null); }
    public TarotSlmService(Supplier<Map<String, String>> settings, TarotSlmClient.Gateway gateway) { this.settings = settings; injected = gateway; }

    public static List<Map<String, Object>> snapshot(TarotReading reading) {
        List<Map<String, Object>> cards = new ArrayList<>();
        for (TarotReading.Slot slot : reading.getSlots()) {
            TarotCard card = slot.getCard(); boolean reversed = slot.isReversed();
            cards.add(Map.of("cardId", card.getId(), "name", card.getName(), "position", slot.getTitle(),
                    "reversed", reversed, "keyword", slot.getKeyword(), "meaning", reversed ? card.getTravelDown() : card.getTravelUp(),
                    "themes", reversed ? card.getThemesDown() : card.getThemesUp()));
        }
        return List.copyOf(cards);
    }
    public Outcome propose(List<Map<String, Object>> cards, JsonObject condition, Map<String, Integer> preference,
                           List<Place> eligible, List<String> fallbackThemes, Long requestedRegion) {
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("promptVersion", TarotSlmPrompts.VERSION); metadata.put("modelVersion", "none");
        metadata.put("cardReadings", cards.stream().map(c -> Map.of("cardId", c.get("cardId"), "position", c.get("position"),
                "reversed", c.get("reversed"), "text", c.get("meaning"))).toList());
        metadata.put("overallReading", String.join(" ", cards.stream().map(c -> c.get("meaning").toString()).toList()));
        Map<String, String> config = settings.get();
        if (!Boolean.parseBoolean(config.getOrDefault("GOGO_SLM_ENABLED", "false"))) return fallback(metadata, "DISABLED", fallbackThemes, requestedRegion);
        if (eligible.isEmpty()) return fallback(metadata, "NO_CANDIDATES", fallbackThemes, requestedRegion);
        if (!INFERENCE.tryAcquire()) return fallback(metadata, "BUSY", fallbackThemes, requestedRegion);
        long started = System.nanoTime();
        try {
            String model = config.getOrDefault("GOGO_SLM_MODEL", "gogo-tarot"); metadata.put("modelVersion", model);
            long timeout = Math.max(1, Math.min(30000, Long.parseLong(config.getOrDefault("GOGO_SLM_TIMEOUT_MS", "30000"))));
            long deadline = started + timeout * 1_000_000;
            var gateway = injected != null ? injected : TarotSlmClient.gateway(config.getOrDefault("GOGO_SLM_ENDPOINT", "http://127.0.0.1:8081/v1/chat/completions"), model);
            JsonObject input = new JsonObject(); input.add("cards", gson(cards)); input.add("tripCondition", condition.deepCopy());
            input.add("preferences", gson(preference)); input.add("allowedThemes", gson(TravelRules.THEMES));
            input.add("allowedRegions", gson(eligible.stream().map(p -> Map.of("provinceName", p.provinceName(), "regionName", p.regionName())).distinct().toList()));
            JsonObject proposal = gateway.complete(TarotSlmPrompts.PROPOSE, input, deadline);
            if (System.nanoTime() >= deadline) throw new java.util.concurrent.TimeoutException();
            if(proposal.has("places")&&proposal.get("places").isJsonArray())metadata.put("proposedCount",proposal.getAsJsonArray("places").size());
            List<Map<String, Object>> readings = readings(proposal, cards);
            String overall = text(proposal, "overallReading", 240);
            List<String> themes = new ArrayList<>();
            for (JsonElement theme : proposal.getAsJsonArray("themes")) themes.add(theme.getAsString());
            if (themes.size() != 2 || new HashSet<>(themes).size() != 2 || !TravelRules.THEMES.containsAll(themes)) throw new IllegalArgumentException();
            JsonObject area = proposal.getAsJsonObject("region");
            String province = normalized(text(area, "provinceName", 40)), district = normalized(text(area, "regionName", 80));
            List<Place> matchingArea = eligible.stream().filter(p -> normalized(p.provinceName()).equals(province)
                    && normalized(p.regionName()).equals(district) && (requestedRegion == null || requestedRegion == p.regionId())).toList();
            List<Long> regions = matchingArea.stream().map(Place::regionId).distinct().toList();
            if (regions.size() != 1) return fallback(metadata, "INVALID_REGION", fallbackThemes, requestedRegion);
            List<Place> pool = matchingArea.stream().filter(p -> p.themes().stream().anyMatch(themes::contains)).toList();
            if (pool.isEmpty()) return fallback(metadata, "NO_THEME_MATCH", fallbackThemes, requestedRegion);
            JsonArray suggestions = proposal.getAsJsonArray("places");
            if (suggestions == null || suggestions.size() > 3) throw new IllegalArgumentException();
            List<Place> primary = new ArrayList<>(); int resolved = 0;
            for (JsonElement suggestion : suggestions) {
                String name = normalized(text(suggestion.getAsJsonObject(), "name", 200));
                // Check ambiguity against every eligible record in the area, not just theme matches.
                var matches = matchingArea.stream().filter(p -> normalized(p.name()).equals(name)).toList();
                if (matches.size() == 1 && pool.contains(matches.get(0)) && !primary.contains(matches.get(0))) { primary.add(matches.get(0)); resolved++; }
            }
            Map<Long, String> reasons = new LinkedHashMap<>(); boolean reasonsFallback = false;
            if (!primary.isEmpty()) {
                JsonObject grounds = new JsonObject(); grounds.add("cards", gson(cards));
                grounds.add("places", gson(primary.stream().map(p -> Map.of("placeId", p.placeId(), "name", p.name(), "address", Objects.toString(p.address(), ""), "themes", p.themes())).toList()));
                try { reasons = groundedReasons(gateway.complete(TarotSlmPrompts.REASONS, grounds, deadline), primary, cards); }
                catch (Exception e) {
                    if(e instanceof java.util.concurrent.TimeoutException||e instanceof java.net.http.HttpTimeoutException||e instanceof InterruptedException)throw e;
                    reasonsFallback = true;
                }
            }
            if(System.nanoTime()>=deadline)throw new java.util.concurrent.TimeoutException();
            metadata.put("cardReadings", readings); metadata.put("overallReading", overall);
            metadata.put("recommendedRegion", Map.of("regionId", regions.get(0), "provinceName", matchingArea.get(0).provinceName(), "regionName", matchingArea.get(0).regionName()));
            metadata.put("generationMode", primary.size() == 3 && reasons.size() == 3 ? "MODEL" : "MIXED");
            metadata.put("fallback", primary.size() < 3 || reasonsFallback || reasons.size() < primary.size());
            metadata.put("fallbackReason", primary.size() < 3 ? "INSUFFICIENT_VALID_PLACES" : reasons.size() < primary.size() ? "REASONS_UNAVAILABLE" : "NONE");
            metadata.put("proposedCount", suggestions.size()); metadata.put("resolvedCount", resolved);
            metadata.put("primaryPlaceIds", primary.stream().map(Place::placeId).toList());
            return new Outcome(List.copyOf(themes), regions.get(0), primary.stream().map(Place::placeId).toList(), reasons, metadata);
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            String reason = e instanceof java.util.concurrent.TimeoutException || e instanceof java.net.http.HttpTimeoutException ? "TIMEOUT" : "MODEL_UNAVAILABLE_OR_INVALID";
            return fallback(metadata, reason, fallbackThemes, requestedRegion);
        } finally {
            metadata.put("latencyMs", (System.nanoTime() - started) / 1_000_000);
            LOG.info("tarot_slm latencyMs=" + metadata.get("latencyMs") + " mode=" + metadata.get("generationMode")
                    + " fallback=" + metadata.get("fallbackReason") + " resolved=" + metadata.getOrDefault("resolvedCount", 0));
            INFERENCE.release();
        }
    }
    private static List<Map<String, Object>> readings(JsonObject proposal, List<Map<String, Object>> cards) {
        JsonArray rows = proposal.getAsJsonArray("cardReadings");
        if (rows == null || rows.size() != 3) throw new IllegalArgumentException();
        List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            JsonObject row = rows.get(i).getAsJsonObject(); Map<String, Object> card = cards.get(i);
            if (!card.get("cardId").equals(text(row, "cardId", 8)) || !card.get("position").equals(text(row, "position", 30))
                    || !row.get("reversed").isJsonPrimitive() || !row.getAsJsonPrimitive("reversed").isBoolean()
                    || !card.get("reversed").equals(row.get("reversed").getAsBoolean())) throw new IllegalArgumentException();
            out.add(Map.of("cardId", card.get("cardId"), "position", card.get("position"), "reversed", card.get("reversed"), "text", text(row, "text", 120)));
        }
        return List.copyOf(out);
    }
    static Map<Long, String> groundedReasons(JsonObject response, List<Place> places, List<Map<String, Object>> cards) {
        Map<Long, String> out = new LinkedHashMap<>(); JsonArray rows = response.getAsJsonArray("reasons");
        if (rows == null || rows.size() > 3) throw new IllegalArgumentException();
        for (JsonElement value : rows) {
            JsonObject row = value.getAsJsonObject(); long id = row.get("placeId").getAsBigDecimal().longValueExact();
            String theme = text(row, "theme", 20), cardId = text(row, "cardId", 8);
            var place = places.stream().filter(p -> p.placeId() == id && p.themes().contains(theme)).findFirst();
            var card = cards.stream().filter(c -> c.get("cardId").equals(cardId) && ((List<?>) c.get("themes")).contains(theme)).findFirst();
            if (place.isPresent() && card.isPresent() && TravelRules.LABELS.containsKey(theme))
                out.putIfAbsent(id, card.get().get("name") + "의 ‘" + card.get().get("keyword") + "’와 " + TravelRules.LABELS.get(theme) + " 테마가 이어지는 여행 제안이에요.");
        }
        return out;
    }
    private static Outcome fallback(Map<String, Object> metadata, String reason, List<String> themes, Long region) {
        metadata.put("generationMode", "RULES"); metadata.put("fallback", true); metadata.put("fallbackReason", reason);
        metadata.put("primaryPlaceIds", List.of()); metadata.putIfAbsent("proposedCount", 0); metadata.putIfAbsent("resolvedCount", 0);
        return new Outcome(themes, region, List.of(), Map.of(), metadata);
    }
    private static String text(JsonObject object, String key, int max) {
        JsonElement value = object.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) throw new IllegalArgumentException();
        String text = value.getAsString().strip();
        if (text.isEmpty() || text.length() > max || UNVERIFIED.matcher(text).find() || text.chars().anyMatch(c -> c < 32)) throw new IllegalArgumentException();
        return text;
    }
    static String normalized(String value) { return value.replaceAll("[\\s\\p{Z}]+", ""); }
    private static JsonElement gson(Object value) { return com.gogo.config.Json.GSON.toJsonTree(value); }
}
