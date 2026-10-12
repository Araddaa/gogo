package com.gogo.model;

import java.util.List;

/** 루트의 하루. 방문지와 카카오맵 길찾기 링크를 담는다. */
public final class RouteDay {
    private final int number;
    private final List<RouteStop> stops;
    private final List<String> legUrls;
    private final String dayUrl, color, overnightUrl;
    private final double km;
    private final int moveMinutes;
    private String departureOverride;
    private String travelEnd,travelDescription;
    private RouteLodging lodging;
    private String morningFrom;
    /** 이 날 밤 묵는 숙소. 마지막 방문지 → 숙소 이동이 붙는다. 없으면 null. */
    public RouteDay lodging(RouteLodging lodging){this.lodging=lodging;return this;}
    public RouteLodging getLodging(){return lodging;}
    /** 아침 출발지가 전날 숙소면 그 숙소 이름. 아니면 null(전날 마지막 장소에서 출발). */
    public RouteDay morningFrom(String name){this.morningFrom=name;return this;}
    public String getMorningFrom(){return morningFrom;}
    public RouteDay travelOnly(String from,String until,String description){departureOverride=from;travelEnd=until;travelDescription=description;return this;}
    public String getTravelDescription(){return travelDescription;}
    public boolean isTravelOnly(){return travelDescription!=null;}
    public RouteDay departureFrom(String time){this.departureOverride=time;return this;}

    public RouteDay(int number, List<RouteStop> stops, String dayUrl, List<String> legUrls, String color, double km, int moveMinutes) {
        this(number, stops, dayUrl, legUrls, color, km, moveMinutes, null);
    }

    public RouteDay(int number, List<RouteStop> stops, String dayUrl, List<String> legUrls, String color, double km, int moveMinutes, String overnightUrl) {
        this.number = number; this.stops = List.copyOf(stops); this.dayUrl = dayUrl; this.legUrls = List.copyOf(legUrls);
        this.color = color; this.km = km; this.moveMinutes = moveMinutes;
        this.overnightUrl = overnightUrl;
    }

    public int getNumber() { return number; }
    public List<RouteStop> getStops() { return stops; }
    /** 하루 전체를 경유지로 넣은 길찾기 링크. 대중교통은 경유지를 지원하지 않아 null. */
    public String getDayUrl() { return dayUrl; }
    /** 구간별 길찾기 링크 (stops[i] → stops[i+1]). */
    public List<String> getLegUrls() { return legUrls; }
    /** 전날 마지막 방문지 근처에서 오늘 첫 방문지로 가는 링크. */
    public String getOvernightUrl() { return overnightUrl; }
    public String getColor() { return color; }
    public String getKmText() { return Math.round(km) + "km"; }
    public String getMoveText() { return RouteDay.duration(moveMinutes); }
    public String getStart() { return departureOverride!=null?departureOverride:stops.get(0).isOvernightLeg() ? "10:00" : stops.get(0).getArrive(); }
    /** 하루가 끝나는 시각. 숙소를 정한 날은 숙소 도착 시각이다 (이동 합계에 숙소까지 이동이 들어가므로 같이 맞춘다). */
    public String getEnd() { return travelEnd!=null?travelEnd:lodging!=null?lodging.getArrive():stops.get(stops.size() - 1).getLeave(); }
    /** SVG polyline points (지도 좌표). */
    public String getPoints() {
        StringBuilder out = new StringBuilder();
        for (RouteStop s : stops) out.append(out.isEmpty() ? "" : " ").append(Math.round(s.getX() * 10) / 10.0).append(',').append(Math.round(s.getY() * 10) / 10.0);
        return out.toString();
    }

    public static String duration(int minutes) {
        if (minutes < 60) return minutes + "분";
        return minutes / 60 + "시간" + (minutes % 60 == 0 ? "" : " " + minutes % 60 + "분");
    }
}
