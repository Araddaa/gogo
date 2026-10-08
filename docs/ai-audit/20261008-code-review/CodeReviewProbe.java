package com.gogo.ai;

import com.gogo.model.Place;
import com.google.gson.*;
import jakarta.servlet.http.HttpSession;
import java.lang.reflect.Proxy;
import java.util.*;

public class CodeReviewProbe {
    public static void main(String[] args) {
        Map<String,Object> stored=new HashMap<>();
        JsonObject state=JsonParser.parseString("{\"지역\":\"부산\",\"접근성\":\"계단 피하기\"}").getAsJsonObject();
        stored.put("mascotConversationState",state);
        HttpSession session=(HttpSession)Proxy.newProxyInstance(HttpSession.class.getClassLoader(),new Class<?>[]{HttpSession.class},(p,m,a)->{
            return switch(m.getName()) {
                case "getAttribute"->stored.get(a[0]);
                case "setAttribute"->{stored.put((String)a[0],a[1]);yield null;}
                case "removeAttribute"->{stored.remove(a[0]);yield null;}
                default->null;
            };
        });
        var place=new Place(4,1,"부산","26","부산","부산식당","부산 해운대구",35,129,"TEST","4","V1",List.of("FOOD"),"39",null,null);
        var catalog=new MascotPlaceRecommendations(()->List.of(place));
        var plan=MascotPlaceRecommendationsTest.plan("부산","FOOD","RESTAURANT");
        plan.add("conversationState",state.deepCopy());
        var service=new MascotSlmService(()->Map.of("GOGO_MASCOT_SLM_ENABLED","true"),(endpoint,input,deadline)->{
            if(input.get("task").getAsString().equals("understand"))return plan;
            if(!input.getAsJsonObject("conversationState").has("접근성"))throw new AssertionError("missing stored state");
            return MascotPlaceRecommendationsTest.selection(4);
        },catalog);
        var answer=service.answer(MascotSlmServiceTest.body("그 조건으로 음식점 추천해줘."),session);
        if(answer.recommendations().size()!=1)throw new AssertionError(answer);
        if(answer.postprocessing().contains("accessibility-unverified"))throw new AssertionError("finding no longer reproduces");
        JsonObject evidence=new JsonObject();
        evidence.addProperty("type","Java service with fixture catalog and fixture model gateway");
        evidence.add("savedState",state);
        evidence.addProperty("question","그 조건으로 음식점 추천해줘.");
        evidence.addProperty("reply",answer.reply());
        evidence.addProperty("postprocessing",answer.postprocessing());
        System.out.println(evidence);
    }
}
