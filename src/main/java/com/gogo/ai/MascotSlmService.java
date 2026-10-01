package com.gogo.ai;

import com.gogo.config.*;
import com.gogo.model.TarotReading;
import com.gogo.service.RecommendationService;
import com.google.gson.*;
import jakarta.servlet.http.HttpSession;
import java.util.*;
import java.util.concurrent.Semaphore;
import java.util.function.Supplier;

/** A separate persona assistant; never changes the user's game, account, or saved trips. */
public final class MascotSlmService {
    public record PlaceSuggestion(long placeId,String name,String provinceName,String regionName,List<String> themes,String reason){}
    public record Reply(String reply,String generationMode,String modelVersion,String fallbackReason,List<PlaceSuggestion> recommendations){
        public Reply(String reply,String generationMode,String modelVersion,String fallbackReason){this(reply,generationMode,modelVersion,fallbackReason,List.of());}
    }
    public interface Gateway { JsonObject call(String endpoint,JsonObject input,long deadline)throws Exception; }
    private static final Semaphore INFERENCE=new Semaphore(1);
    private static final Map<String,String> PAGES=Map.of("home","홈","games","게임 라운지","tarot","여행 타로","dart","다트 여행 지도","route","여행 루트","result","추천 결과","archive","보관함","mypage","마이페이지");
    private final Supplier<Map<String,String>> settings;
    private final Gateway gateway;
    private final MascotPlaceRecommendations recommendations;
    public MascotSlmService(){this(()->{try{return Database.settings();}catch(Exception e){return Map.of();}},TarotSlmClient::postJson);}
    public MascotSlmService(Supplier<Map<String,String>> settings,Gateway gateway){this(settings,gateway,new MascotPlaceRecommendations());}
    MascotSlmService(Supplier<Map<String,String>> settings,Gateway gateway,MascotPlaceRecommendations recommendations){this.settings=settings;this.gateway=gateway;this.recommendations=recommendations;}

    public Reply answer(JsonObject body,HttpSession session){
        String message=Json.string(body,"message","").strip();
        if(message.isEmpty()||message.length()>240||message.chars().anyMatch(c->c<32&&c!='\n'&&c!='\t'))throw new ApiException(400,"감감에게 1~240자로 질문해 주세요.");
        String page=PAGES.getOrDefault(Json.string(body,"page","home"),"홈");
        if(message.toLowerCase(Locale.ROOT).matches("(?s).*(비밀번호|패스워드|password).*"))return privacyReply();
        if(message.matches("(?s).*(예언|미래|불행|교통사고|사고(?:가|는|를)?\\s*(?:안\\s*)?(날|나겠|생길|발생|예측|걱정)).*"))return new Reply("타로로 미래의 사건이나 불행을 확정할 수는 없어. 지금 마음을 돌아보고 여행 아이디어를 떠올리는 놀이로 함께 읽어보자!","RULES","none","TAROT_GUIDANCE");
        if(unverifiedFact(message))return factReply();
        JsonObject input=new JsonObject();input.addProperty("message",message);input.addProperty("page",page);
        input.add("history",history(body));
        input.addProperty("task","understand");
        // Snapshot only revealed cards and candidates, never passwords, account identity, or hidden cards.
        synchronized(session){
            if(message.matches(".*(타로|카드|역방향|정방향).*")){
                Object reading=session.getAttribute(TarotReading.SESSION_KEY);
                if(reading instanceof TarotReading tarot&&tarot.isComplete())input.add("cards",Json.GSON.toJsonTree(TarotSlmService.snapshot(tarot)));
            }
            if(message.matches(".*(추천|장소|여행지|결과).*")){
                Object last=session.getAttribute("lastRecommendation");
                if(last instanceof RecommendationService.Result result){
                    var places=result.candidates().stream().limit(3).map(p->Map.of("name",p.name(),"provinceName",p.provinceName(),"regionName",p.regionName(),"themes",p.themes())).toList();
                    input.add("places",Json.GSON.toJsonTree(places));
                }
            }
        }
        Map<String,String> config=settings.get();
        if(!Boolean.parseBoolean(config.getOrDefault("GOGO_MASCOT_SLM_ENABLED","false")))return fallback(message,"DISABLED");
        if(!INFERENCE.tryAcquire())return fallback(message,"BUSY");
        try{
            long timeout=Math.min(60000,Math.max(1000,Long.parseLong(config.getOrDefault("GOGO_MASCOT_RECOMMEND_TIMEOUT_MS","60000"))));
            long deadline=System.nanoTime()+timeout*1_000_000L;String endpoint=config.getOrDefault("GOGO_MASCOT_SLM_ENDPOINT","http://127.0.0.1:8083/v1/mascot/chat");
            var output=gateway.call(endpoint,input,deadline);
            if(output.has("action")&&string(output,"action",12).equals("RECOMMEND")){
                String version=string(output,"modelVersion",100);
                if(version.equals("none")||!string(output,"generationMode",20).equals("MODEL"))throw new IllegalArgumentException();
                MascotPlaceRecommendations.Prepared prepared;
                try{prepared=recommendations.prepare(output,session);}catch(java.sql.SQLException e){return new Reply("지금 장소 DB를 확인하지 못했어. 잠시 뒤 다시 물어봐줘.","RULES","none","PLACE_DATABASE_UNAVAILABLE");}
                if(prepared.problem()!=null)return prepared.problem();
                input.addProperty("task","recommend");input.add("conditions",output);input.add("candidates",prepared.input());
                return recommendations.complete(prepared,gateway.call(endpoint,input,deadline),version);
            }
            if(output.has("action")&&string(output,"action",12).equals("CHAT")){
                input.addProperty("task","chat");output=gateway.call(endpoint,input,deadline);
            }
            String reply=string(output,"reply",361),version=string(output,"modelVersion",100);
            if(reply.isBlank()||reply.contains("<think>")||reply.chars().anyMatch(c->c<32&&c!='\n'&&c!='\t'))throw new IllegalArgumentException();
            if(reply.toLowerCase(Locale.ROOT).matches("(?s).*(비밀번호|패스워드|password).*"))return privacyReply();
            if(unverifiedFact(reply)||reply.matches("(?s).*[0-9]+원.*"))return factReply();
            String mode=output.has("generationMode")?string(output,"generationMode",20):"MODEL";
            if(mode.equals("RULES")&&version.equals("none"))return new Reply(reply,"RULES","none","UI_GUIDANCE");
            if(!mode.equals("MODEL")||version.equals("none"))throw new IllegalArgumentException();
            return new Reply(reply,"MODEL",version,null);
        }catch(Exception e){
            if(e instanceof InterruptedException)Thread.currentThread().interrupt();
            return fallback(message,"MODEL_UNAVAILABLE");
        }finally{INFERENCE.release();}
    }
    private static JsonArray history(JsonObject body){
        JsonArray out=new JsonArray();if(!body.has("history"))return out;
        if(!body.get("history").isJsonArray()||body.getAsJsonArray("history").size()>6)throw new ApiException(400,"대화 길이를 확인해 주세요.");
        for(JsonElement item:body.getAsJsonArray("history")){
            if(!item.isJsonObject())throw new ApiException(400,"대화 형식을 확인해 주세요.");
            JsonObject row=item.getAsJsonObject();String role=Json.string(row,"role","");
            if(!Set.of("user","assistant").contains(role))throw new ApiException(400,"대화 역할을 확인해 주세요.");
            String content;
            try{content=string(row,"content",361);}catch(Exception e){throw new ApiException(400,"대화 내용을 확인해 주세요.");}
            if(content.toLowerCase(Locale.ROOT).matches("(?s).*(비밀번호|패스워드|password).*"))continue;
            JsonObject safe=new JsonObject();safe.addProperty("role",role);safe.addProperty("content",content);out.add(safe);
        }
        return out;
    }
    private static String string(JsonObject object,String key,int max){
        var value=object.get(key);if(value==null||!value.isJsonPrimitive()||!value.getAsJsonPrimitive().isString())throw new IllegalArgumentException();
        String text=value.getAsString();if(text.length()>max)throw new IllegalArgumentException();return text;
    }
    static boolean unverifiedFact(String text){
        // '무료하다' means being bored; '사고 싶다' means wanting to buy, not an accident.
        return text.matches("(?s).*(영업시간|입장료|반려동물|주차|무료(?!해|하|한|했|함)).*");
    }
    private static Reply fallback(String message,String reason){
        String text=reason.equals("BUSY")?"잠깐 다른 이야기를 듣고 있어! 조금 뒤에 다시 물어봐 줄래?":"지금은 기본 안내로 도와줄게! 여행 조건을 고르고 게임 한 판으로 여행 후보를 찾아볼까?";
        if(!reason.equals("BUSY")&&message.matches(".*(누구|소개|안녕).*"))text="안녕, 나는 감감이야! 새싹 머리와 민트색 가방, 노란 별 친구와 함께 여행을 찾고 있어.";
        return new Reply(text,"RULES","none",reason);
    }
    private static Reply privacyReply(){return new Reply("비밀번호는 나에게 알려주지 않아도 돼! 로그인 정보는 로그인 화면에서만 입력해줘.","RULES","none","PRIVACY_GUIDANCE");}
    private static Reply factReply(){return new Reply("지금 자료만으로는 영업시간, 가격, 반려동물 동반 같은 조건을 확인할 수 없어. 방문할 장소의 공식 안내를 함께 살펴보자!","RULES","none","UNVERIFIED_FACT_GUIDANCE");}
}
