package com.gogo.service;

import com.gogo.config.ApiException;
import com.gogo.config.Json;
import com.google.gson.JsonObject;

public final class ReviewService {
    public record Draft(long placeId,int rating,String title,String content) {}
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
        return new Draft(Json.positiveId(body,"placeId"),(int)rating,text(body,"title",1,80),text(body,"content",1,1000));
    }
    public static String order(String sort){
        return switch(sort){case "latest"->"r.UPDATED_AT DESC,r.REVIEW_ID DESC";case "high"->"r.RATING DESC,r.UPDATED_AT DESC,r.REVIEW_ID DESC";case "low"->"r.RATING ASC,r.UPDATED_AT DESC,r.REVIEW_ID DESC";default->throw new ApiException(400,"후기 정렬을 확인해주세요.");};
    }
    private ReviewService(){}
}
