package com.gogo.service;
import com.gogo.config.ApiException;
import com.google.gson.JsonObject;

/** Session-only starting point. */
public record RouteOrigin(String name,double lat,double lng,int departure,boolean returnHome,Integer intercityMinutes,boolean arrivalDayOnly) {
    public RouteOrigin(String name,double lat,double lng,int departure,boolean returnHome){this(name,lat,lng,departure,returnHome,null,false);}
    public static RouteOrigin read(JsonObject snapshot){
        if(!snapshot.has("routeOrigin"))return null;
        try{
            var o=snapshot.getAsJsonObject("routeOrigin");
            double lat=o.get("lat").getAsDouble(),lng=o.get("lng").getAsDouble();
            int departure=o.get("departure").getAsInt();String name=o.get("name").getAsString().strip();
            if(!NationalAreas.validCoordinates(lat,lng)||departure<0||departure>=18*60||name.isEmpty()||name.length()>80)throw new IllegalArgumentException();
            Integer minutes=o.has("intercityMinutes")&&!o.get("intercityMinutes").isJsonNull()?o.get("intercityMinutes").getAsInt():null;
            if(minutes!=null&&(minutes<0||minutes>24*60-departure-1))throw new IllegalArgumentException();
            return new RouteOrigin(name,lat,lng,departure,o.get("returnHome").getAsBoolean(),minutes,o.has("arrivalDayOnly")&&o.get("arrivalDayOnly").getAsBoolean());
        }catch(RuntimeException e){throw new ApiException(400,"출발지 좌표·이름과 18시 이전 출발시간을 확인해주세요.");}
    }
    public JsonObject json(){var o=new JsonObject();o.addProperty("name",name);o.addProperty("lat",lat);o.addProperty("lng",lng);o.addProperty("departure",departure);o.addProperty("returnHome",returnHome);o.addProperty("intercityMinutes",intercityMinutes);o.addProperty("arrivalDayOnly",arrivalDayOnly);return o;}
    public String getName(){return name;}public double getLat(){return lat;}public double getLng(){return lng;}
    public boolean isReturnHome(){return returnHome;}
    public Integer getIntercityMinutes(){return intercityMinutes;}public boolean isArrivalDayOnly(){return arrivalDayOnly;}
    public String getDepartureText(){return String.format("%02d:%02d",departure/60,departure%60);}
}
