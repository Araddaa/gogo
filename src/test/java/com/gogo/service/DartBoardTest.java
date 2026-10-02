package com.gogo.service;

import com.gogo.model.*;
import com.google.gson.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class DartBoardTest {
    private final DartBoard board = DartBoard.get();

    private DartBoard.Hit at(double lat, double lng) {
        double[] p = board.project(lat, lng);
        return board.locate(p[0], p[1]);
    }

    @Test void realBoundariesResolveLandmarksToTheRightDistrictAndProvince() {
        Object[][] landmarks = {
            {37.5796, 126.9770, "11", "서울 종로구"}, {37.7519, 128.8761, "51", "강릉시"}, {35.1587, 129.1604, "26", "부산 해운대구"},
            {36.4800, 127.2890, "36", "세종시"}, {35.8242, 127.1480, "52", "전주시 완산구"}, {34.8118, 126.3922, "46", "목포시"},
            {33.4996, 126.5312, "50", "제주시"}, {33.2541, 126.5601, "50", "서귀포시"}, {38.3806, 128.4679, "51", "강원 고성군"}, {34.9730, 128.3225, "48", "경남 고성군"},
        };
        for (Object[] m : landmarks) {
            var hit = at((double) m[0], (double) m[1]);
            assertEquals(DartBoard.Kind.LAND, hit.kind(), (String) m[3]);
            assertEquals(m[2], hit.district().getProvinceCode(), (String) m[3]);
            assertEquals(m[3], hit.district().getLabel());
            assertEquals((double) m[0], hit.latitude(), .01);
            assertEquals((double) m[1], hit.longitude(), .01);
        }
    }

    @Test void seaAndNeighbouringCountriesAreNotDestinations() {
        assertEquals(DartBoard.Kind.SEA, at(36.5, 130.2).kind());
        assertEquals(DartBoard.Kind.SEA, at(35.0, 125.6).kind());
        var pyongyang = at(39.0392, 125.7625);
        assertTrue(pyongyang.kind() == DartBoard.Kind.FOREIGN || pyongyang.kind() == DartBoard.Kind.SEA); // 지도 위쪽 가장자리 근처
        var north = at(38.9, 127.5);
        assertEquals(DartBoard.Kind.FOREIGN, north.kind()); assertEquals("PRK", north.country());
        var tsushima = at(34.4, 129.33);
        assertEquals(DartBoard.Kind.FOREIGN, tsushima.kind()); assertEquals("JPN", tsushima.country());
    }

    @Test void ulleungAndDokdoAreDrawnInAnInsetButReportRealCoordinates() {
        var dokdo = at(37.24024, 131.86992); // 독도 동도 안쪽
        assertEquals(DartBoard.Kind.LAND, dokdo.kind());
        assertEquals("울릉군", dokdo.district().getName());
        assertEquals(37.2402, dokdo.latitude(), .01);
        assertEquals(131.8699, dokdo.longitude(), .01);
        assertEquals("울릉군", at(37.50275, 130.86111).district().getName());
        double[] inset = board.getInset();
        double[] p = board.project(37.24024, 131.86992);
        assertTrue(p[0] > inset[0] && p[0] < inset[0] + inset[2] && p[1] > inset[1] && p[1] < inset[1] + inset[3]);
        assertTrue(p[0] < board.getWidth(), "the inset stays on the board");
    }

    @Test void everyTravelProvinceIsOnTheBoardAndPathsAreCompact() {
        Set<String> provinces = new HashSet<>();
        int bytes = 0;
        for (var d : board.getDistricts()) {
            provinces.add(d.getProvinceCode());
            assertTrue(d.getPath().matches("(M-?\\d+ -?\\d+l(-?\\d+ -?\\d+( -?\\d+ -?\\d+)*)?z)+"), d.getName());
            bytes += d.getPath().length();
        }
        assertEquals(255, board.getDistricts().size());
        assertEquals(NationalAreas.ALL.size(), provinces.size());
        assertTrue(bytes < 220_000, "inline SVG stays small: " + bytes);
    }

    @Test void selectedProvinceFillsTheBoardAndRemoteIslandsStayOut() {
        assertNull(board.focus(null));
        assertNull(board.focus(""));
        var seoul = board.focus("11");
        assertNotNull(seoul);
        assertTrue(seoul.scale() > 4, "서울은 전국 지도보다 훨씬 크게: " + seoul.scale());
        double[] jongno = board.project(37.5796, 126.9770);
        double jx = seoul.translateX() + seoul.scale() * (jongno[0] - seoul.originX());
        double jy = seoul.translateY() + seoul.scale() * (jongno[1] - seoul.originY());
        assertTrue(jx > 40 && jx < board.getWidth() - 40 && jy > 40 && jy < board.getHeight() - 40, "종로가 확대된 지도 안에 있다");
        double[] haeundae = board.project(35.1587, 129.1604);
        double hx = seoul.translateX() + seoul.scale() * (haeundae[0] - seoul.originX());
        assertTrue(hx < 0 || hx > board.getWidth(), "서울을 확대하면 해운대는 화면 밖이다");

        var gyeongbuk = board.focus("47");
        double[] dokdo = board.project(37.24024, 131.86992);
        double dx = gyeongbuk.translateX() + gyeongbuk.scale() * (dokdo[0] - gyeongbuk.originX());
        double dy = gyeongbuk.translateY() + gyeongbuk.scale() * (dokdo[1] - gyeongbuk.originY());
        assertTrue(dx < 0 || dx > board.getWidth() || dy < 0 || dy > board.getHeight(), "인셋 독도는 경북 본토 확대에 넣지 않는다");

        var game = new DartGame(board);
        var landed = game.throwDart(new DartRound(), new DartPassport(), jongno[0], jongno[1], false, Set.of("11"), new Random(3), seoul.scale());
        assertTrue(landed.isHit());
        assertEquals("11", landed.getProvinceCode());
    }

    @Test void conditionsLimitTargetsAndRoundsGiveThreeDartsWithServerSideShake() {
        var condition = new JsonObject();
        condition.add("excludedProvinceCodes", JsonParser.parseString("[\"50\",\"11\"]"));
        Set<String> allowed = DartGame.allowedProvinces(condition);
        assertEquals(15, allowed.size()); assertFalse(allowed.contains("50"));
        condition.addProperty("provinceCode", "51");
        assertEquals(Set.of("51"), DartGame.allowedProvinces(condition));

        var game = new DartGame(board);
        var round = new DartRound(); var passport = new DartPassport(); var random = new Random(7);
        double[] gangneung = board.project(37.7519, 128.8761), jeju = board.project(33.4996, 126.5312), sea = board.project(36.5, 130.2);
        Set<String> all = DartGame.allowedProvinces(new JsonObject());
        Set<String> noJeju = new HashSet<>(all); noJeju.remove("50");
        var first = game.throwDart(round, passport, gangneung[0], gangneung[1], false, all, random);
        assertTrue(first.isHit()); assertEquals("51", first.getProvinceCode());
        assertNotEquals(gangneung[0], first.getX(), "server adds hand shake");
        var second = game.throwDart(round, passport, jeju[0], jeju[1], false, noJeju, random);
        assertFalse(second.isHit()); assertEquals("조건 밖", second.getReason());
        var third = game.throwDart(round, passport, sea[0], sea[1], false, all, random);
        assertFalse(third.isHit()); assertEquals("바다", third.getReason());
        assertTrue(round.isFinished()); assertEquals(0, round.getDartsLeft());
        assertThrows(IllegalStateException.class, () -> game.throwDart(round, passport, 1, 1, false, all, random));
        assertTrue(round.hitTicket(1).isPresent()); assertTrue(round.hitTicket(2).isEmpty());
        assertEquals(1, passport.getSize());
        assertThrows(IllegalArgumentException.class, () -> game.throwDart(new DartRound(), passport, -5, 10, false, all, random));
        assertThrows(IllegalArgumentException.class, () -> game.throwDart(new DartRound(), passport, Double.NaN, 10, false, all, random));

        var lucky = game.throwDart(new DartRound(), passport, 0, 0, true, Set.of("50"), random);
        assertTrue(lucky.isHit()); assertEquals("50", lucky.getProvinceCode());

        var body = DartGame.recommendationBody(first, condition);
        assertEquals("DART", body.get("gameType").getAsString());
        assertEquals("51", body.getAsJsonObject("gamePayload").get("provinceCode").getAsString());
        assertEquals(first.getLabel(), body.getAsJsonObject("gamePayload").get("landing").getAsString());
    }
}
