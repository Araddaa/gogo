package com.gogo.model;

import java.util.List;

/** 추천 결과로 짠 여행 루트 전체. route.jsp가 지도와 일정표로 그린다. */
public final class TripRoute {
    public record Candidate(long placeId, String name, String regionName) {
        public long getPlaceId() { return placeId; }
        public String getName() { return name; }
        public String getRegionName() { return regionName; }
    }

    private final String title, periodLabel, styleLabel, transportLabel, travelMode;
    private final List<RouteDay> days;
    private final List<Candidate> unused;
    private final List<String> notes;
    private final double totalKm;
    private final int moveMinutes, stopCount, candidateCount;
    private final long startPlaceId;

    public TripRoute(String title, String periodLabel, String styleLabel, String transportLabel, String travelMode, List<RouteDay> days,
                     List<Candidate> unused, List<String> notes, double totalKm, int moveMinutes, int stopCount, int candidateCount, long startPlaceId) {
        this.title = title; this.periodLabel = periodLabel; this.styleLabel = styleLabel; this.transportLabel = transportLabel; this.travelMode = travelMode;
        this.days = List.copyOf(days); this.unused = List.copyOf(unused); this.notes = List.copyOf(notes);
        this.totalKm = totalKm; this.moveMinutes = moveMinutes; this.stopCount = stopCount; this.candidateCount = candidateCount; this.startPlaceId = startPlaceId;
    }

    public String getTitle() { return title; }
    public String getPeriodLabel() { return periodLabel; }
    public String getStyleLabel() { return styleLabel; }
    public String getTransportLabel() { return transportLabel; }
    /** 카카오맵 이동수단: car 또는 traffic. */
    public String getTravelMode() { return travelMode; }
    public List<RouteDay> getDays() { return days; }
    /** 루트에 넣지 않은 추천지 (다른 출발지로 다시 짤 때 고를 수 있다). */
    public List<Candidate> getUnused() { return unused; }
    public List<String> getNotes() { return notes; }
    public String getTotalKmText() { return Math.round(totalKm) + "km"; }
    public String getMoveText() { return RouteDay.duration(moveMinutes); }
    public int getStopCount() { return stopCount; }
    public int getCandidateCount() { return candidateCount; }
    public long getStartPlaceId() { return startPlaceId; }
}
