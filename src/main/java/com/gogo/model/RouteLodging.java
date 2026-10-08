package com.gogo.model;

/** 루트의 하룻밤 숙소. 그날 마지막 방문지에서 숙소까지 이동하고, 다음 날 아침 여기서 출발한다. JSP에서 EL로 읽는다. */
public final class RouteLodging {
    private final int night;
    private final String contentId, name, address, tel, arrive, legSource, url;
    private final double latitude, longitude, x, y, legKm;
    private final int legMinutes;

    public RouteLodging(int night, String contentId, String name, String address, String tel, double latitude, double longitude,
                        double x, double y, String arrive, double legKm, int legMinutes, String legSource, String url) {
        this.night = night; this.contentId = contentId; this.name = name; this.address = address; this.tel = tel;
        this.latitude = latitude; this.longitude = longitude; this.x = x; this.y = y;
        this.arrive = arrive; this.legKm = legKm; this.legMinutes = legMinutes; this.legSource = legSource; this.url = url;
    }

    /** 몇 번째 밤인지 (1일차 밤 = 1). */
    public int getNight() { return night; }
    public String getContentId() { return contentId; }
    public String getName() { return name; }
    public String getAddress() { return address; }
    public String getTel() { return tel; }
    public double getLatitude() { return latitude; }
    public double getLongitude() { return longitude; }
    /** 지도 좌표 (정적 SVG 지도용). */
    public double getX() { return x; }
    public double getY() { return y; }
    /** 숙소 도착 예상 시각. */
    public String getArrive() { return arrive; }
    public double getLegKm() { return legKm; }
    public String getLegKmText() { return legKm < 1 ? "1km 이내" : Math.round(legKm) + "km"; }
    public int getLegMinutes() { return legMinutes; }
    public String getLegText() { return RouteDay.duration(legMinutes); }
    public String getLegSource() { return legSource; }
    /** 마지막 방문지 → 숙소 카카오맵 길찾기. */
    public String getUrl() { return url; }
    /** 카카오맵에서 숙소 이름으로 찾기 (예약·전화번호 확인용). */
    public String getSearchUrl() {
        return "https://map.kakao.com/link/search/" + java.net.URLEncoder.encode(name, java.nio.charset.StandardCharsets.UTF_8).replace("+", "%20");
    }
}