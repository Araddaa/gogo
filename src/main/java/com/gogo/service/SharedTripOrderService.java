package com.gogo.service;

import com.gogo.config.ApiException;
import com.google.gson.JsonObject;
import java.util.*;

/** Geographic route heuristics and estimated-load balancing across the requested days. */
final class SharedTripOrderService {
    record Plan(List<JsonObject> stops,double busiestMinutes){}
    static Plan plan(List<JsonObject> places,int requestedDays){
        return plan(places,requestedDays,new JsonObject());
    }
    static Plan plan(List<JsonObject> places,int requestedDays,JsonObject lodgings){
        if(requestedDays<1||requestedDays>7||places.size()>50)throw new ApiException(400,"여행 기간과 장소 수를 확인해주세요.");
        if(places.isEmpty())return new Plan(List.of(),0);
        for(var place:places)try{double lat=place.get("latitude").getAsDouble(),lng=place.get("longitude").getAsDouble();if(!Double.isFinite(lat)||!Double.isFinite(lng)||Math.abs(lat)>90||Math.abs(lng)>180||(lat==0&&lng==0))throw new IllegalArgumentException();}catch(RuntimeException e){throw new ApiException(400,"좌표가 없는 여행지가 있어요. 해당 장소를 확인해주세요.");}
        // Stable ID ordering makes repeated optimization independent of previous day assignments.
        var seed=new ArrayList<>(places);seed.sort(Comparator.comparingLong(p->p.get("placeId").getAsLong()));
        List<JsonObject> best=null;double bestKm=Double.POSITIVE_INFINITY;
        for(int start=0;start<seed.size();start++){var trial=new ArrayList<>(seed);Collections.rotate(trial,-start);var ordered=optimize(trial);double km=0;for(int i=1;i<ordered.size();i++)km+=km(ordered.get(i-1),ordered.get(i));if(km<bestKm-1e-8){bestKm=km;best=ordered;}}
        int n=best.size(),days=Math.min(requestedDays,n);double[] prefix=new double[n+1];
        // Ninety minutes per visit, road correction 1.3 and estimated 30 km/h.
        for(int i=0;i<n;i++)prefix[i+1]=prefix[i]+90+(i==0?0:km(best.get(i-1),best.get(i))*1.3*2);
        double[][] score=new double[days+1][n+1];int[][] cut=new int[days+1][n+1];
        for(var row:score)Arrays.fill(row,Double.POSITIVE_INFINITY);score[0][0]=0;
        for(int day=1;day<=days;day++)for(int end=day;end<=n;end++)for(int begin=day-1;begin<end;begin++){
            double load=prefix[end]-prefix[begin];
            if(lodgings.has(String.valueOf(day-1))) {
                if(begin>0)load-=km(best.get(begin-1),best.get(begin))*1.3*2;
                load+=km(lodgings.getAsJsonObject(String.valueOf(day-1)),best.get(begin))*1.3*2;
            }
            if(lodgings.has(String.valueOf(day)))load+=km(best.get(end-1),lodgings.getAsJsonObject(String.valueOf(day)))*1.3*2;
            double candidate=Math.max(score[day-1][begin],load);if(candidate<score[day][end]-1e-8){score[day][end]=candidate;cut[day][end]=begin;}
        }
        var output=new ArrayList<JsonObject>();int[] assigned=new int[n];int end=n;for(int day=days;day>=1;day--){int begin=cut[day][end];for(int i=begin;i<end;i++)assigned[i]=day;end=begin;}
        for(int i=0;i<n;i++){var place=best.get(i).deepCopy();place.addProperty("day",assigned[i]);output.add(place);}return new Plan(output,score[days][n]);
    }
    private static double km(JsonObject a,JsonObject b){return TravelRules.distanceKm(a.get("latitude").getAsDouble(),a.get("longitude").getAsDouble(),b.get("latitude").getAsDouble(),b.get("longitude").getAsDouble());}
    static List<JsonObject> optimize(List<JsonObject> places) {
        int n=places.size();
        if(n<3)return places;
        double[][] coordinates=new double[n][2],distance=new double[n][n];
        for(int i=0;i<n;i++)try {
            var place=places.get(i);
            double lat=place.get("latitude").getAsDouble(),lng=place.get("longitude").getAsDouble();
            if(!Double.isFinite(lat)||!Double.isFinite(lng)||Math.abs(lat)>90||Math.abs(lng)>180||(lat==0&&lng==0))throw new IllegalArgumentException();
            coordinates[i]=new double[]{Math.toRadians(lat),Math.toRadians(lng)};
        }catch(RuntimeException e){throw new ApiException(400,"좌표가 없는 여행지가 있어요. 해당 장소를 확인한 뒤 최적화해주세요.");}
        for(int i=0;i<n;i++)for(int j=i+1;j<n;j++) {
            double a=Math.pow(Math.sin((coordinates[i][0]-coordinates[j][0])/2),2)
                +Math.cos(coordinates[i][0])*Math.cos(coordinates[j][0])*Math.pow(Math.sin((coordinates[i][1]-coordinates[j][1])/2),2);
            distance[i][j]=distance[j][i]=6371*2*Math.asin(Math.sqrt(Math.min(1,a)));
        }
        var original=new ArrayList<Integer>();for(int i=0;i<n;i++)original.add(i);
        var nearest=new ArrayList<Integer>();boolean[] used=new boolean[n];nearest.add(0);used[0]=true;
        while(nearest.size()<n){int last=nearest.get(nearest.size()-1),next=-1;for(int i=0;i<n;i++)if(!used[i]&&(next<0||distance[last][i]<distance[last][next]))next=i;nearest.add(next);used[next]=true;}
        improve(original,distance);improve(nearest,distance);
        var best=length(nearest,distance)<length(original,distance)-1e-8?nearest:original;
        var result=new ArrayList<JsonObject>();for(int i:best)result.add(places.get(i));return result;
    }
    private static double length(List<Integer> order,double[][] d){double total=0;for(int i=1;i<order.size();i++)total+=d[order.get(i-1)][order.get(i)];return total;}
    private static void improve(List<Integer> order,double[][] d){
        int n=order.size();
        for(int pass=0;pass<100;pass++){
            boolean improved=false;
            for(int i=1;i<n-1;i++)for(int j=i+1;j<n;j++){
                int before=order.get(i-1),start=order.get(i),end=order.get(j);
                double old=d[before][start],replacement=d[before][end];
                if(j+1<n){int after=order.get(j+1);old+=d[end][after];replacement+=d[start][after];}
                if(replacement<old-1e-8){Collections.reverse(order.subList(i,j+1));improved=true;}
            }
            if(!improved)break;
        }
    }
    private SharedTripOrderService(){}
}
