package com.gogo.service;

import com.gogo.config.ApiException;
import com.google.gson.JsonObject;
import java.util.*;
import java.util.function.Function;
import static com.gogo.service.RouteGeometryService.*;

/** Uses the same cached road/foot router as archive routes, without changing the saved itinerary. */
public final class SharedTripGeometryService {
    public record Leg(int day,long fromPlaceId,long toPlaceId,boolean overnight,double[] from,double[] to,Path road,Path foot){}
    public record Result(long revision,List<Leg> legs,int roadCount,int footCount,boolean pending,boolean routingPaused){}
    private final Function<Map<Profile,List<Point[]>>,Map<String,Path>> fetch;
    public SharedTripGeometryService(){this(new RouteGeometryService()::fetch);}
    SharedTripGeometryService(Function<Map<Profile,List<Point[]>>,Map<String,Path>> fetch){this.fetch=fetch;}
    public Result paths(JsonObject state,long revision){
        var places=new ArrayList<JsonObject>();for(var item:state.getAsJsonArray("stops")){var p=item.getAsJsonObject();if(p.get("day").getAsInt()>0)places.add(p);}
        if(places.size()>50)throw new ApiException(400,"경로 조회는 최대 50곳까지 가능해요.");
        places.sort(Comparator.comparingInt(p->p.get("day").getAsInt()));
        var itinerary=new ArrayList<JsonObject>();
        int nights=state.has("nightCount")?state.get("nightCount").getAsInt():state.get("dayCount").getAsInt()-1;
        for(int day=1;day<=state.get("dayCount").getAsInt();day++) {
            for(var p:places)if(p.get("day").getAsInt()==day)itinerary.add(p);
            if(day<=nights&&state.has("lodgings")&&state.getAsJsonObject("lodgings").has(String.valueOf(day))) {
                var lodging=state.getAsJsonObject("lodgings").getAsJsonObject(String.valueOf(day)).deepCopy();
                lodging.addProperty("day",day);lodging.addProperty("placeId",-day);itinerary.add(lodging);
            }
        }
        places=itinerary;
        var jobs=new EnumMap<Profile,List<Point[]>>(Profile.class);jobs.put(Profile.ROAD,new ArrayList<>());jobs.put(Profile.FOOT,new ArrayList<>());
        for(int i=1;i<places.size();i++){Point a=point(places.get(i-1)),b=point(places.get(i));jobs.get(Profile.ROAD).add(new Point[]{a,b});if(TravelRules.distanceKm(a.lat(),a.lng(),b.lat(),b.lng())<=WALKABLE_KM)jobs.get(Profile.FOOT).add(new Point[]{a,b});}
        var paths=fetch.apply(jobs);var legs=new ArrayList<Leg>();int roads=0,feet=0;
        for(int i=1;i<places.size();i++){var from=places.get(i-1);var to=places.get(i);Point a=point(from),b=point(to);var road=paths.get(key(Profile.ROAD,a,b));var foot=paths.get(key(Profile.FOOT,a,b));if(road!=null)roads++;if(foot!=null)feet++;
            legs.add(new Leg(to.get("day").getAsInt(),from.get("placeId").getAsLong(),to.get("placeId").getAsLong(),from.get("day").getAsInt()!=to.get("day").getAsInt(),new double[]{a.lat(),a.lng()},new double[]{b.lat(),b.lng()},road,foot));}
        boolean pending=false;
        for(int i=1;i<places.size();i++){
            Point a=point(places.get(i-1)),b=point(places.get(i));
            pending|=RouteGeometryService.pending(Profile.ROAD,a,b)||RouteGeometryService.pending(Profile.FOOT,a,b);
        }
        return new Result(revision,legs,roads,feet,pending,RouteGeometryService.paused());
    }
    private static Point point(JsonObject place){try{double lat=place.get("latitude").getAsDouble(),lng=place.get("longitude").getAsDouble();if(!Double.isFinite(lat)||!Double.isFinite(lng)||Math.abs(lat)>90||Math.abs(lng)>180||(lat==0&&lng==0))throw new IllegalArgumentException();return new Point(lat,lng);}catch(RuntimeException e){throw new ApiException(400,"여행지의 지도 좌표를 확인해주세요.");}}
}
