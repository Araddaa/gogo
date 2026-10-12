package com.gogo.service;

import com.gogo.config.ApiException;
import com.gogo.model.Place;
import com.google.gson.*;
import java.util.*;

/** Fill spare daily capacity using catalog places along the original itinerary corridor. */
public final class SharedTripFillService {
    private record Ranked(Place place,double score){}
    public static JsonObject fill(JsonObject state,List<Place> catalog){
        SharedTripService.requireOpen(state);
        var selected=new ArrayList<JsonObject>();
        for(var item:state.getAsJsonArray("stops"))selected.add(item.getAsJsonObject().deepCopy());
        if(selected.isEmpty())throw new ApiException(400,"가고 싶은 여행지를 먼저 한 곳 이상 담아주세요.");
        int days=state.get("dayCount").getAsInt();
        var hotels=state.has("lodgings")?state.getAsJsonObject("lodgings"):new JsonObject();
        var baseline=SharedTripOrderService.plan(selected,days,hotels);
        var anchors=chain(baseline.stops(),hotels,days);
        var excluded=new HashSet<Long>();var provinces=new HashSet<String>();var themes=new HashSet<String>();
        for(var place:selected){excluded.add(place.get("placeId").getAsLong());
            if(place.has("provinceCode"))provinces.add(place.get("provinceCode").getAsString());
            if(place.has("themes"))for(var theme:place.getAsJsonArray("themes"))themes.add(theme.getAsString());
        }
        // Do not bypass an ongoing vote or reinsert a place the group put on hold.
        if(state.has("polls"))for(var item:state.getAsJsonArray("polls")){
            var poll=item.getAsJsonObject();if(!"CONFIRMED".equals(poll.get("decision").getAsString()))excluded.add(poll.get("placeId").getAsLong());
        }
        for(var place:catalog)if(selected.stream().anyMatch(p->p.get("placeId").getAsLong()==place.placeId()))provinces.add(place.provinceCode());
        var ranking=catalog.stream().filter(p->!excluded.contains(p.placeId()))
            .filter(p->NationalAreas.validCoordinates(p.latitude(),p.longitude()))
            .filter(p->provinces.contains(p.provinceCode())&&!p.eatery()&&!"32".equals(p.contentTypeId())&&!p.themes().isEmpty())
            .filter(p->corridor(p,anchors)<=10)
            .map(p->new Ranked(p,detour(p,anchors)-p.themes().stream().filter(themes::contains).count()*5))
            .filter(r->detour(r.place(),anchors)<=30)
            .sorted(Comparator.comparingDouble(Ranked::score).thenComparingLong(r->r.place().placeId())).limit(40).toList();
        var result=baseline;int added=0,attempts=0;
        int target=Math.min(50,days*5);
        // Keep searches bounded and never expand the corridor using automatically added places.
        if(baseline.busiestMinutes()<=480)for(var candidate:ranking){
            if(selected.size()>=target||added>=8||++attempts>20)break;
            var place=RoutePlaceService.candidate(candidate.place());place.addProperty("autoAdded",true);
            selected.add(place);
            var trial=SharedTripOrderService.plan(selected,days,hotels);
            if(trial.busiestMinutes()<=480){result=trial;added++;}else selected.remove(selected.size()-1);
        }
        var output=new JsonObject();var stops=new JsonArray();result.stops().forEach(stops::add);output.add("stops",stops);
        output.addProperty("fillNotice",added>0?"동선 주변 여행지 "+added+"곳을 추가하고 날짜와 방문 순서를 정했어요.":"추가할 여유나 주변 여행지가 없어 선택한 장소로 동선을 정했어요.");
        if(result.busiestMinutes()>480)output.addProperty("optimizationWarning","선택한 장소만으로 하루 예상 일정이 8시간을 넘어요. 기간을 늘리거나 장소를 줄여주세요.");
        return output;
    }
    private static List<JsonObject> chain(List<JsonObject> stops,JsonObject hotels,int days){
        var points=new ArrayList<JsonObject>();
        for(int day=1;day<=days;day++){
            for(var stop:stops)if(stop.get("day").getAsInt()==day)points.add(stop);
            if(day<days&&hotels.has(String.valueOf(day)))points.add(hotels.getAsJsonObject(String.valueOf(day)));
        }return points;
    }
    private static double corridor(Place p,List<JsonObject> points){
        double best=Double.POSITIVE_INFINITY;
        for(var point:points)best=Math.min(best,distance(p,point));
        for(int i=1;i<points.size();i++){var a=points.get(i-1);var b=points.get(i);
            best=Math.min(best,RouteFillService.segmentDistanceKm(p.latitude(),p.longitude(),lat(a),lng(a),lat(b),lng(b)));
        }return best;
    }
    private static double detour(Place p,List<JsonObject> points){
        if(points.size()==1)return distance(p,points.get(0))*1.3*2;
        double best=Double.POSITIVE_INFINITY;
        for(int i=1;i<points.size();i++){var a=points.get(i-1);var b=points.get(i);
            best=Math.min(best,Math.max(0,distance(p,a)+distance(p,b)-TravelRules.distanceKm(lat(a),lng(a),lat(b),lng(b)))*1.3*2);
        }return best;
    }
    private static double lat(JsonObject p){return p.get("latitude").getAsDouble();}
    private static double lng(JsonObject p){return p.get("longitude").getAsDouble();}
    private static double distance(Place p,JsonObject q){return TravelRules.distanceKm(p.latitude(),p.longitude(),lat(q),lng(q));}
    private SharedTripFillService(){}
}
