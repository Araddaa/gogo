package com.gogo.service;

import com.gogo.config.ApiException;
import com.gogo.config.Json;
import com.gogo.model.Place;
import com.google.gson.*;
import java.util.*;

/** Search a 10km corridor around the planned route, then evaluate detour and daily capacity. */
public final class RouteFillService {
    private record Ranked(Place place, double detour, double score) {}
    public static String mode(String value) {
        if(value==null) return "SELECTED_ONLY";
        if(!Set.of("SELECTED_ONLY","AUTO_FILL").contains(value))
            throw new ApiException(400,"일정 구성 방식을 확인해주세요.");
        return value;
    }

    public static JsonObject prepare(JsonObject original, String mode, List<Place> places) {
        mode=mode(mode);
        JsonObject out=original.deepCopy();
        out.addProperty("routeFillMode",mode);
        JsonArray candidates=out.getAsJsonArray("candidates"), selectedIds=new JsonArray(), addedIds=new JsonArray();
        Set<Long> seen=new HashSet<>();
        for(JsonElement e:candidates){long id=e.getAsJsonObject().get("placeId").getAsLong();seen.add(id);selectedIds.add(id);}
        out.add("routeSelectedIds",selectedIds);out.add("routeAddedIds",addedIds);
        if(mode.equals("SELECTED_ONLY"))return out;
        var routes=new RouteService(DartBoard.get());
        var baseline=routes.plan(out,null);
        var anchors=baseline.getDays().stream().flatMap(d->d.getStops().stream()).toList();
        Set<Long> required=new HashSet<>();for(var s:anchors)required.add(s.getPlaceId());
        String period=out.getAsJsonObject("tripCondition").get("periodCode").getAsString();
        int target=switch(period){case "DAY_TRIP"->3;case "TWO_NIGHTS"->9;case "LONG_TRIP"->12;default->6;};
        Set<String> themes=new HashSet<>(),provinces=new HashSet<>();
        for(JsonElement e:candidates){var c=e.getAsJsonObject();if(c.has("provinceCode"))provinces.add(c.get("provinceCode").getAsString());
            if(c.has("themes"))for(JsonElement t:c.getAsJsonArray("themes"))themes.add(t.getAsString());}
        boolean transit="PUBLIC".equals(out.getAsJsonObject("tripCondition").get("transportCode").getAsString());
        var nearby=places.stream().filter(p->!seen.contains(p.placeId()))
            .filter(p->NationalAreas.validCoordinates(p.latitude(),p.longitude()))
            .filter(p->provinces.contains(p.provinceCode()))
            .filter(p->!p.eatery()&&!"32".equals(p.contentTypeId()))
            .filter(p->!p.themes().isEmpty())
            .filter(p->corridorDistance(p,anchors)<=10).toList();
        // Bound simulation work; proximity to the original route cannot expand recursively.
        int attempts=0;
        while(candidates.size()<target&&attempts<60){
            var current=routes.plan(out,null).getDays().stream().flatMap(d->d.getStops().stream()).toList();
            var ranking=nearby.stream().filter(p->!seen.contains(p.placeId()))
                .map(p->{double detour=detourMinutes(p,current,transit);return new Ranked(p,detour,detour-affinity(p,themes,out)*5);})
                .filter(r->r.detour<= (transit?30:40))
                .sorted(Comparator.comparingDouble(Ranked::score).thenComparingLong(r->r.place.placeId())).toList();
            boolean accepted=false;
            for(Ranked r:ranking){if(++attempts>60)break;Place p=r.place;seen.add(p.placeId());
                JsonObject c=Json.GSON.toJsonTree(p).getAsJsonObject();c.addProperty("autoAdded",true);
                c.addProperty("estimatedDetourMinutes",Math.round(r.detour));candidates.add(c);
                var trial=routes.plan(out,null);
                Set<Long> used=new HashSet<>();for(var day:trial.getDays())for(var stop:day.getStops())used.add(stop.getPlaceId());
                if(used.contains(p.placeId())&&used.containsAll(required)){
                    addedIds.add(p.placeId());required.add(p.placeId());accepted=true;break;
                }
                candidates.remove(candidates.size()-1);
            }
            if(!accepted)break;
        }
        return out;
    }
    private static double affinity(Place p,Set<String> themes,JsonObject snapshot){
        double score=0;
        for(String theme:p.themes()){
            if(themes.contains(theme))score++;
            if(snapshot.has("appliedPreference")&&snapshot.get("appliedPreference").isJsonObject()){
                var preference=snapshot.getAsJsonObject("appliedPreference");
                if(preference.has(theme))score+=Math.max(0,Math.min(2,preference.get(theme).getAsDouble()));
            }
        }
        return score;
    }
    private static double corridorDistance(Place p,List<com.gogo.model.RouteStop> stops){
        double best=Double.POSITIVE_INFINITY;
        for(var s:stops)best=Math.min(best,TravelRules.distanceKm(s.getLatitude(),s.getLongitude(),p.latitude(),p.longitude()));
        for(int i=1;i<stops.size();i++){
            var a=stops.get(i-1);var b=stops.get(i);
            best=Math.min(best,segmentDistanceKm(p.latitude(),p.longitude(),a.getLatitude(),a.getLongitude(),b.getLatitude(),b.getLongitude()));
        }
        return best;
    }
    /** Great-circle segment distance, clamped to endpoints (not an infinite line). */
    static double segmentDistanceKm(double lat,double lng,double aLat,double aLng,double bLat,double bLng){
        double length=TravelRules.distanceKm(aLat,aLng,bLat,bLng),d=TravelRules.distanceKm(aLat,aLng,lat,lng)/6371;
        if(length<1e-6)return d*6371;
        double angle=bearing(aLat,aLng,lat,lng)-bearing(aLat,aLng,bLat,bLng);
        double along=Math.atan2(Math.sin(d)*Math.cos(angle),Math.cos(d))*6371;
        if(along<0)return d*6371;
        if(along>length)return TravelRules.distanceKm(bLat,bLng,lat,lng);
        return Math.abs(Math.asin(Math.max(-1,Math.min(1,Math.sin(d)*Math.sin(angle)))))*6371;
    }
    private static double bearing(double aLat,double aLng,double bLat,double bLng){
        double a=Math.toRadians(aLat),b=Math.toRadians(bLat),dl=Math.toRadians(bLng-aLng);
        return Math.atan2(Math.sin(dl)*Math.cos(b),Math.cos(a)*Math.sin(b)-Math.sin(a)*Math.cos(b)*Math.cos(dl));
    }
    private static double detourMinutes(Place p,List<com.gogo.model.RouteStop> stops,boolean transit){
        double best=Double.POSITIVE_INFINITY;
        for(int i=1;i<stops.size();i++){
            var a=stops.get(i-1);var b=stops.get(i);
            double extra=RouteService.ESTIMATE.time(a.getLatitude(),a.getLongitude(),p.latitude(),p.longitude(),transit).minutes()
                +RouteService.ESTIMATE.time(p.latitude(),p.longitude(),b.getLatitude(),b.getLongitude(),transit).minutes()
                -RouteService.ESTIMATE.time(a.getLatitude(),a.getLongitude(),b.getLatitude(),b.getLongitude(),transit).minutes();
            best=Math.min(best,Math.max(0,extra));
        }
        if(stops.size()==1){var a=stops.get(0);best=RouteService.ESTIMATE.time(a.getLatitude(),a.getLongitude(),p.latitude(),p.longitude(),transit).minutes();}
        return best;
    }
}
