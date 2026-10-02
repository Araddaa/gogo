package com.gogo.service;

import com.gogo.model.*;
import com.google.gson.*;
import java.util.*;

/** 다트 여행 지도의 규칙. 조준점에 서버가 손 떨림을 더하고, 꽂힌 곳을 판정해 티켓과 여권 도장을 만든다. */
public final class DartGame {
    /** 손 떨림 표준편차 (SVG 단위, 지도 가로 1000 기준). 조준을 정확히 해도 이만큼은 흩어진다. */
    static final double HAND_SHAKE = 7;
    /** 꽂힌 지점 기준 추천 반경(km). 대중교통은 10km부터, 자차·렌터카·상관없음은 처음부터 20km. 0건이면 20km까지만 넓힌다. */
    public static final int NEAR_RADIUS_KM = 10, MAX_RADIUS_KM = 20;
    private final DartBoard board;

    public DartGame(DartBoard board) { this.board = board; }

    /** 여행 조건(지역 선택·제외 지역)을 통과하는 시·도 코드. */
    public static Set<String> allowedProvinces(JsonObject condition) {
        String only = condition == null || !condition.has("provinceCode") ? "" : condition.get("provinceCode").getAsString();
        Set<String> excluded = new HashSet<>();
        if (condition != null && condition.has("excludedProvinceCodes")) for (JsonElement e : condition.getAsJsonArray("excludedProvinceCodes")) excluded.add(e.getAsString());
        Set<String> allowed = new LinkedHashSet<>();
        for (var area : NationalAreas.ALL) if ((only.isEmpty() || only.equals(area.code())) && !excluded.contains(area.code())) allowed.add(area.code());
        return allowed;
    }

    /** 조준한 지점으로 한 발. lucky면 조준 없이 허용된 육지 아무 곳에나 꽂힌다. */
    public DartTicket throwDart(DartRound round, DartPassport passport, double aimX, double aimY, boolean lucky, Set<String> allowed, Random random) {
        return throwDart(round, passport, aimX, aimY, lucky, allowed, random, 1);
    }

    /**
     * zoom은 고른 시·도를 지도 칸에 확대했을 때의 배율. 손 떨림은 화면에서 비슷한 크기가 되도록 그 배율로 나눈다.
     * 전국 지도는 1이라 예전과 같다.
     */
    public DartTicket throwDart(DartRound round, DartPassport passport, double aimX, double aimY, boolean lucky, Set<String> allowed, Random random, double zoom) {
        if (round.isFinished()) throw new IllegalStateException("No darts left");
        DartBoard.Hit hit;
        if (lucky) {
            hit = board.randomLand(allowed, random).orElse(null);
            if (hit == null) throw new IllegalArgumentException("여행 조건에 맞는 지역이 없어요. 여행 조건을 바꿔주세요.");
        } else {
            if (!Double.isFinite(aimX) || !Double.isFinite(aimY) || aimX < 0 || aimY < 0 || aimX > board.getWidth() || aimY > board.getHeight())
                throw new IllegalArgumentException("지도 안쪽을 조준해 주세요.");
            double shake = HAND_SHAKE / Math.max(1, zoom);
            double x = clamp(aimX + random.nextGaussian() * shake, 0, board.getWidth());
            double y = clamp(aimY + random.nextGaussian() * shake, 0, board.getHeight());
            hit = board.locate(x, y);
        }
        DartTicket ticket = ticket(round.nextNumber(), hit, allowed);
        round.add(ticket);
        passport.stamp(ticket);
        return ticket;
    }

    static DartTicket ticket(int number, DartBoard.Hit hit, Set<String> allowed) {
        double x = Math.round(hit.x() * 10) / 10.0, y = Math.round(hit.y() * 10) / 10.0;
        if (hit.kind() == DartBoard.Kind.LAND) {
            var d = hit.district();
            if (!allowed.contains(d.getProvinceCode()))
                return new DartTicket(number, false, d.getCode(), d.getLabel(), d.getProvinceCode(), d.getProvinceName(), "조건 밖",
                    d.getLabel() + "은(는) 이번 여행 조건에서 뺀 지역이라 티켓이 나오지 않았어요.", x, y, hit.latitude(), hit.longitude());
            return new DartTicket(number, true, d.getCode(), d.getLabel(), d.getProvinceCode(), d.getProvinceName(), null,
                d.getLabel() + "에 콕! " + number + "번 여행 티켓을 발급했어요.", x, y, hit.latitude(), hit.longitude());
        }
        if (hit.kind() == DartBoard.Kind.FOREIGN) {
            boolean north = "PRK".equals(hit.country());
            return new DartTicket(number, false, null, null, null, null, north ? "휴전선 너머" : "국경 너머",
                north ? "휴전선 너머에 꽂혔어요. 이번 여행은 남쪽에서 찾아봐요." : "국경 너머에 꽂혔어요. 여권 대신 다트 여권으로 국내를 노려봐요.",
                x, y, hit.latitude(), hit.longitude());
        }
        return new DartTicket(number, false, null, null, null, null, "바다", "바다 위에 떨어졌어요. 이 다트는 파도를 따라 떠났어요.", x, y, hit.latitude(), hit.longitude());
    }

    /** 여행 조건의 이동 수단으로 정한 첫 추천 반경. 이동 수단을 고르지 않았으면 루트 플래너 기본값과 같이 대중교통으로 본다. */
    public static int startRadiusKm(JsonObject condition) {
        String transport = condition == null || !condition.has("transportCode") ? "PUBLIC" : condition.get("transportCode").getAsString();
        return "PUBLIC".equals(transport) ? NEAR_RADIUS_KM : MAX_RADIUS_KM;
    }

    /** 이 반경에서 0건이었을 때 더 넓혀 볼 수 있는지. */
    public static boolean canWiden(int radiusKm) { return radiusKm < MAX_RADIUS_KM; }

    /** 고른 티켓을 이동 수단에 맞는 첫 반경으로 추천 요청 본문으로 바꾼다. */
    public static JsonObject recommendationBody(DartTicket ticket, JsonObject condition) {
        return recommendationBody(ticket, condition, startRadiusKm(condition));
    }

    /** 고른 티켓을 기존 추천 API와 같은 요청 본문으로 바꾼다. 꽂힌 지점에서 radiusKm 안의 여행지만 추천한다. */
    public static JsonObject recommendationBody(DartTicket ticket, JsonObject condition, int radiusKm) {
        if (radiusKm != NEAR_RADIUS_KM && radiusKm != MAX_RADIUS_KM) throw new IllegalArgumentException("반경은 10km 또는 20km예요.");
        JsonObject payload = new JsonObject();
        payload.addProperty("mode", "PROVINCE");
        payload.addProperty("provinceCode", ticket.getProvinceCode());
        payload.addProperty("landing", ticket.getLabel());
        payload.addProperty("latitude", ticket.getLatitude());   // 꽂힌 지점 근처를 먼저 추천한다
        payload.addProperty("longitude", ticket.getLongitude());
        payload.addProperty("radiusKm", radiusKm);
        JsonObject body = new JsonObject();
        body.addProperty("gameType", "DART");
        body.add("gamePayload", payload);
        body.add("tripCondition", condition == null ? new JsonObject() : condition.deepCopy());
        return body;
    }

    private static double clamp(double v, double min, double max) { return Math.max(min, Math.min(max, v)); }
}