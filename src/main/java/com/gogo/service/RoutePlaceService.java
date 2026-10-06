package com.gogo.service;
import com.gogo.config.*;
import com.gogo.model.Place;
import com.google.gson.*;
import java.util.*;

/** Catalog-backed search and trusted conversion for custom routes. No client coordinates are accepted. */
public final class RoutePlaceService {
    public static List<Place> search(List<Place> catalog,String query){
        String q=query==null?"":query.strip().toLowerCase(Locale.ROOT);
        if(q.length()<2||q.length()>80)throw new ApiException(400,"검색어를 2~80자로 입력해주세요.");
        String[] words=q.split("\\s+");
        return catalog.stream().filter(p->{String text=(p.name()+" "+p.address()+" "+p.provinceName()+" "+p.regionName()).toLowerCase(Locale.ROOT);return Arrays.stream(words).allMatch(text::contains);})
            .sorted(Comparator.comparingInt((Place p)->p.name().equalsIgnoreCase(q)?0:p.name().toLowerCase(Locale.ROOT).startsWith(q)?1:2).thenComparing(Place::name).thenComparingLong(Place::placeId)).limit(20).toList();
    }
    public static JsonObject candidate(Place p){
        var source=new LinkedHashMap<String,String>();source.put("sourceCode",p.sourceCode());source.put("externalId",p.externalId());
        var candidate=new RecommendationService.Candidate(p.placeId(),p.regionId(),p.regionName(),p.provinceCode(),p.provinceName(),p.name(),p.address(),p.latitude(),p.longitude(),p.themes(),null,List.of(),source,p.tagMappingVersion(),p.imageUrl(),p.imageCopyrightCode());
        return Json.GSON.toJsonTree(candidate).getAsJsonObject();
    }
    public static JsonObject expand(JsonObject source,String ids,List<Place> catalog){
        if(ids==null||!ids.matches("[0-9,]{1,250}"))throw new ApiException(400,"여행지를 1~12곳 선택해주세요.");
        var requested=new LinkedHashSet<Long>();for(String raw:ids.split(",",-1)){long id;try{id=Long.parseLong(raw);}catch(RuntimeException e){throw new ApiException(400,"장소 번호를 확인해주세요.");}if(id<1||!requested.add(id)||requested.size()>12)throw new ApiException(400,"서로 다른 여행지 1~12곳을 선택해주세요.");}
        var out=source.deepCopy();var present=new HashSet<Long>();for(var p:out.getAsJsonArray("candidates"))present.add(p.getAsJsonObject().get("placeId").getAsLong());
        var found=new HashMap<Long,Place>();for(Place p:catalog)if(requested.contains(p.placeId()))found.put(p.placeId(),p);
        for(long id:requested)if(!present.contains(id)){Place p=found.get(id);if(p==null)throw new ApiException(400,"추가한 여행지를 찾을 수 없어요. 다시 검색해주세요.");out.getAsJsonArray("candidates").add(candidate(p));}
        return out;
    }
    public static void merge(JsonObject source,JsonArray extras){
        var ids=new HashSet<Long>();for(var p:source.getAsJsonArray("candidates"))ids.add(p.getAsJsonObject().get("placeId").getAsLong());
        for(var p:extras)if(ids.add(p.getAsJsonObject().get("placeId").getAsLong()))source.getAsJsonArray("candidates").add(p.deepCopy());
    }
    private RoutePlaceService(){}
}
