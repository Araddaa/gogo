package com.gogo.service;

import java.util.*;
import java.util.regex.Pattern;

/**
 * 한국관광공사 국문 관광정보 서비스(KorService2)의 장소를 감감 서비스의 여행 지역·테마로 바꾼다 (TAG-KTO-V1).
 * 분류는 관광공사 신 분류체계(lclsSystm1~3)를 기준으로 하고, 이름 키워드로만 보강한다. 근거가 없는 테마는 붙이지 않는다.
 */
public final class TourApiMapping {
    public static final String VERSION = "TAG-KTO-V1";
    /** 적재하는 콘텐츠 유형: 관광지, 문화시설, 레포츠, 쇼핑(전통시장만), 음식점(일부). 숙박·행사·코스는 여행지가 아니라 제외. */
    public static final List<String> CONTENT_TYPES = List.of("12", "14", "28", "38", "39");

    private static final Pattern SEA_NAME = Pattern.compile("해수욕장|해변|해안|바다|등대|항구|포구|갯벌|섬$");
    private static final Pattern CAFE_NAME = Pattern.compile("카페|커피|찻집|다원|티하우스|베이커리");
    private static final Pattern RELAX_NAME = Pattern.compile("온천|스파|휴양림|수목원|정원|산책로|둘레길");
    private static final Pattern FOOD_NAME = Pattern.compile("시장|먹자골목|음식문화거리|맛집");
    private static final Pattern METRO_GWANGJU = Pattern.compile("^(전남광주통합특별시|광주광역시|광주)\\s*(동구|서구|남구|북구|광산구)(\\s|$)");

    private TourApiMapping() {}

    /**
     * 법정동 시도 코드와 주소로 여행 지역 코드를 정한다.
     * 2026-07 광주·전남 통합(12)은 옛 광주 5개 구면 광주(29), 나머지는 전남(46)으로 나눈다. 세종은 36110으로 온다.
     */
    public static String province(String lDongRegnCd, String address) {
        String code = Objects.toString(lDongRegnCd, "").strip();
        String addr = Objects.toString(address, "").strip();
        if (code.equals("12") || addr.startsWith("전남광주통합특별시")) return METRO_GWANGJU.matcher(addr).find() ? "29" : "46";
        if (code.startsWith("36")) return "36";
        code = NationalAreas.normalize(code);
        return NationalAreas.contains(code) ? code : null;
    }

    /** 최대 3개 테마. 빈 목록이면 여행지로 적재하지 않는다 (교통시설, 주점, 백화점 등). */
    public static List<String> themes(String contentTypeId, String lcls3, String title) {
        String c = Objects.toString(lcls3, "").strip(), name = Objects.toString(title, "");
        LinkedHashSet<String> t = new LinkedHashSet<>();
        String l1 = c.length() >= 2 ? c.substring(0, 2) : "", l2 = c.length() >= 4 ? c.substring(0, 4) : "";
        switch (l1) {
            case "NA" -> {
                if (l2.equals("NA02") && Set.of("NA020500", "NA020600", "NA020700", "NA020800", "NA020900").contains(c)) { t.add("SEA"); t.add("NATURE"); }
                else t.add("NATURE");
                if (Set.of("NA010200", "NA010500", "NA040600", "NA040700").contains(c)) t.add("RELAX");
                if (c.equals("NA010100")) t.add("ACTIVITY"); // 산·오름: 걷고 오르는 곳
            }
            case "HS" -> { t.add("CULTURE"); if (c.equals("HS030100")) t.add("RELAX"); }
            case "VE" -> {
                switch (l2) {
                    case "VE01" -> { t.add("CITY"); if (c.equals("VE010800")) t.add("SEA"); if (c.equals("VE010700")) t.add("NATURE"); }
                    case "VE02" -> { t.add("ACTIVITY"); if (c.equals("VE020400")) t.add("SEA"); if (c.equals("VE020500")) t.add("CULTURE"); }
                    case "VE03" -> { t.add("RELAX"); t.add("CITY"); }
                    case "VE04" -> { if (c.equals("VE040300")) { t.add("NATURE"); t.add("RELAX"); } else { t.add("CITY"); t.add("CULTURE"); } }
                    case "VE05" -> { t.add("RELAX"); t.add("ACTIVITY"); }
                    case "VE06", "VE07", "VE09" -> t.add("CULTURE");
                    case "VE10" -> t.add("ACTIVITY");
                    case "VE12" -> { if (!c.equals("VE120200")) t.add("CULTURE"); } // 카지노 제외
                    default -> { } // VE08 연회장, VE11 교통시설은 여행지가 아니다
                }
            }
            case "EX" -> {
                switch (l2) {
                    case "EX04" -> { t.add("CULTURE"); t.add("RELAX"); }
                    case "EX05" -> t.add("RELAX");
                    case "EX06" -> { t.add("CULTURE"); t.add("ACTIVITY"); }
                    default -> { t.add("ACTIVITY"); if (c.equals("EX070100") || c.equals("EX030400")) t.add("SEA"); if (l2.equals("EX01") || l2.equals("EX02")) t.add("CULTURE"); }
                }
            }
            case "LS" -> {
                t.add("ACTIVITY");
                if (Set.of("LS020100", "LS020300", "LS020400", "LS020600", "LS020900", "LS021200", "LS021300").contains(c)) t.add("SEA");
                if (l2.equals("LS01") && Set.of("LS010200", "LS011300", "LS011600").contains(c)) t.add("NATURE");
            }
            case "FD" -> {
                if (l2.equals("FD05")) t.add("CAFE");
                else if (l2.equals("FD01") || l2.equals("FD02")) t.add("FOOD");
                // FD03 간이음식, FD04 주점은 여행지 추천에서 뺀다
            }
            case "SH" -> { if (l2.equals("SH06")) { t.add("FOOD"); t.add("CITY"); } } // 전통시장만
            default -> { }
        }
        // 분류가 비어 있는 오래된 자료는 콘텐츠 유형과 이름으로만 판단한다.
        if (t.isEmpty() && c.isEmpty()) {
            switch (Objects.toString(contentTypeId, "")) {
                case "14" -> t.add("CULTURE");
                case "28" -> t.add("ACTIVITY");
                case "39" -> { if (CAFE_NAME.matcher(name).find()) t.add("CAFE"); }
                case "38" -> { if (FOOD_NAME.matcher(name).find()) { t.add("FOOD"); t.add("CITY"); } }
                default -> { }
            }
        }
        if (t.isEmpty()) return List.of();
        boolean eatery = "39".equals(contentTypeId) || l1.equals("FD") || l1.equals("SH");
        if (eatery) { if (!t.contains("CAFE") && CAFE_NAME.matcher(name).find()) t.add("CAFE"); } // "바다횟집"에 바다 테마를 붙이지 않는다
        else {
            if (SEA_NAME.matcher(name).find()) t.add("SEA");
            if (RELAX_NAME.matcher(name).find()) t.add("RELAX");
        }
        return t.stream().limit(3).toList();
    }

    /** 제목의 HTML 엔티티와 공백 정리. */
    public static String clean(String value) {
        return Objects.toString(value, "").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
            .replace("&#39;", "'").replaceAll("\\s+", " ").strip();
    }

    /** 이름 비교용 정규화: 공백·기호·흔한 접미어를 뺀다. 같은 곳이 두 자료에 다른 표기로 있을 때 겹침을 찾는 데 쓴다. */
    public static String nameKey(String name) {
        return Objects.toString(name, "").replaceAll("[\\s·ㆍ\\-()\\[\\]]", "").replaceAll("(관광지|유원지|국민관광지)$", "");
    }
}
