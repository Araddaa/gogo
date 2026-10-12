package com.gogo.service;

import com.gogo.config.ApiException;
import com.gogo.config.Json;
import com.google.gson.JsonObject;

public final class ReviewService {
    public static final java.util.Map<String,String> TIP_TAGS;
    static {var tags=new java.util.LinkedHashMap<>(TravelNoteService.TAGS);tags.put("PHOTO","사진 명소");tags.put("BEST_TIME","좋은 시간대");tags.put("LOCAL_TIP","현지 꿀팁");TIP_TAGS=java.util.Collections.unmodifiableMap(tags);}
    public record Tip(java.time.LocalDate visitDate,String content,java.util.List<String> tags) {}
    public record Draft(long placeId,int rating,String title,String content,Tip tip,boolean tipProvided) {
        public Draft(long placeId,int rating,String title,String content){this(placeId,rating,title,content,null,false);}
    }
    public static String text(JsonObject body,String key,int min,int max){
        var value=body.get(key);
        if(value==null||!value.isJsonPrimitive()||!value.getAsJsonPrimitive().isString())throw new ApiException(400,"후기 내용을 확인해주세요.");
        String text=value.getAsString().strip();
        if(text.length()<min||text.length()>max||text.codePoints().anyMatch(c->Character.isISOControl(c)&&c!='\n'&&c!='\r'&&c!='\t'))throw new ApiException(400,"입력 길이를 확인해주세요: "+key);
        return text;
    }
    public static Draft draft(JsonObject body){
        long rating=Json.positiveId(body,"rating");
        if(rating>5)throw new ApiException(400,"별점은 1~5점으로 선택해주세요.");
        Tip tip=null;
        if(body.has("tip")&&!body.get("tip").isJsonNull()){
            if(!body.get("tip").isJsonObject())throw new ApiException(400,"여행 팁 내용을 확인해주세요.");
            var value=body.getAsJsonObject("tip");String content=text(value,"content",1,2000);java.time.LocalDate date=null;
            if(value.has("visitDate")&&!value.get("visitDate").isJsonNull()){
                String raw=text(value,"visitDate",0,10);if(!raw.isEmpty())try{date=java.time.LocalDate.parse(raw);if(date.isBefore(java.time.LocalDate.of(1900,1,1))||date.isAfter(java.time.LocalDate.now(TravelNoteService.ZONE)))throw new IllegalArgumentException();}catch(RuntimeException e){throw new ApiException(400,"실제 방문일은 1900년 이후부터 오늘까지 선택해주세요.");}
            }
            var tags=new java.util.LinkedHashSet<String>();var selected=value.get("tags");
            if(selected==null||!selected.isJsonArray()||selected.getAsJsonArray().size()>TIP_TAGS.size())throw new ApiException(400,"여행 팁 태그를 확인해주세요.");
            for(var tag:selected.getAsJsonArray())if(!tag.isJsonPrimitive()||!tag.getAsJsonPrimitive().isString()||!TIP_TAGS.containsKey(tag.getAsString())||!tags.add(tag.getAsString()))throw new ApiException(400,"여행 팁 태그를 중복 없이 선택해주세요.");
            tip=new Tip(date,content,java.util.List.copyOf(tags));
        }
        return new Draft(Json.positiveId(body,"placeId"),(int)rating,text(body,"title",1,80),text(body,"content",1,1000),tip,body.has("tip"));
    }
    public static String order(String sort){
        return switch(sort){case "latest"->"r.UPDATED_AT DESC,r.REVIEW_ID DESC";case "high"->"r.RATING DESC,r.UPDATED_AT DESC,r.REVIEW_ID DESC";case "low"->"r.RATING ASC,r.UPDATED_AT DESC,r.REVIEW_ID DESC";default->throw new ApiException(400,"후기 정렬을 확인해주세요.");};
    }
    private ReviewService(){}
}
