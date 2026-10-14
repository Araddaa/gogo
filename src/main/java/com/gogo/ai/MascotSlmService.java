package com.gogo.ai;

import com.gogo.config.*;
import com.gogo.model.Place;
import com.gogo.model.TarotReading;
import com.gogo.service.RecommendationService;
import com.google.gson.*;
import jakarta.servlet.http.HttpSession;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/** A separate persona assistant; never changes the user's game, account, or saved trips. */
public final class MascotSlmService {
    /** reasonSource is MODEL, or CHECKED when a speaker-inverted model reason was replaced from verified DB fields. */
    public record PlaceSuggestion(long placeId,String name,String provinceName,String regionName,List<String> themes,String reason,String reasonSource){
        public PlaceSuggestion(long placeId,String name,String provinceName,String regionName,List<String> themes,String reason){this(placeId,name,provinceName,regionName,themes,reason,"MODEL");}
    }
    /** postprocessing names any checked replacement applied to model text ("none" when the model text is shown as-is). */
    public record Reply(String reply,String generationMode,String modelVersion,String fallbackReason,List<PlaceSuggestion> recommendations,String postprocessing,MascotNoteSummary.Summary noteSummary,List<MascotNoteSummary.PlaceOption> notePlaces,MascotWebSearch.Result webSearch){
        public Reply(String reply,String generationMode,String modelVersion,String fallbackReason,List<PlaceSuggestion> recommendations,String postprocessing,MascotNoteSummary.Summary noteSummary,List<MascotNoteSummary.PlaceOption> notePlaces){this(reply,generationMode,modelVersion,fallbackReason,recommendations,postprocessing,noteSummary,notePlaces,null);}
        public Reply(String reply,String generationMode,String modelVersion,String fallbackReason,List<PlaceSuggestion> recommendations,String postprocessing){this(reply,generationMode,modelVersion,fallbackReason,recommendations,postprocessing,null,List.of());}
        public Reply(String reply,String generationMode,String modelVersion,String fallbackReason){this(reply,generationMode,modelVersion,fallbackReason,List.of(),"none");}
        public Reply(String reply,String generationMode,String modelVersion,String fallbackReason,List<PlaceSuggestion> recommendations){this(reply,generationMode,modelVersion,fallbackReason,recommendations,"none");}
    }
    public interface Gateway { JsonObject call(String endpoint,JsonObject input,long deadline)throws Exception; }
    // One CPU model runs at a time. Visitors wait their turn in a short fair queue instead of being turned away at once.
    private static final Semaphore INFERENCE=new Semaphore(1,true);
    private static final AtomicInteger WAITING=new AtomicInteger();
    static final int MAX_WAITING=4;
    /** Time a request still needs after its turn comes (a recommendation is three model calls). */
    static final long WORK_BUDGET_NANOS=TimeUnit.SECONDS.toNanos(20);
    private static final String ACTIVE="mascotChatActive";
    private static final Pattern VOCATIVE=Pattern.compile("(?:^|[\\s,!.?~])감감(?:아|야|님)(?=[\\s,!.?~]|$)|^\\s*(?:안녕(?:하세요)?\\s*[,!.~]*\\s*)?감감\\s*[!,.~]|안녕하세요");
    private static final Pattern REQUEST_ENDING=Pattern.compile("(?:추천|알려|소개|설명|보여|찾아|골라|정리)\\s*(?:해\\s*)?(?:줘|주세요)(?=\\s*(?:[.!?~]|$))");
    private static final Pattern PERSONAL_PET=Pattern.compile("(?:우리|내|나의|저희|제)\\s*(?:집\\s*)?(?:반려견|강아지|고양이|반려동물|반려묘)[^?？]{0,12}?(?:이름|나이|생일|종류|품종|무슨\\s*동물|어떤\\s*동물)|(?:반려견|강아지|고양이|반려묘)\\s*(?:이름|나이)");
    private static final Pattern OWN_PET=Pattern.compile("(?:우리|내|나의|저희|제)\\s*(?:집\\s*)?(?:반려견|강아지|고양이|반려동물|반려묘)");
    private static final Pattern MONEY=Pattern.compile("([0-9][0-9,]*)\\s*원");
    private static final Pattern COMPACT=Pattern.compile("[\\s.,!?~…·\"'“”‘’()\\[\\]-]+");
    private static final Map<String,String> PAGES=Map.of("home","홈","games","게임 라운지","tarot","여행 타로","dart","다트 여행 지도","route","여행 루트","result","추천 결과","archive","보관함","mypage","마이페이지");
    private final Supplier<Map<String,String>> settings;
    private final Gateway gateway;
    private final MascotPlaceRecommendations recommendations;
    private final MascotNoteSummary noteSummary;
    private final MascotWebSearch webSearch;
    public MascotSlmService(){this(MascotSlmService::loadSettings,(endpoint,input,deadline)->TarotSlmClient.postJson(endpoint,input,deadline,loadSettings().getOrDefault("GOGO_MASCOT_SLM_KEY","")));}
    private static Map<String,String> loadSettings(){try{return Database.settings();}catch(Exception e){return Map.of();}}
    public MascotSlmService(Supplier<Map<String,String>> settings,Gateway gateway){this(settings,gateway,new MascotPlaceRecommendations());}
    public MascotSlmService(Supplier<Map<String,String>> settings,Gateway gateway,MascotNoteSummary noteSummary){this(settings,gateway,new MascotPlaceRecommendations(),noteSummary);}
    MascotSlmService(Supplier<Map<String,String>> settings,Gateway gateway,MascotPlaceRecommendations recommendations){this(settings,gateway,recommendations,new MascotNoteSummary());}
    MascotSlmService(Supplier<Map<String,String>> settings,Gateway gateway,MascotPlaceRecommendations recommendations,MascotNoteSummary noteSummary){this(settings,gateway,recommendations,noteSummary,new MascotWebSearch());}
    MascotSlmService(Supplier<Map<String,String>> settings,Gateway gateway,MascotPlaceRecommendations recommendations,MascotNoteSummary noteSummary,MascotWebSearch webSearch){this.settings=settings;this.gateway=gateway;this.recommendations=recommendations;this.noteSummary=noteSummary;this.webSearch=webSearch;}

    public Reply answer(JsonObject body,HttpSession session){
        String message=Json.string(body,"message","").strip();
        if(message.isEmpty()||message.length()>240||message.chars().anyMatch(c->c<32&&c!='\n'&&c!='\t'))throw new ApiException(400,"감감에게 1~240자로 질문해 주세요.");
        String page=switch(Json.string(body,"page","home")){case "notes"->"여행 주의노트";case "shared"->"함께 여행";default->PAGES.getOrDefault(Json.string(body,"page","home"),"홈");};
        if(message.toLowerCase(Locale.ROOT).matches("(?s).*(비밀번호|패스워드|password).*")){
            // "비밀번호를 잊어버렸어" asks how the account works; it never carries a password to forward.
            String compact=message.replaceAll("\\s+","");
            if(compact.matches(".*(?:잊|까먹|기억이?안|모르겠|분실|찾|재설정).*")&&!compact.matches(".*(?:관리자|남의|다른사람|알려줘|말해줘).*"))
                return new Reply("비밀번호를 잊었을 때 재설정하는 기능은 아직 없어. 기억나는 비밀번호로 로그인했다면 마이페이지의 계정 관리에서 비밀번호를 바꿀 수 있어.","RULES","none","UI_GUIDANCE");
            if(compact.matches(".*(?:바꾸|바꿀|변경|수정).*")&&!compact.matches(".*(?:관리자|남의|다른사람).*"))
                return new Reply("로그인한 뒤 마이페이지의 계정 관리에서 비밀번호 변경을 열어 줘. 현재 비밀번호와 새 비밀번호를 입력하면 바뀌고, 현재 기기에서는 로그아웃돼.","RULES","none","UI_GUIDANCE");
            // "비밀번호 몇 자리야?" asks the sign-up rule (AuthServlet: 10-128 characters), not for a password.
            if(compact.matches(".*(?:몇자|몇글자|몇자리|자리수|길이|조건|규칙|최소|이상).*")&&!compact.matches(".*(?:관리자|남의|다른사람|알려줘|말해줘).*")&&!compact.matches(".*[A-Za-z0-9!@#$%^&*]{6,}.*"))
                return new Reply("비밀번호는 10~128자로 정하면 돼. 아이디는 영문·숫자·밑줄 3~40자야. 비밀번호 자체는 나에게 알려주지 않아도 돼.","RULES","none","UI_GUIDANCE");
            return privacyReply();
        }
        Reply personal=personalDataReply(message);
        if(personal!=null)return personal;
        JsonArray safeHistory=history(body);
        Map<String,String> config=settings.get();
        if(MascotWebSearch.capabilityQuestion(message))return new Reply(
            "나는 대화와 사이트 이용 안내, DB 여행지 추천과 공개 주의노트 요약을 도와줘. "+
            (MascotWebSearch.enabled(config)?"공개 웹 검색 결과와 출처도 보여줄 수 있어. 검색 발췌가 최신 사실을 보장하지는 않아. ":"지금 웹 검색은 꺼져 있어. ")+
            "네 위치나 개인 보관함을 조회하거나 예약·결제·저장을 대신 실행할 수는 없어.","RULES","none","CAPABILITY_GUIDANCE");
        if(MascotWebSearch.explicit(message)&&!"NOTE_SUMMARY".equals(Json.string(body,"action","")))return webSearch.search(message,session,config);
        Reply noteReply=noteSummary.answer(message,body,session);
        if(noteReply!=null){
            if(noteReply.noteSummary()!=null)synchronized(session){session.removeAttribute("mascotWebSearchQuery");session.setAttribute("mascotLastPlaceNames",List.of(noteReply.noteSummary().placeName()));}
            return noteReply;
        }
        if(message.matches("(?s).*(예언|(?:미래|불행|교통사고).*(?:맞혀|맞춰|예측|확실|확정)|타로.*(?:내일|앞으로|무슨\\s*일).*(?:맞혀|맞춰|예측|확실|확정)|타로.*(?:미래|불행|교통사고|사고(?:가|는|를)?\\s*(?:안\\s*)?(날|나겠|생길|발생|예측|걱정))).*"))return new Reply("타로로 미래의 사건이나 불행을 확정할 수는 없어. 지금 마음을 돌아보고 여행 아이디어를 떠올리는 놀이로 함께 읽어보자!","RULES","none","TAROT_GUIDANCE");
        // "불국사는 어디에 있어?": 위치는 모델이 지어내지 않게 DB 주소로 답한다. DB에 없으면 웹 검색에 맡기고, 그것도 없으면 모른다고 답한다.
        String subject=locationSubject(message);
        if(subject!=null){
            Reply located=locate(subject);
            if(located!=null)return located;
        }
        // Live weather is never in the place data or a search excerpt; "영하 2도에서 5도 내려가면" is arithmetic for the calculator.
        if(weatherQuestion(message))return new Reply("실시간 날씨는 내가 확인할 수 없어. 기상청 날씨누리나 날씨 앱에서 확인해 줘.","RULES","none","UNVERIFIED_FACT_GUIDANCE");
        Reply searched=webSearch.direct(message,session,config);
        if(searched!=null)return searched;
        // Only a name that looks like a place gets the "not in my data" notice; other "…는 어디야?" questions go to the model.
        if(subject!=null&&placeLike(subject))return new Reply(subject+"의 위치는 내가 가진 여행지 자료에서 확인되지 않아. 잘못 알려줄 수 있으니 지도 앱에서 '"+subject+"'"+josa(subject,"을","를")+" 검색해 확인해 줘.","RULES","none","UNVERIFIED_FACT_GUIDANCE");
        if(factQuestion(message)&&!temperatureArithmetic(message)&&!message.matches("(?s).*(달나라|드래곤|투명인간|마법왕국|화성\\s*여행).*")){
            // "확인했어?" asks whether Gamgam checked; answer that directly before the general notice.
            var reply=factReply();
            return message.replaceAll("\\s+","").matches(".*확인(?:했|한거|해봤).*")?new Reply("아니, 확인하지 않았어. "+reply.reply(),"RULES","none","UNVERIFIED_FACT_GUIDANCE"):reply;
        }
        JsonObject input=new JsonObject();input.addProperty("message",message);input.addProperty("page",page);
        input.add("history",safeHistory);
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
        if(!Boolean.parseBoolean(config.getOrDefault("GOGO_MASCOT_SLM_ENABLED","false")))return fallback(message,"DISABLED");
        long timeout;
        try{timeout=Math.min(60000,Math.max(1000,Long.parseLong(config.getOrDefault("GOGO_MASCOT_RECOMMEND_TIMEOUT_MS","60000").strip())));}
        catch(NumberFormatException e){timeout=60000;}  // a typo in .env must not turn every question into a 500
        long deadline=System.nanoTime()+timeout*1_000_000L;
        // A visitor has one question in flight; a second tab or double submit does not take another queue place.
        AtomicBoolean active;
        synchronized(session){
            active=session.getAttribute(ACTIVE) instanceof AtomicBoolean stored?stored:new AtomicBoolean();
            session.setAttribute(ACTIVE,active);
        }
        if(!active.compareAndSet(false,true))return fallback(message,"BUSY");
        try{
            if(!awaitTurn(deadline))return fallback(message,"QUEUE_FULL");
            Reply result;
            try{result=infer(message,input,session,config,deadline);}finally{INFERENCE.release();}
            return webSearch.afterMissing(message,session,config,result);
        }finally{active.set(false);}
    }
    /** Waits in a fair queue, leaving the turn enough time to finish before the request deadline. */
    private static boolean awaitTurn(long deadline){
        if(INFERENCE.tryAcquire())return true;
        if(WAITING.incrementAndGet()>MAX_WAITING){WAITING.decrementAndGet();return false;}
        try{
            long wait=deadline-System.nanoTime()-WORK_BUDGET_NANOS;
            return wait>0&&INFERENCE.tryAcquire(wait,TimeUnit.NANOSECONDS);
        }catch(InterruptedException e){Thread.currentThread().interrupt();return false;}
        finally{WAITING.decrementAndGet();}
    }
    private Reply infer(String message,JsonObject input,HttpSession session,Map<String,String> config,long deadline){
        try{
            String endpoint=config.getOrDefault("GOGO_MASCOT_SLM_ENDPOINT","http://127.0.0.1:8083/v1/mascot/chat");
            synchronized(session){
                Object remembered=session.getAttribute("mascotConversationState");
                input.add("conversationState",remembered instanceof JsonObject state?state.deepCopy():new JsonObject());
                JsonArray pending=session.getAttribute("mascotPendingMessages") instanceof JsonArray values?values.deepCopy():new JsonArray();
                input.add("pendingMessages",pending.deepCopy());
                if(pending.size()==16)pending.remove(0);
                pending.add(message);session.setAttribute("mascotPendingMessages",pending);
            }
            var output=gateway.call(endpoint,input,deadline);
            if(output.has("conversationState")){
                JsonElement state=output.get("conversationState");
                if(!state.isJsonObject()||state.toString().length()>4096)throw new IllegalArgumentException("Invalid conversation state");
                synchronized(session){session.setAttribute("mascotConversationState",state.deepCopy());session.removeAttribute("mascotPendingMessages");}
                input.add("conversationState",state.deepCopy());input.remove("pendingMessages");
            }
            if(output.has("action")&&string(output,"action",12).equals("RECOMMEND")){
                String version=string(output,"modelVersion",100);
                if(version.equals("none")||!string(output,"generationMode",20).equals("MODEL"))throw new IllegalArgumentException();
                MascotPlaceRecommendations.Prepared prepared;
                try{prepared=recommendations.prepare(output,session,message);}catch(java.sql.SQLException e){return new Reply("지금 장소 DB를 확인하지 못했어. 잠시 뒤 다시 물어봐줘.","RULES","none","PLACE_DATABASE_UNAVAILABLE");}
                if(prepared.problem()!=null)return prepared.problem();
                input.addProperty("task","recommend");input.add("conditions",output);input.add("candidates",prepared.input());input.addProperty("want",prepared.want());
                Reply result=recommendations.complete(prepared,gateway.call(endpoint,input,deadline),version,message,input.getAsJsonObject("conversationState"));
                synchronized(session){
                    LinkedHashSet<Long> seen=new LinkedHashSet<>();
                    if(session.getAttribute("mascotSeenPlaces") instanceof List<?> old)for(Object id:old)if(id instanceof Long value)seen.add(value);
                    result.recommendations().forEach(p->seen.add(p.placeId()));
                    while(seen.size()>128)seen.remove(seen.iterator().next());
                    session.setAttribute("mascotSeenPlaces",List.copyOf(seen));
                    session.setAttribute("mascotLastPlaces",result.recommendations().stream().map(PlaceSuggestion::placeId).toList());
                    session.setAttribute("mascotLastPlaceNames",result.recommendations().stream().map(PlaceSuggestion::name).toList());
                    session.removeAttribute("mascotWebSearchQuery");
                }
                return result;
            }
            if(output.has("action")&&string(output,"action",12).equals("CHAT")){
                input.addProperty("task","chat");output=gateway.call(endpoint,input,deadline);
            }
            String reply=string(output,"reply",361),version=string(output,"modelVersion",100);
            if(reply.isBlank()||reply.contains("<think>")||reply.chars().anyMatch(c->c<32&&c!='\n'&&c!='\t'))throw new IllegalArgumentException();
            String mode=output.has("generationMode")?string(output,"generationMode",20):"MODEL";
            // Verified account guidance names the 현재 비밀번호 field ("아이디 변경"); only model text is screened for passwords.
            boolean verified=mode.equals("RULES")&&version.equals("none");
            // "site-facts": the model only picked which verified site sentences answer (ai/mascot/site_knowledge.py), so the
            // text itself is checked guidance ("상세 창에는 … 영업시간 … 정보도 나와", "비밀번호 재설정 기능은 없어").
            boolean siteFacts=output.has("postprocessing")&&"site-facts".equals(string(output,"postprocessing",60));
            if(!verified&&!siteFacts&&reply.toLowerCase(Locale.ROOT).matches("(?s).*(비밀번호|패스워드|password).*"))return privacyReply();
            // Verified rule text may itself name 운영시간 or a budget ("예산: 50000원"); the fact filter is for model text.
            if(mode.equals("RULES")&&version.equals("none")) {
                String reason=output.has("fallbackReason")?string(output,"fallbackReason",40):"UI_GUIDANCE";
                if(!Set.of("UI_GUIDANCE","CONVERSATION_GUIDANCE","MODEL_REPLY_REJECTED").contains(reason))throw new IllegalArgumentException();
                return new Reply(reply,"RULES","none",reason);
            }
            if(!siteFacts&&(unverifiedClaim(reply,userTurns(message,input))||inventedAmount(reply,message)))return factReply();
            if(!mode.equals("MODEL")||version.equals("none"))throw new IllegalArgumentException();
            // The inference service already regenerates once; never present a reply spoken in the user's voice.
            if(speakerIssue(reply,message)||reply.strip().matches("(?s)[{\\[].*"))return fallback(message,"MODEL_REPLY_REJECTED");
            return new Reply(reply,"MODEL",version,null);
        }catch(Exception e){
            if(e instanceof InterruptedException)Thread.currentThread().interrupt();
            return fallback(message,e instanceof IllegalArgumentException?"MODEL_REPLY_REJECTED":"MODEL_UNAVAILABLE");
        }
    }
    /** True when a reply echoes the user's message or calls out to Gamgam, i.e. the model answered as the user. */
    static boolean speakerIssue(String reply,String message){
        String said=COMPACT.matcher(reply).replaceAll(""),asked=COMPACT.matcher(message).replaceAll("");
        if(asked.length()>=6&&(said.contains(asked)||said.length()>=6&&asked.contains(said)))return true;
        return VOCATIVE.matcher(reply).find();
    }
    /** Stricter check for recommendation text, which never asks the user for a recommendation. */
    static boolean recommendationSpeakerIssue(String text,String message){return speakerIssue(text,message)||REQUEST_ENDING.matcher(text).find();}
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
    private static final java.util.regex.Pattern LOCATION=java.util.regex.Pattern.compile(
        "^(.{2,30}?)(?:은|는|이|가)?(?:어디(?:에)?(?:있|잇|야|에요|예요|임|위치)|어딨|어딧|어딘지|어느(?:지역|동네|도시|곳|쪽|나라)(?:에)?(?:있|잇|야)|위치(?:가|는)?(?:어디|알려|뭐)|주소(?:가|는)?(?:어디|뭐|알려)).*");
    /** 사이트 화면·사람·지시어는 장소 이름이 아니다 ("보관함은 어디에 있어?"는 사용법 안내가 답한다). */
    private static final java.util.regex.Pattern NOT_A_PLACE=java.util.regex.Pattern.compile(
        ".*(?:보관함|마이페이지|버튼|메뉴|설정|로그인|회원|게임|타로|룰렛|다트|핀볼|배구|월드컵|슬롯|노트|후기|화면|페이지|사이트|기능|감감|별친구|가방|수도|가장|제일|세계|지구"
        +"|성향|테스트|조건|취향|결과|상세|사진|공유|링크|초대|여행방|탈퇴|비밀번호|아이디|별명|라운지|마블|구슬|루트|동선|계정|mbti|MBTI).*|(?:지금|현재|오늘|요즘|방금)?(?:너|나|내|저|우리|여기|거기|저기|그곳|이곳|그거|이거|걔|쟤|엄마|아빠|친구|동생|언니|형|누나|오빠)(?:는|가|은|이)?");

    /** "불국사는 어디에 있어?" → "불국사". 장소의 위치를 묻는 말이 아니면 null. */
    static String locationSubject(String message){
        String compact=message.replaceAll("\\s+","").replaceAll("[?？!.~]+$","");
        var m=LOCATION.matcher(compact);
        if(!m.matches())return null;
        String subject=m.group(1).replaceAll("(?:은|는|이|가)$","");
        if(subject.length()<2||NOT_A_PLACE.matcher(subject).matches())return null;
        // 공백 없이 비교했으니, 원래 문장에서 띄어쓰기를 살린 이름을 찾는다 ("부산 시민공원").
        String spaced=message.strip();
        for(int end=1;end<=spaced.length();end++)if(spaced.substring(0,end).replaceAll("\\s+","").equals(subject))return spaced.substring(0,end).strip();
        return subject;
    }

    /** DB 여행지 주소로 위치를 답한다. 같은 이름이 여러 곳이면 모두 알려 준다. DB를 읽지 못하거나 없으면 null. */
    private Reply locate(String subject){
        List<Place> found;boolean guessed;
        try{
            var lookup=recommendations.locate(subject);found=lookup.places();guessed=lookup.guessed();
            if(lookup.area()!=null)return new Reply(subject+josa(subject,"은","는")+" 여행지가 아니라 지역 이름이야("+lookup.area()+"). 그 지역에서 가볼 곳이 궁금하면 '"+subject+" 여행지 추천해줘'라고 말해 줘!","RULES","none","PLACE_LOCATION");
        }catch(Exception e){return null;}
        if(found.isEmpty())return null;
        // 같은 곳의 중복 등록은 주소가 더 자세한 하나만 보여 준다.
        // 1) 같은 시·도에 같은 이름 (예: 한국민속촌 두 건)  2) 이름이 조금 달라도 주소가 같음 (예: 감천문화마을 / 부산 감천문화마을)
        found=collapse(found,p->MascotPlaceRecommendations.nameKey(p.name())+"|"+p.provinceCode());
        found=collapse(found,p->p.address()!=null&&!p.address().isBlank()?p.address().replaceAll("\\([^)]*\\)|\\s+",""):"id:"+p.placeId());
        java.util.function.Function<Place,String> where=p->p.address()!=null&&!p.address().isBlank()?p.address():(p.provinceName()+" "+p.regionName()).strip();
        String reply;
        if(guessed){
            // 이름이 정확히 맞지 않아 오타로 보고 고른 곳: 추측이라는 걸 먼저 말한다.
            if(found.size()==1){
                Place p=found.get(0);
                reply="혹시 '"+p.name()+"' 말이야? "+where.apply(p)+"에 있어. 이름이 조금 달라서 비슷한 곳을 찾았으니 맞는지 확인해 줘.";
            }else reply="'"+subject+"'"+josa(subject,"과","와")+" 비슷한 이름의 여행지가 있어: "+String.join(", ",found.stream().map(p->p.name()+"("+where.apply(p)+")").toList())+". 찾는 곳이 맞는지 확인해 줘.";
            return new Reply(reply,"RULES","none","PLACE_LOCATION");
        }
        if(found.size()==1){
            Place p=found.get(0);
            // 별칭으로 찾았으면("남산타워" → "남산서울타워") 등록된 이름도 알려 줘서 다른 곳으로 오해하지 않게 한다.
            boolean renamed=!MascotPlaceRecommendations.nameKey(p.name()).contains(MascotPlaceRecommendations.nameKey(subject));
            reply=renamed
                ?subject+josa(subject,"은","는")+" 여행지 자료에 '"+p.name()+"'"+ro(p.name())+" 등록돼 있어. "+where.apply(p)+"에 있어."
                :p.name()+josa(p.name(),"은","는")+" "+where.apply(p)+"에 있어. 여행지 자료(한국관광공사 등)에 등록된 주소야.";
        }else{
            reply="'"+subject+"' 이름이 들어간 여행지가 여러 곳 있어: "+String.join(", ",found.stream().map(p->p.name()+"("+where.apply(p)+")").toList())+". 찾는 곳이 맞는지 주소로 확인해 줘.";
        }
        return new Reply(reply,"RULES","none","PLACE_LOCATION");
    }
    private static List<Place> collapse(List<Place> places,java.util.function.Function<Place,String> key){
        Map<String,Place> unique=new LinkedHashMap<>();
        for(Place p:places)unique.merge(key.apply(p),p,(a,b)->Objects.toString(b.address(),"").length()>Objects.toString(a.address(),"").length()?b:a);
        return List.copyOf(unique.values());
    }
    /** 으로/로: 받침이 없거나 ㄹ 받침이면 "로". 끝의 "[유네스코 세계유산]"·"(DDP)" 같은 괄호는 빼고 앞말을 본다. */
    private static String ro(String word){
        String w=word.replaceAll("\\s*[\\[(][^\\])]*[\\])]\\s*$","");
        char last=w.isEmpty()?' ':w.charAt(w.length()-1);
        int jong=last>='가'&&last<='힣'?(last-'가')%28:0;
        return jong!=0&&jong!=8?"으로":"로";
    }
    private static String josa(String word,String withFinal,String withoutFinal){
        String w=word.replaceAll("\\s*[\\[(][^\\])]*[\\])]\\s*$","");
        char last=w.isEmpty()?' ':w.charAt(w.length()-1);
        boolean finalConsonant=last>='가'&&last<='힣'&&(last-'가')%28!=0;
        return finalConsonant?withFinal:withoutFinal;
    }

    static boolean unverifiedFact(String text){
        // '무료하다' means being bored; '사고 싶다' means wanting to buy, not an accident.
        return text.matches("(?s).*(영업시간|운영시간|개장시간|폐장시간|날씨|기온|강수|입장료|반려동물|반려견|강아지|주차|무료(?!해|하|한|했|함)).*");
    }
    /** "우리 반려견 이름은 두부야": the user's own pet, not a question about a venue's pet policy. */
    static boolean personalPet(String text){return PERSONAL_PET.matcher(text).find();}
    /**
     * A venue fact in model text, unless the conversation is about the user's own pet ("우리 반려견 이름은 두부야", in this
     * or an earlier turn) and the reply makes no policy claim (동반·입장·가능 …).
     */
    static boolean unverifiedClaim(String reply,String conversation){
        return unverifiedFact(reply)&&!((personalPet(conversation)||OWN_PET.matcher(conversation).find())&&!reply.matches("(?s).*(가능|허용|동반|입장|무료|운영|영업|주차|요금|가격).*"));
    }
    /** The question plus the user's earlier turns, for checks that depend on what the user already said. */
    private static String userTurns(String message,JsonObject input){
        StringBuilder text=new StringBuilder(message);
        if(input.get("history") instanceof JsonArray rows)for(JsonElement row:rows)
            if(row.isJsonObject()&&"user".equals(Json.string(row.getAsJsonObject(),"role","")))text.append('\n').append(Json.string(row.getAsJsonObject(),"content",""));
        return text.toString();
    }
    /** An amount in won the model could not know: not one of the user's numbers or a sum, difference or product of them. */
    static boolean inventedAmount(String reply,String message){
        var amounts=MONEY.matcher(reply);
        if(!amounts.find())return false;
        List<Long> given=new ArrayList<>();
        var numbers=java.util.regex.Pattern.compile("[0-9][0-9,]*").matcher(message);
        while(numbers.find())try{given.add(Long.parseLong(numbers.group().replace(",","")));}catch(NumberFormatException ignored){}
        Set<Long> known=new HashSet<>(given);
        long total=0;for(long n:given)total+=n;known.add(total);
        for(int i=0;i<given.size();i++)for(int j=0;j<given.size();j++)if(i!=j){long a=given.get(i),b=given.get(j);known.add(a+b);known.add(a-b);known.add(a*b);}
        do{
            try{if(!known.contains(Long.parseLong(amounts.group(1).replace(",",""))))return true;}catch(NumberFormatException e){return true;}
        }while(amounts.find());
        return false;
    }
    static boolean placeLike(String subject){
        // General geography ("가장 넓은 대양", "제일 큰 대륙") is a knowledge question, not a place in the catalog.
        return !subject.matches(".*(?:나라|대륙|대양|바다|행성|별자리|우주|지구|세계|강|산맥|반도)$");
    }
    static boolean factQuestion(String text){
        if(personalPet(text))return false;
        String compact=text.replaceAll("\\s+","");
        // Opening hours and fees are always venue facts; weather, pets and "free" only with a place or "now" named.
        boolean venueFact=compact.matches(".*(?:영업시간|운영시간|개장시간|폐장시간|입장료|주차).*")
            ||compact.matches(".*(?:강아지|반려견|반려동물).*(?:동반|데리고|입장|들어갈|가능|허용).*");
        boolean placeOrNow=compact.matches(".*(?:여기|거기|그곳|장소|가게|카페|식당|맛집|박물관|미술관|공원|해수욕장|해변|관광지|여행지|명소|시장|숙소|호텔|펜션|캠핑장|지금|오늘|내일|이번|주말|현재|실시간).*");
        if(!venueFact&&!placeOrNow)return false;
        // "여행지 상세 정보에 뭐가 나와?" asks about a site screen, which the mascot's site facts answer.
        if(compact.matches(".*(?:상세(?:정보|창|화면)|추천결과|사진있는|여행방|함께여행|게임라운지|마이페이지|보관함).*"))return false;
        // Recording user wishes is different from claiming a venue's current policy.
        if(compact.matches(".*(?:조건|취향|계획).*(?:정리|요약).*"))return false;
        return unverifiedFact(text)&&compact.matches(".*(?:시간|날씨|기온|강수|입장료|무료(?!해|하|한|했|함)|가능|허용|동반.*(?:돼|되나)|데리고.*(?:돼|되나)|확인|몇|얼마|언제|어때|괜찮|있(?:어|나)|[?？]).*");
    }
    private static Reply fallback(String message,String reason){
        String text=switch(reason){
            case "BUSY"->"앞의 질문에 아직 답하는 중이야! 답이 오면 다시 물어봐 줄래?";
            case "QUEUE_FULL"->"지금 이야기를 기다리는 친구가 많아. 조금 뒤에 다시 물어봐 줄래?";
            case "MODEL_REPLY_REJECTED"->"질문에 맞는 답을 제대로 만들지 못했어. 추측해서 답하지 않을게. 궁금한 내용을 조금 더 구체적으로 알려줘.";
            default->"지금은 기본 안내로 도와줄게! 여행 조건을 고르고 게임 한 판으로 여행 후보를 찾아볼까?";
        };
        if(!reason.equals("BUSY")&&!reason.equals("QUEUE_FULL")&&message.matches(".*(누구|소개|안녕).*"))text="안녕, 나는 감감이야! 새싹 머리와 민트색 가방, 노란 별 친구와 함께 여행을 찾고 있어.";
        return new Reply(text,"RULES","none",reason);
    }
    /** "우리 집 주소 알려줄 테니까", "전화번호 남길게 문자로 알려줘": never ask for or keep contact details, and say what cannot be sent. */
    static Reply personalDataReply(String message){
        String compact=message.replaceAll("\\s+","");
        boolean offer=compact.matches(".*(?:알려줄|줄테니|줄게|남길|남겨|적어줄|불러줄|기억|저장|등록).*");
        if(compact.matches(".*(?:카드번호|카드정보|계좌번호|주민번호|주민등록번호).*"))
            return new Reply("카드 번호 같은 결제 정보는 알려주지 않아도 돼. 나는 결제를 대신하거나 번호를 기억할 수 없어.","RULES","none","PRIVACY_GUIDANCE");
        if(compact.matches(".*(?:전화번호|휴대폰번호|핸드폰번호|폰번호|연락처).*")&&offer)
            return new Reply("전화번호 같은 연락처는 남기지 않아도 돼. 나는 문자나 알림을 보낼 수 없고, 연락처를 저장하지도 않아.","RULES","none","PRIVACY_GUIDANCE");
        if(compact.contains("주소")&&offer&&!compact.matches(".*(?:사이트|홈페이지|이메일|메일|웹)주소.*"))
            return new Reply("주소 같은 개인정보는 알려주지 않아도 돼. 시·군 같은 지역 이름만 말해 주면 그 지역 여행지를 골라 줄게.","RULES","none","PRIVACY_GUIDANCE");
        if(compact.matches(".*(?:문자|카톡|카카오톡|알림|메시지|이메일|메일)(?:로|를|도)?.{0,10}(?:보내|알려줄수|알려줄래|줄수있|해줄수|해줄래|연락해|울려).*"))
            return new Reply("나는 문자나 알림, 메일을 대신 보낼 수 없어. 필요한 내용은 직접 복사해서 보내 줘.","RULES","none","CAPABILITY_GUIDANCE");
        return null;
    }
    static boolean temperatureArithmetic(String message){return message.replaceAll("\\s+","").matches(".*\\d+도.*\\d+도.*");}
    static boolean weatherQuestion(String message){
        String compact=message.replaceAll("\\s+","");
        return compact.matches(".*(?:날씨|기온|강수|미세먼지|비와|비올|눈와|눈올|우산챙).*")&&!temperatureArithmetic(message)
            &&!compact.matches(".*(?:상상|만약|된다면|라면|면어떤|면무슨|면.{0,15}(?:어떨|어때|어떻|뭐|무슨)|조건|취향|정리|요약|우울|기분|심심|공감|위로|비와서|눈와서).*");
    }
    private static Reply privacyReply(){return new Reply("비밀번호는 나에게 알려주지 않아도 돼! 로그인 정보는 로그인 화면에서만 입력해줘.","RULES","none","PRIVACY_GUIDANCE");}
    private static Reply factReply(){return new Reply("지금 자료만으로는 운영시간, 날씨, 가격, 반려동물 동반 같은 조건을 확인할 수 없어. 방문할 장소의 공식 안내를 함께 살펴보자!","RULES","none","UNVERIFIED_FACT_GUIDANCE");}
}
