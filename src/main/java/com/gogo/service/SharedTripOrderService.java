package com.gogo.service;

import com.gogo.config.ApiException;
import com.google.gson.JsonObject;
import java.util.*;

/** Geographic ordering only: preserve each day's first stop and never increase its distance. */
final class SharedTripOrderService {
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
