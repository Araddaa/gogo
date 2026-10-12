package com.gogo.service;

import com.gogo.config.ApiException;
import com.gogo.config.Json;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * 여행 슬롯. 릴 결과는 브라우저가 고르지 않고 서버가 정한다.
 * 같은 릴 안의 칸은 원래 같이 나오지 않고, 릴과 릴 사이의 상극만 걸러 낸다.
 * 히든 릴은 네 칸을 한 번에 멈출 때만, 잠기지 않은 릴 하나에만 등장한다.
 */
public final class SlotMachine {
    public static final String SESSION = "slotSpin";
    /** 한 번에 멈추기에서 조커가 끼어들 확률. 하나씩 멈추면 0. */
    static final double WILD_CHANCE = 0.07;
    public static final List<String> REELS = List.of("trip", "party", "mood", "region");
    private static final List<String> FILL = List.of("trip", "region", "mood", "party");
    private static final Map<String, String> REEL_NAMES = Map.of(
            "trip", "거리/시간",
            "party", "동행/예산",
            "mood", "목적/무드",
            "region", "지역");
    /** 키 칸이 나오면 값 칸은 같이 뽑지 않는다. 반대 방향도 같이 검사한다. */
    private static final Map<String, Set<String>> CLASH = Map.of(
            "NEAR", Set.of("50"),
            "KTX", Set.of("50"),
            "FLIGHT", Set.of("11", "41"),
            "STAY", Set.of("RUSH"));

    private static final Map<String, List<Face>> FACES = new LinkedHashMap<>();

    static {
        FACES.put("trip", List.of(
                face("trip", "NEAR", "1시간 내 근교", null, List.of()),
                face("trip", "KTX", "KTX 타고 훌쩍", null, List.of()),
                face("trip", "FLIGHT", "비행기 타고 바다 건너", null, List.of()),
                face("trip", "STAY", "방구석 호캉스", null, List.of())));
        FACES.put("party", List.of(
                face("party", "SOLO", "혼자서 가성비", null, List.of()),
                face("party", "DUO", "둘이서 감성 충만", null, List.of()),
                face("party", "GROUP", "여럿이 왁자지껄", null, List.of()),
                face("party", "FLEX", "통장 털어 플렉스", null, List.of())));
        FACES.put("mood", List.of(
                face("mood", "CHILL", "자연 속 멍때리기", null, List.of("NATURE", "RELAX")),
                face("mood", "CITY", "도심 속 핫플 탐험", null, List.of("CITY", "CAFE")),
                face("mood", "FOOD", "로컬 노포 식도락", null, List.of("FOOD")),
                face("mood", "RUSH", "아드레날린 액티비티", null, List.of("ACTIVITY"))));
        FACES.put("region", List.of(
                face("region", "11", "서울", "11", List.of()),
                face("region", "26", "부산", "26", List.of()),
                face("region", "28", "인천", "28", List.of()),
                face("region", "41", "경기", "41", List.of()),
                face("region", "46", "전남", "46", List.of()),
                face("region", "47", "경북", "47", List.of()),
                face("region", "50", "제주", "50", List.of()),
                face("region", "51", "강원", "51", List.of())));
    }

    public record Face(String id, String reel, String label, String provinceCode, List<String> themes) {
        public boolean wild() { return id.startsWith("WILD"); }
    }

    public record Outcome(Face trip, Face party, Face mood, Face region, boolean jackpot, String title, String blurb, List<String> hashtags) {
        public boolean wildcard() { return trip.wild() || party.wild() || mood.wild() || region.wild(); }
        public List<String> themes() { return mood.wild() ? List.of() : mood.themes(); }
        /** 지역 릴이 조커면 그 칸은 여행지를 좁히지 않는다. */
        public String provinceCode() { return region.wild() ? null : region.provinceCode(); }
    }

    public record Spin(String token, Outcome outcome, long expiresAt) {
        public Map<String, Object> payload() {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("token", token);
            out.put("jackpot", outcome.jackpot());
            out.put("wildcard", outcome.wildcard());
            out.put("title", outcome.title());
            out.put("blurb", outcome.blurb());
            out.put("hashtags", outcome.hashtags());
            List<Map<String, String>> faces = new ArrayList<>();
            for (Face face : List.of(outcome.trip(), outcome.party(), outcome.mood(), outcome.region())) {
                faces.add(Map.of("reel", face.reel(), "id", face.id(), "label", face.label()));
            }
            out.put("faces", faces);
            return out;
        }
    }

    private SlotMachine() {}

    public static List<Map<String, Object>> catalog() {
        List<Map<String, Object>> reels = new ArrayList<>();
        for (String reel : REELS) {
            Map<String, Object> one = new LinkedHashMap<>();
            one.put("id", reel);
            one.put("name", REEL_NAMES.get(reel));
            one.put("faces", FACES.get(reel).stream().map(face -> Map.of("id", face.id(), "label", face.label())).toList());
            reels.add(one);
        }
        return reels;
    }

    public static Spin spin(JsonObject body, Random random) {
        if (!body.has("stopAll") || !body.get("stopAll").isJsonPrimitive() || !body.get("stopAll").getAsJsonPrimitive().isBoolean())
            throw new ApiException(400, "멈추는 방식을 확인해 주세요.");
        Map<String, String> locks = new LinkedHashMap<>();
        JsonObject raw = Json.object(body, "locks");
        for (String reel : REELS) {
            if (!raw.has(reel) || raw.get(reel).isJsonNull()) continue;
            String id = Json.string(raw, reel, "");
            if (!id.isEmpty()) locks.put(reel, id);
        }
        return spin(locks, body.get("stopAll").getAsBoolean(), random);
    }

    public static Spin spin(Map<String, String> locks, boolean stopAll, Random random) {
        if (locks.size() > REELS.size()) throw new ApiException(400, "고정한 칸을 확인해 주세요.");
        Map<String, Face> chosen = new LinkedHashMap<>();
        for (String reel : REELS) {
            String id = locks.get(reel);
            if (id == null) continue;
            Face locked = find(reel, id);
            if (locked == null) throw new ApiException(400, "고정한 칸을 확인해 주세요.");
            if (clashes(locked, chosen)) throw new ApiException(400, "고정한 조건끼리는 같이 갈 수 없어요. 자물쇠를 하나 풀어 주세요.");
            chosen.put(reel, locked);
        }
        if (chosen.size() == REELS.size()) throw new ApiException(400, "모든 칸이 잠겨 있어요. 자물쇠를 하나 풀어 주세요.");
        List<String> open = REELS.stream().filter(reel -> !chosen.containsKey(reel)).toList();
        String jokerReel = null;
        if (stopAll && random.nextDouble() < WILD_CHANCE) jokerReel = open.get(random.nextInt(open.size()));
        for (String reel : FILL) {
            if (chosen.containsKey(reel)) continue;
            if (reel.equals(jokerReel)) {
                chosen.put(reel, wild(reel, random));
                continue;
            }
            List<Face> options = FACES.get(reel).stream().filter(face -> !clashes(face, chosen)).toList();
            if (options.isEmpty()) throw new ApiException(400, "이 조합으로는 떠날 수 없어요. 자물쇠를 풀어 주세요.");
            chosen.put(reel, options.get(random.nextInt(options.size())));
        }
        Outcome outcome = describe(chosen.get("trip"), chosen.get("party"), chosen.get("mood"), chosen.get("region"));
        return new Spin(UUID.randomUUID().toString(), outcome, System.currentTimeMillis() + 1_800_000L);
    }

    private static Outcome describe(Face trip, Face party, Face mood, Face region) {
        boolean jackpot = jackpot(trip, party, mood, region);
        boolean wildcard = trip.wild() || party.wild() || mood.wild() || region.wild();
        String title = jackpot ? "최고의 궁합" : wildcard ? "히든 릴" : "오늘의 여행 티켓";
        List<String> tags = new ArrayList<>();
        for (Face face : List.of(trip, party, mood, region)) tags.add("#" + face.label().replace(" ", ""));
        if (jackpot) tags.add("#잭팟");
        if (wildcard) tags.add("#히든릴");
        return new Outcome(trip, party, mood, region, jackpot, title, blurb(trip, party, mood, region), List.copyOf(tags));
    }

    private static boolean jackpot(Face trip, Face party, Face mood, Face region) {
        if (trip.wild() || party.wild() || mood.wild() || region.wild()) return false;
        String key = trip.id() + "|" + party.id() + "|" + mood.id();
        if (key.equals("KTX|SOLO|FOOD")) return true;
        if (key.equals("FLIGHT|DUO|CHILL") && "50".equals(region.id())) return true;
        if (key.equals("STAY|DUO|CITY")) return true;
        if (key.equals("NEAR|GROUP|RUSH")) return true;
        return key.equals("KTX|FLEX|CHILL") && "51".equals(region.id());
    }

    private static String blurb(Face trip, Face party, Face mood, Face region) {
        if (trip.wild() || party.wild() || mood.wild() || region.wild())
            return "히든 릴이 끼어든 여행이에요. " + trip.label() + " · " + party.label() + " · " + mood.label() + " · " + region.label() + ".";
        String place = region.label();
        String exact = trip.id() + "|" + party.id() + "|" + mood.id() + "|" + region.id();
        if (exact.equals("FLIGHT|DUO|CHILL|50")) return "둘이서 비행기로 건너는 제주. 바람만 듣고 멍때리는 하루예요.";
        if (exact.equals("KTX|FLEX|CHILL|51")) return "강원행 KTX. 통장을 살짝 열고, 숲에서 멍때리는 플렉스예요.";
        String key = trip.id() + "|" + party.id() + "|" + mood.id();
        if (key.equals("KTX|SOLO|FOOD")) return place + "행 KTX 창가 자리. 혼자, 가성비로, 골목 노포에서 오늘을 끝내는 여행이에요.";
        if (key.equals("STAY|DUO|CITY")) return place + " 호텔 창밖으로 보는 도심. 둘만의 감성 호캉스예요.";
        if (key.equals("NEAR|GROUP|RUSH")) return place + "까지 한 시간이면 충분해요. 여럿이 소리 지르며 노는 액티비티 한 판.";
        return place + " · " + trip.label() + " · " + party.label() + " · " + mood.label() + ".";
    }

    private static Face find(String reel, String id) {
        if (!FACES.containsKey(reel)) return null;
        if ("WILD_GO".equals(id)) return new Face("WILD_GO", reel, "무조건 떠나!", null, List.of());
        if ("WILD_CHEF".equals(id)) return new Face("WILD_CHEF", reel, "사장님 마음대로", null, List.of());
        return FACES.get(reel).stream().filter(face -> face.id().equals(id)).findFirst().orElse(null);
    }

    private static Face wild(String reel, Random random) {
        return random.nextBoolean() ? find(reel, "WILD_GO") : find(reel, "WILD_CHEF");
    }

    private static boolean clashes(Face candidate, Map<String, Face> chosen) {
        if (candidate.wild()) return false;
        for (Face other : chosen.values()) {
            if (other.wild()) continue;
            if (blocked(candidate.id(), other.id()) || blocked(other.id(), candidate.id())) return true;
        }
        return false;
    }

    private static boolean blocked(String left, String right) {
        Set<String> set = CLASH.get(left);
        return set != null && set.contains(right);
    }

    private static Face face(String reel, String id, String label, String provinceCode, List<String> themes) {
        return new Face(id, reel, label, provinceCode, themes);
    }
}
