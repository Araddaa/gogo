package com.gogo.service;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class TourApiMappingTest {
    @Test void legalDongCodesBecomeTravelProvincesIncludingTheMergedGwangjuJeonnam() {
        assertEquals("50", TourApiMapping.province("50", "제주특별자치도 제주시 조천읍"));
        assertEquals("36", TourApiMapping.province("36110", "세종특별자치시 수목원로 136"));
        assertEquals("51", TourApiMapping.province("42", "강원도 강릉시"));      // 옛 강원 코드
        assertEquals("52", TourApiMapping.province("45", "전라북도 전주시"));    // 옛 전북 코드
        assertEquals("29", TourApiMapping.province("12", "전남광주통합특별시 동구 서석로 1"));
        assertEquals("29", TourApiMapping.province("12", "전남광주통합특별시 광산구 어등대로 417"));
        assertEquals("46", TourApiMapping.province("12", "전남광주통합특별시 보성군 회천면 우암길 24"));
        assertEquals("46", TourApiMapping.province("12", "전남광주통합특별시 순천시 동구로 1")); // "동구로"는 광주 동구가 아니다
        assertNull(TourApiMapping.province("99", "어딘가"));
    }

    @Test void newClassificationCodesMapToServiceThemes() {
        assertEquals(List.of("SEA", "NATURE"), TourApiMapping.themes("12", "NA020900", "제주신흥해수욕장"));
        assertEquals(List.of("NATURE", "RELAX"), TourApiMapping.themes("12", "NA040600", "대관령자연휴양림"));
        assertEquals(List.of("CULTURE"), TourApiMapping.themes("12", "HS010100", "경복궁"));
        assertEquals(List.of("CULTURE", "RELAX"), TourApiMapping.themes("12", "HS030100", "향일암"));
        assertEquals(List.of("CITY", "SEA"), TourApiMapping.themes("12", "VE010800", "오동도 등대"));
        assertEquals(List.of("ACTIVITY", "SEA"), TourApiMapping.themes("28", "LS020600", "바다낚시공원"));
        assertEquals(List.of("CAFE"), TourApiMapping.themes("39", "FD050100", "바다 전망 카페"));
        assertEquals(List.of("FOOD"), TourApiMapping.themes("39", "FD010100", "바다횟집"), "음식점 이름의 '바다'로 바다 테마를 붙이지 않는다");
        assertEquals(List.of("FOOD", "CITY"), TourApiMapping.themes("38", "SH060200", "부평깡통시장"));
        assertTrue(TourApiMapping.themes("12", "HS010100", "a").size() <= 3);
    }

    @Test void thingsThatAreNotDestinationsAreLeftOut() {
        assertTrue(TourApiMapping.themes("14", "VE110200", "서울역").isEmpty(), "교통시설");
        assertTrue(TourApiMapping.themes("39", "FD040100", "어느 바").isEmpty(), "주점");
        assertTrue(TourApiMapping.themes("39", "FD030400", "김밥천국").isEmpty(), "간이음식");
        assertTrue(TourApiMapping.themes("38", "SH030100", "대형마트").isEmpty(), "일반 쇼핑");
        assertTrue(TourApiMapping.themes("12", "VE120200", "카지노").isEmpty());
        assertTrue(TourApiMapping.themes("32", "AC010100", "호텔").isEmpty(), "숙박");
        assertEquals(List.of("CULTURE"), TourApiMapping.themes("14", "", "옛 자료 문화시설"), "분류가 없으면 콘텐츠 유형으로");
        assertTrue(TourApiMapping.themes("12", "", "분류 없는 관광지").isEmpty(), "근거 없는 테마는 붙이지 않는다");
    }

    @Test void namesAreCleanedAndComparableAcrossSources() {
        assertEquals("A&B 카페", TourApiMapping.clean("A&amp;B  카페"));
        assertEquals(TourApiMapping.nameKey("한탄강 관광지"), TourApiMapping.nameKey("한탄강관광지"));
        assertEquals("태종대", TourApiMapping.nameKey("태종대 유원지"));
    }

    @Test void recommendationsKeepEateriesToAFewSlotsAndShuffleTies() {
        List<RecommendationService.Ranked> ranked = new ArrayList<>();
        for (int i = 0; i < 20; i++) ranked.add(ranked(i, 90, true, i));    // 식당이 점수 1등으로 20곳
        for (int i = 20; i < 40; i++) ranked.add(ranked(i, 80, false, i));
        List<RecommendationService.Candidate> picked = RecommendationService.pick(ranked, 12, 3);
        assertEquals(12, picked.size());
        assertEquals(3, picked.stream().filter(c -> c.placeId() < 20).count(), "식당은 3곳까지");
        assertEquals(12, RecommendationService.pick(ranked, 12, 12).stream().filter(c -> c.placeId() < 20).count(), "음식 테마면 제한 없음");
        // 동점이면 tie 값(요청마다 난수) 순서: tie를 거꾸로 주면 뽑히는 곳이 바뀐다.
        List<RecommendationService.Ranked> ties = new ArrayList<>();
        for (int i = 0; i < 30; i++) ties.add(ranked(i, 50, false, 30 - i));
        assertEquals(29L, RecommendationService.pick(ties, 12, 3).get(0).placeId());
    }

    private static RecommendationService.Ranked ranked(long id, double value, boolean eatery, double tie) {
        var c = new RecommendationService.Candidate(id, 1, "서울", "11", "서울", "장소" + id, "", 37.5, 127, List.of("FOOD"), (int) value, List.of(), Map.of(), "V", null, null);
        return new RecommendationService.Ranked(c, value, eatery, tie, false);
    }
}
