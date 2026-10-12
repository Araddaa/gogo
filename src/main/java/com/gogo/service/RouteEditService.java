package com.gogo.service;
import com.gogo.config.ApiException;
import com.google.gson.*;
import java.util.*;
public final class RouteEditService {
    public static JsonObject apply(JsonObject source,String ids){
        if(ids==null||!ids.matches("[0-9,]{1,250}"))throw new ApiException(400,"여행지를 1~12곳 선택해주세요.");
        Map<Long,JsonElement> allowed=new HashMap<>();for(var p:source.getAsJsonArray("candidates"))allowed.put(p.getAsJsonObject().get("placeId").getAsLong(),p);
        JsonArray chosen=new JsonArray();Set<Long> seen=new HashSet<>();
        for(String id:ids.split(",",-1)){
            long value;try{value=Long.parseLong(id);}catch(RuntimeException e){throw new ApiException(400,"장소 번호를 확인해주세요.");}
            if(!seen.add(value)||!allowed.containsKey(value)||chosen.size()>=12)throw new ApiException(400,"현재 추천 후보에서 서로 다른 1~12곳을 선택해주세요.");
            chosen.add(allowed.get(value).deepCopy());
        }
        // Selection order is not visit order. Retain the recommendation ranking for planning.
        chosen=new JsonArray();for(var p:source.getAsJsonArray("candidates"))if(seen.contains(p.getAsJsonObject().get("placeId").getAsLong()))chosen.add(p.deepCopy());
        var out=source.deepCopy();out.add("candidates",chosen);out.addProperty("manualRouteOrder",false);
        JsonArray selectedIds=new JsonArray();for(var p:chosen)selectedIds.add(p.getAsJsonObject().get("placeId"));out.add("routeSelectedIds",selectedIds);return out;
    }
}
