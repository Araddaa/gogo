package com.gogo.model;

import java.util.List;

/** 여행 루트의 한 방문지. 도착·출발 시각과 직전 장소에서 오는 이동을 담는다. JSP에서 EL로 읽는다. */
public final class RouteStop {
    private final int order;
    private final long placeId;
    private final String name, address, regionName;
    private final List<String> themes;
    private final double latitude, longitude, x, y;
    private final String arrive, leave;
    private final double legKm;
    private final int legMinutes;
    private final boolean overnightLeg;
    private final String legSource;

    public RouteStop(int order, long placeId, String name, String address, String regionName, List<String> themes,
                     double latitude, double longitude, double x, double y, String arrive, String leave,
                     double legKm, int legMinutes, boolean overnightLeg, String legSource) {
        this.order = order; this.placeId = placeId; this.name = name; this.address = address; this.regionName = regionName; this.themes = List.copyOf(themes);
        this.latitude = latitude; this.longitude = longitude; this.x = x; this.y = y; this.arrive = arrive; this.leave = leave;
        this.legKm = legKm; this.legMinutes = legMinutes; this.overnightLeg = overnightLeg; this.legSource = legSource;
    }
    /** 직전 구간 이동의 근거: "도로 실측", "도보 실측", "추정", "대중교통 추정". 첫 방문지는 null. */
    public String getLegSource() { return legSource; }

    public int getOrder() { return order; }
    public long getPlaceId() { return placeId; }
    public String getName() { return name; }
    public String getAddress() { return address; }
    public String getRegionName() { return regionName; }
    public List<String> getThemes() { return themes; }
    public double getLatitude() { return latitude; }
    public double getLongitude() { return longitude; }
    public double getX() { return x; }
    public double getY() { return y; }
    public String getArrive() { return arrive; }
    public String getLeave() { return leave; }
    /** 직전 장소에서 오는 도로 추정 거리(km). 첫 방문지면 0. */
    public double getLegKm() { return legKm; }
    public String getLegKmText() { return legKm < 1 ? "1km 이내" : Math.round(legKm) + "km"; }
    public int getLegMinutes() { return legMinutes; }
    public String getLegText() { return RouteDay.duration(legMinutes); }
    public boolean isHasLeg() { return legMinutes > 0; }
    /** 전날 마지막 장소(숙소 근처)에서 아침에 출발하는 이동인지. */
    public boolean isOvernightLeg() { return overnightLeg; }
    /** 카카오맵 URL에 쓰는 이름. 쉼표·슬래시는 URL 구분자라 뺀다. */
    public String getLinkName() { return name.replaceAll("[,/]", " ").strip(); }
}
