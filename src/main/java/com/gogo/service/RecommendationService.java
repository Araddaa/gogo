package com.gogo.service;

import com.gogo.ai.TarotSlmService;
import com.gogo.config.*;
import com.gogo.model.*;
import com.gogo.repository.*;
import com.google.gson.*;
import jakarta.servlet.http.HttpSession;
import java.sql.SQLException;
import java.util.*;

public final class RecommendationService {
    public record Candidate(long placeId,long regionId,String regionName,String provinceCode,String provinceName,String name,String address,double latitude,double longitude,List<String> themes,Integer score,List<String> reasons,Map<String,String> source,String tagMappingVersion,String imageUrl,String imageCopyrightCode){}
    public record Result(String algorithmVersion,String resultToken,String gameType,Map<String,Object> gameSummary,List<Candidate> candidates,String emptyReason,JsonObject tripCondition,Map<String,Integer> appliedPreference,String tarotMapVersion,String mbtiMapVersion,long createdAt,List<Candidate> worldcupCandidates){}
    public record Spin(String token,Long regionId,String provinceCode,String districtCode,long expiresAt,String style){
        public Spin(String token,Long regionId,String provinceCode,String districtCode,long expiresAt){this(token,regionId,provinceCode,districtCode,expiresAt,"WHEEL");}
    }
    public record WheelSlice(String code,String name,String provinceCode){}
    public record Context(JsonObject condition,Map<String,Integer> preference,List<Place> places){}
    public record MarbleTicket(String token,String scope,List<WheelSlice> entrants,Context context,long expiresAt,String winnerCode){}
    static final String MARBLE_KEY="marbleRace";

    /** Freeze the eligible regions and travel conditions for this race. No winner is preselected. */
    public Map<String,Object> marbleRace(JsonObject body,HttpSession session)throws SQLException{
        String requestId=UUID.randomUUID().toString();
        synchronized(session){session.setAttribute("marbleRaceRequest",requestId);session.setAttribute(MARBLE_KEY,null);}
        Context current=context(body,session,false);
        String province=Json.string(current.condition(),"provinceCode","");
        String scope=province.isEmpty()?"PROVINCE":"DISTRICT";
        List<WheelSlice> entrants=province.isEmpty()
            ?current.places().stream().map(Place::provinceCode).distinct().sorted().map(code->new WheelSlice(code,NationalAreas.name(code),code)).toList()
            :districts(current.places());
        if(entrants.isEmpty())throw new ApiException(422,"여행 조건에 맞는 참가 지역이 없어요. 지역·테마·제외 지역을 변경해 주세요.");
        if(entrants.size()>64)throw new ApiException(422,"참가 지역이 너무 많아요. 여행 지역을 좁혀 주세요.");
        Context snapshot=new Context(current.condition().deepCopy(),Map.copyOf(current.preference()),List.copyOf(current.places()));
        MarbleTicket ticket=new MarbleTicket(UUID.randomUUID().toString(),scope,List.copyOf(entrants),snapshot,System.currentTimeMillis()+1_800_000,null);
        synchronized(session){
            if(!requestId.equals(session.getAttribute("marbleRaceRequest")))throw new ApiException(409,"여행 조건이 변경됐어요. 최신 경주를 확인해 주세요.");
            session.setAttribute("tripCondition",snapshot.condition());session.setAttribute("sessionPreference",snapshot.preference());
            session.setAttribute(MARBLE_KEY,ticket);
        }
        return Map.of("marbleToken",ticket.token(),"scope",scope,"entrants",entrants,"tripCondition",snapshot.condition(),"appliedPreference",snapshot.preference(),"expiresAt",ticket.expiresAt());
    }

    private MarbleTicket marbleWinner(JsonObject payload,HttpSession session){
        synchronized(session){
            Object stored=session.getAttribute(MARBLE_KEY);
            if(!(stored instanceof MarbleTicket ticket)||ticket.expiresAt()<System.currentTimeMillis()||!ticket.token().equals(Json.string(payload,"marbleToken","")))
                throw new ApiException(409,"마블 경주가 만료됐어요. 여행 조건을 다시 적용해 주세요.");
            String code=Json.string(payload,"winnerCode","");
            if(ticket.entrants().stream().noneMatch(e->e.code().equals(code)))throw new ApiException(400,"이번 경주의 참가 지역만 선택할 수 있어요.");
            if(ticket.winnerCode()!=null&&!ticket.winnerCode().equals(code))throw new ApiException(409,"이미 확정된 경주 결과입니다. 새 경주를 시작해 주세요.");
            MarbleTicket selected=new MarbleTicket(ticket.token(),ticket.scope(),ticket.entrants(),ticket.context(),ticket.expiresAt(),code);
            session.setAttribute(MARBLE_KEY,selected);return selected;
        }
    }
    /** Accept only a server-recommended place; never trust candidate details from the browser. */
    public static Result worldcupWinner(Result original,long placeId) {
        return singlePlace(original,placeId,true);
    }
    public static Result savedPlace(Result original,long placeId) {
        return singlePlace(original,placeId,false);
    }
    private static Result singlePlace(Result original,long placeId,boolean worldcup) {
        List<Candidate> pool=original.worldcupCandidates()==null?original.candidates():original.worldcupCandidates();
        Candidate winner=pool.stream().filter(p->p.placeId()==placeId).findFirst()
            .orElseThrow(()->new ApiException(400,"추천 후보에 없는 여행지입니다."));
        Map<String,Object> summary=new LinkedHashMap<>(original.gameSummary());
        if(worldcup){summary.put("worldcupWinnerId",winner.placeId());summary.put("worldcupWinnerName",winner.name());}
        return new Result(original.algorithmVersion(),original.resultToken(),original.gameType(),summary,List.of(winner),null,
            original.tripCondition(),original.appliedPreference(),original.tarotMapVersion(),original.mbtiMapVersion(),original.createdAt(),List.of(winner));
    }
    /** 점수(value)가 같으면 tie(요청마다 새 난수)로 섞는다. 3만 곳 중 동점이 많아 ID 순으로 자르면 매번 같은 곳만 나온다. home은 룰렛 당첨 시·군·구. */
    record Ranked(Candidate candidate,double value,boolean eatery,double tie,boolean home){}
    static final int LIMIT=12, EATERY_CAP=3;
    /** 다트 지점 근처 가산점이 0이 되는 거리(km). */
    static final double NEAR_RANGE_KM=60;

    /** 당첨 시·군·구를 먼저 채우고, 모자란 칸만 인접 지역으로 넣는다. 같은 칸 안에서는 점수 순이며 음식점·카페는 eateryCap곳까지다. */
    static List<Candidate> pick(List<Ranked> ranked,int limit,int eateryCap){
        List<Ranked> sorted=new ArrayList<>(ranked);
        sorted.sort(Comparator.comparingInt((Ranked r)->r.home()?0:1).thenComparing(Comparator.comparingDouble(Ranked::value).reversed()).thenComparingDouble(Ranked::tie));
        List<Candidate> out=new ArrayList<>();int eateries=0;
        for(Ranked r:sorted){
            if(out.size()>=limit)break;
            if(r.eatery()){if(eateries>=eateryCap)continue;eateries++;}
            out.add(r.candidate());
        }
        return out;
    }
    private final TravelRepository travel=new TravelRepository();
    private final UserRepository users=new UserRepository();
    private final TarotSlmService tarotSlm;
    private final List<Place> fixedPlaces;
    public RecommendationService(){this(null,new TarotSlmService());}
    public RecommendationService(List<Place> fixedPlaces,TarotSlmService tarotSlm){this.fixedPlaces=fixedPlaces==null?null:List.copyOf(fixedPlaces);this.tarotSlm=tarotSlm;}
    private List<Place> places()throws SQLException{return fixedPlaces==null?travel.places():fixedPlaces;}

    public Context context(JsonObject body,HttpSession session)throws SQLException{
        return context(body,session,true);
    }
    private Context context(JsonObject body,HttpSession session,boolean remember)throws SQLException{
        JsonObject condition=TravelRules.tripCondition(Json.object(body,"tripCondition"));
        String theme=Json.string(condition,"theme","");
        if(!theme.isEmpty()&&!TravelRules.THEMES.contains(theme))throw new ApiException(400,"여행 테마를 확인해 주세요.");
        Set<Long> exclusions=new HashSet<>();
        if(condition.has("excludedRegionIds")){
            if(!condition.get("excludedRegionIds").isJsonArray()||condition.getAsJsonArray("excludedRegionIds").size()>512)throw new ApiException(400,"제외 지역을 확인해 주세요.");
            for(JsonElement el:condition.getAsJsonArray("excludedRegionIds")){JsonObject id=new JsonObject();id.add("id",el);exclusions.add(Json.positiveId(id,"id"));}
        }
        String provinceCode=Json.string(condition,"provinceCode","");
        Set<String> excludedProvinces=new HashSet<>();
        if(condition.has("excludedProvinceCodes")) for(JsonElement value:condition.getAsJsonArray("excludedProvinceCodes")) excludedProvinces.add(value.getAsString());
        Map<String,Integer> preference;
        if(body.has("sessionPreference"))preference=TravelRules.preferences(Json.object(body,"sessionPreference"));
        else if(session.getAttribute("sessionPreference") instanceof Map<?,?> stored){preference=new LinkedHashMap<>();for(String key:TravelRules.THEMES)preference.put(key,((Number)stored.get(key)).intValue());}
        else {User user=(User)session.getAttribute("user");preference=user==null?TravelRules.preferences(new JsonObject()):users.preferences(user.userId());}
        var places=places().stream().filter(p->!exclusions.contains(p.regionId())).filter(p->!excludedProvinces.contains(p.provinceCode())).filter(p->provinceCode.isEmpty()||provinceCode.equals(p.provinceCode())).filter(p->theme.isEmpty()||p.themes().contains(theme)).toList();
        if(remember){session.setAttribute("tripCondition",condition);session.setAttribute("sessionPreference",preference);}
        return new Context(condition,preference,places);
    }

    /** 여행 조건에 시·도가 있으면 그 안의 시·군·구, 전국이면 시·도 룰렛. */
    public List<WheelSlice> districts(List<Place> places){
        Map<String,WheelSlice> seen=new LinkedHashMap<>();
        DartBoard board=DartBoard.get();
        for(Place p:places){
            DartBoard.District district=board.locatePlace(p.latitude(),p.longitude(),p.provinceCode());
            if(district==null)continue;
            seen.putIfAbsent(district.getCode(),new WheelSlice(district.getCode(),district.wheelName(),district.getProvinceCode()));
        }
        return seen.values().stream().sorted(Comparator.comparing(WheelSlice::code)).toList();
    }

    public Map<String,Object> spin(JsonObject body,HttpSession session)throws SQLException{
        String style=Json.string(body,"style","WHEEL");
        if(!Set.of("WHEEL","PINBALL").contains(style))throw new ApiException(400,"룰렛 종류를 확인해 주세요.");
        Context context=context(body,session);
        if(context.places().isEmpty())throw new ApiException(422,"선택한 조건에 맞는 지역이 없어요. 여행 조건을 변경해 주세요.");
        String scope=Json.string(body,"spinScope","DISTRICT");
        String selected=Json.string(context.condition(),"provinceCode","");
        var random=new java.security.SecureRandom();
        Spin spin;Map<String,Object> out=new LinkedHashMap<>();
        if(!selected.isEmpty()){
            List<WheelSlice> slices=districts(context.places());
            if(slices.isEmpty())throw new ApiException(422,"선택한 시·도에서 돌릴 시·군·구를 찾지 못했어요. 여행 조건을 변경해 주세요.");
            WheelSlice picked=slices.get(random.nextInt(slices.size()));
            spin=new Spin(UUID.randomUUID().toString(),null,selected,picked.code(),System.currentTimeMillis()+600_000);
            out.put("spinScope","DISTRICT");out.put("provinceCode",selected);out.put("districtCode",picked.code());out.put("districtName",picked.name());out.put("candidateDistricts",slices);
        }else if(scope.equals("PROVINCE")){
            var codes=context.places().stream().map(Place::provinceCode).distinct().sorted().toList();
            String code=codes.get(random.nextInt(codes.size()));
            spin=new Spin(UUID.randomUUID().toString(),null,code,null,System.currentTimeMillis()+600_000);
            out.put("provinceCode",code);out.put("provinceName",NationalAreas.name(code));out.put("candidateProvinceCodes",codes);
        }else if(scope.equals("DISTRICT")){
            var regions=context.places().stream().map(Place::regionId).distinct().toList();
            long region=regions.get(random.nextInt(regions.size()));
            spin=new Spin(UUID.randomUUID().toString(),region,null,null,System.currentTimeMillis()+600_000);
            out.put("regionId",region);out.put("candidateRegionIds",regions);
        }else throw new ApiException(400,"룰렛 지역 범위를 확인해 주세요.");
        spin=new Spin(spin.token(),spin.regionId(),spin.provinceCode(),spin.districtCode(),spin.expiresAt(),style);
        session.setAttribute("rouletteSpin",spin);out.put("rouletteToken",spin.token());out.put("style",style);
        return out;
    }

    public Result recommend(JsonObject body,HttpSession session)throws SQLException{
        String game=Json.string(body,"gameType","");
        if(!Set.of("DART","ROULETTE","TAROT","MBTI","SLOT").contains(game))throw new ApiException(400,"게임을 선택해 주세요.");
        JsonObject payload=Json.object(body,"gamePayload");
        MarbleTicket marble=game.equals("ROULETTE")&&payload.has("marbleToken")?marbleWinner(payload,session):null;
        Context context=marble==null?context(body,session):marble.context();
        List<String> gameThemes=List.of();Long region=null;String selectedProvince=null;String districtCode=null;Double pointLat=null,pointLng=null,radius=null,nearLat=null,nearLng=null,nearRadius=null;
        Map<String,Object> summary=new LinkedHashMap<>();summary.put("gameType",game);
        List<Map<String,Object>> tarotCards=null;
        if(game.equals("DART")){
            String mode=Json.string(payload,"mode","");summary.put("mode",mode);
            // 다트 여행 지도에서 꽂힌 시·군·구 이름 (표시용). 추천 범위는 provinceCode로 정한다.
            String landing=Json.string(payload,"landing","");
            if(!landing.isEmpty()){if(!landing.matches("[가-힣 ]{2,30}"))throw new ApiException(400,"다트 지점을 확인해 주세요.");summary.put("landing",landing);}
            switch(mode){
            case "PROVINCE" -> {
                selectedProvince=Json.string(payload,"provinceCode","");if(!NationalAreas.contains(selectedProvince))throw new ApiException(400,"여행 지역을 확인해 주세요.");
                // 다트가 꽂힌 지점(선택): 같은 시·도 안에서 가까운 곳을 앞에 둔다.
                if(payload.has("latitude")||payload.has("longitude")){
                    try{nearLat=payload.get("latitude").getAsDouble();nearLng=payload.get("longitude").getAsDouble();}catch(RuntimeException e){throw new ApiException(400,"다트 지점을 확인해 주세요.");}
                    if(!NationalAreas.validCoordinates(nearLat,nearLng))throw new ApiException(400,"다트 지점을 확인해 주세요.");
                }
                if(payload.has("radiusKm")){
                    try{nearRadius=payload.get("radiusKm").getAsDouble();}catch(RuntimeException e){throw new ApiException(400,"추천 반경을 확인해 주세요.");}
                    if(nearLat==null||(nearRadius!=10&&nearRadius!=20))throw new ApiException(400,"다트 지점과 10km 또는 20km 반경이 필요해요.");
                    summary.put("radiusKm",nearRadius);
                }
            }
            case "DISTRICT" -> region=Json.positiveId(payload,"regionId");
            case "POINT" -> {
                try{pointLat=payload.get("latitude").getAsDouble();pointLng=payload.get("longitude").getAsDouble();radius=payload.get("radiusKm").getAsDouble();}
                catch(RuntimeException e){throw new ApiException(400,"좌표와 반경을 확인해 주세요.");}
                if(!NationalAreas.validCoordinates(pointLat,pointLng)||(radius!=5&&radius!=10))throw new ApiException(400,"국내 좌표와 5km 또는 10km 반경을 선택해 주세요.");
                if(!travel.containsPoint(pointLat,pointLng))throw new ApiException(422,"행정 경계가 확인된 지점만 선택할 수 있어요. 지역 선택을 이용해 주세요.");
                summary.put("latitude",pointLat);summary.put("longitude",pointLng);summary.put("radiusKm",radius);
            }
            default -> throw new ApiException(400,"다트 모드를 확인해 주세요.");
            }
        }else if(game.equals("ROULETTE")){
            if(marble!=null){
                WheelSlice winner=marble.entrants().stream().filter(e->e.code().equals(marble.winnerCode())).findFirst().orElseThrow();
                selectedProvince=winner.provinceCode();
                if(marble.scope().equals("DISTRICT"))districtCode=winner.code();
                summary.put("variant","MARBLE");summary.put("marbleWinner",winner.name());summary.put("entrantCount",marble.entrants().size());
            }else{
            Object value=session.getAttribute("rouletteSpin");String token=Json.string(payload,"rouletteToken","");
            if(!(value instanceof Spin spin)||spin.expiresAt()<System.currentTimeMillis()||!spin.token().equals(token))throw new ApiException(409,"룰렛 결과가 만료됐어요. 다시 돌려 주세요.");
            region=((Spin)value).regionId();selectedProvince=((Spin)value).provinceCode();districtCode=((Spin)value).districtCode();
            summary.put("variant",((Spin)value).style());
            }
        }else if(game.equals("TAROT")&&payload.has("readingId")){
            // 78장 타로(/tarot): 세 장은 브라우저가 아니라 세션의 리딩에서 다시 읽는다.
            synchronized(session){
                Object value=session.getAttribute(TarotReading.SESSION_KEY);
                if(!(value instanceof TarotReading reading)||!reading.getId().equals(Json.string(payload,"readingId",""))||!reading.isComplete())throw new ApiException(409,"타로 리딩이 만료됐어요. 카드를 다시 펼쳐 주세요.");
                gameThemes=TarotGame.themes(reading);
                summary.put("cardName",TarotGame.cardNames(reading));summary.put("spread",TarotGame.spread(reading));summary.put("deck",TarotDeck.VERSION);
                tarotCards=TarotSlmService.snapshot(reading);
            }
        }else if(game.equals("TAROT")){
            // 구형 8장 카드 API 호환. 현재 /tarot 화면은 위의 readingId 경로를 사용한다.
            String card=Json.string(payload,"cardId","");gameThemes=TravelRules.TAROT.get(card);
            if(gameThemes==null)throw new ApiException(400,"올바른 타로 카드를 선택해 주세요.");
            summary.put("cardId",card);summary.put("cardName",TravelRules.CARDS.get(card));
        }else if(game.equals("SLOT")){
            Object value=session.getAttribute(SlotMachine.SESSION);
            String token=Json.string(payload,"slotToken","");
            if(!(value instanceof SlotMachine.Spin spin)||spin.expiresAt()<System.currentTimeMillis()||!spin.token().equals(token))throw new ApiException(409,"슬롯 결과가 만료됐어요. 다시 돌려 주세요.");
            SlotMachine.Outcome outcome=spin.outcome();
            summary.put("title",outcome.title());summary.put("blurb",outcome.blurb());summary.put("jackpot",outcome.jackpot());summary.put("wildcard",outcome.wildcard());
            summary.put("hashtags",outcome.hashtags());
            summary.put("reels",List.of(outcome.trip().label(),outcome.party().label(),outcome.mood().label(),outcome.region().label()));
            gameThemes=outcome.themes();
            if(outcome.provinceCode()!=null)selectedProvince=outcome.provinceCode();
        }else{
            if(!payload.has("answers")||!payload.get("answers").isJsonArray())throw new ApiException(400,"성향 검사 답변이 필요합니다.");
            List<String> answers=new ArrayList<>();for(JsonElement e:payload.getAsJsonArray("answers")){if(!e.isJsonPrimitive()||!e.getAsJsonPrimitive().isString())throw new ApiException(400,"답변을 확인해 주세요.");answers.add(e.getAsString());}
            String mbti=TravelRules.mbti(answers);gameThemes=TravelRules.MBTI.get(mbti);summary.put("mbtiType",mbti);session.setAttribute("mbtiType",mbti);
            User user=(User)session.getAttribute("user");if(user!=null)users.savePreferences(user.userId(),context.preference(),mbti,null,null);
        }
        if((game.equals("TAROT")||game.equals("MBTI"))&&payload.has("regionId")&&!payload.get("regionId").isJsonNull())region=Json.positiveId(payload,"regionId");
        if(region!=null){long requested=region;if(places().stream().noneMatch(p->p.regionId()==requested))throw new ApiException(400,"지원되는 지역을 선택해 주세요.");summary.put("regionId",region);}
        if(selectedProvince!=null){summary.put("provinceCode",selectedProvince);summary.put("provinceName",NationalAreas.name(selectedProvince));}
        Set<String> nearbyDistricts=null;String winningDistrict=null;
        if(districtCode!=null){
            DartBoard board=DartBoard.get();
            nearbyDistricts=board.neighborhood(districtCode);
            if(nearbyDistricts.isEmpty())throw new ApiException(409,"룰렛 결과가 만료됐어요. 다시 돌려 주세요.");
            winningDistrict=board.district(districtCode).map(DartBoard.District::wheelName).orElse("");
            summary.put("districtCode",districtCode);summary.put("districtName",winningDistrict);summary.put("spinScope","DISTRICT");
        }
        TarotSlmService.Outcome slm=null;
        if(tarotCards!=null){
            Long requested=region;
            var eligible=context.places().stream().filter(p->requested==null||p.regionId()==requested).toList();
            // Snapshot above is complete before any HTTP work; never hold the session monitor for inference.
            slm=tarotSlm.propose(tarotCards,context.condition(),context.preference(),eligible,gameThemes,region);
            gameThemes=slm.themes();region=slm.regionId();summary.put("slm",slm.metadata());
            if(slm.metadata().containsKey("recommendedRegion")){
                summary.put("recommendedRegion",slm.metadata().get("recommendedRegion"));
                summary.put("regionId",region);
                long inferredRegion=slm.regionId();
                Place representative=eligible.stream().filter(p->p.regionId()==inferredRegion).findFirst().orElseThrow();
                summary.put("provinceCode",representative.provinceCode());summary.put("provinceName",representative.provinceName());
            }
        }
        summary.put("themes",gameThemes);
        boolean hasPreference=context.preference().values().stream().anyMatch(v->v>0);
        List<Ranked> ranked=new ArrayList<>();
        var random=new java.util.SplittableRandom();
        List<Place> pool=context.places();
        if(game.equals("SLOT")&&selectedProvince!=null){String province=selectedProvince;pool=places().stream().filter(p->province.equals(p.provinceCode())).toList();}
        for(Place p:pool){
            if(region!=null&&p.regionId()!=region)continue;
            if(selectedProvince!=null&&nearRadius==null&&!selectedProvince.equals(p.provinceCode()))continue;
            DartBoard.District here=null;
            if(nearbyDistricts!=null){
                here=DartBoard.get().locatePlace(p.latitude(),p.longitude(),p.provinceCode());
                if(here==null||!nearbyDistricts.contains(here.getCode()))continue;
            }
            Double g=null;
            if(!gameThemes.isEmpty()){long matches=p.themes().stream().filter(gameThemes::contains).count();if(matches==0)continue;g=matches/(double)gameThemes.size();}
            if(pointLat!=null){double distance=TravelRules.distanceKm(pointLat,pointLng,p.latitude(),p.longitude());if(distance>radius)continue;g=Math.max(0,1-distance/radius);}
            Double nearKm=null;
            if(nearLat!=null){
                nearKm=TravelRules.distanceKm(nearLat,nearLng,p.latitude(),p.longitude());
                if(nearRadius!=null){if(nearKm>nearRadius)continue;g=Math.max(0,1-nearKm/nearRadius);}
                else g=Math.max(0,1-nearKm/NEAR_RANGE_KM);
            }
            double preference=TravelRules.preferenceScore(p.themes(),context.preference());Integer score=TravelRules.score(preference,g,hasPreference);
            List<String> reasons=new ArrayList<>();var liked=p.themes().stream().filter(t->context.preference().getOrDefault(t,0)>0).map(TravelRules.LABELS::get).toList();
            if(!liked.isEmpty())reasons.add(String.join("·",liked)+" 취향이 반영됐어요.");
            if(!gameThemes.isEmpty())reasons.add("게임에서 발견한 "+String.join("·",gameThemes.stream().map(TravelRules.LABELS::get).toList())+" 테마와 이어져요.");
            if(nearKm!=null)reasons.add("다트가 꽂힌 곳에서 약 "+(nearKm<1?"1km 이내":Math.round(nearKm)+"km")+" 떨어져 있어요.");
            if(slm!=null&&slm.reasons().containsKey(p.placeId()))reasons.add(0,slm.reasons().get(p.placeId()));
            if(here!=null){
                String won=winningDistrict==null?"":winningDistrict;
                String particle=won.endsWith("군")?"과":"와";
                reasons.add(here.getCode().equals(districtCode)?"당첨된 "+won+" 안에 있어요.":"당첨된 "+won+particle+" 인접한 "+here.wheelName()+"이에요.");
            }
            else if(region!=null)reasons.add("선택한 "+p.regionName()+" 안에 있어요.");
            else if(selectedProvince!=null&&selectedProvince.equals(p.provinceCode()))reasons.add("선택한 "+p.provinceName()+" 여행 지역 안에 있어요.");
            if(reasons.isEmpty())reasons.add("국내에서 새롭게 발견하는 여행지예요.");
            boolean home=here!=null&&here.getCode().equals(districtCode);
            String areaName=here!=null?here.wheelName():p.regionName();
            Candidate candidate=new Candidate(p.placeId(),p.regionId(),areaName,p.provinceCode(),p.provinceName(),p.name(),p.address(),p.latitude(),p.longitude(),p.themes(),score,reasons,Map.of("sourceCode",p.sourceCode(),"externalId",p.externalId()),p.tagMappingVersion(),p.imageUrl(),p.imageCopyrightCode());
            double rankValue=hasPreference?score.doubleValue():(g==null?0:g);
            if(slm!=null&&slm.primaryPlaceIds().contains(p.placeId()))rankValue+=10000-slm.primaryPlaceIds().indexOf(p.placeId())*1000;
            ranked.add(new Ranked(candidate,rankValue,p.eatery(),random.nextDouble(),home));
        }
        String theme=Json.string(context.condition(),"theme","");
        boolean feast=theme.equals("FOOD")||theme.equals("CAFE")||gameThemes.contains("FOOD")||gameThemes.contains("CAFE");
        List<Candidate> candidates=pick(ranked,LIMIT,feast?LIMIT:EATERY_CAP);
        // Preserve the normal 12-place result; use the same filters/ranking for tournament entrants.
        List<Candidate> worldcupCandidates=pick(ranked,32,feast?32:EATERY_CAP);
        if(slm!=null){
            TarotSlmService.Outcome completed=slm;
            List<Long> displayed=candidates.stream().map(Candidate::placeId).toList();
            slm.metadata().put("primaryPlaceIds",slm.primaryPlaceIds().stream().filter(displayed::contains).toList());
            slm.metadata().put("supplementedPlaceIds",displayed.stream().filter(id->!completed.primaryPlaceIds().contains(id)).toList());
        }
        String algorithm=slm!=null&&!"RULES".equals(slm.metadata().get("generationMode"))?"REC-TAROT-SLM-V1":"REC-V1";
        Result result=new Result(algorithm,UUID.randomUUID().toString(),game,summary,candidates,candidates.isEmpty()?"조건에 맞는 여행지가 없어요. 테마나 지역 범위를 변경해 주세요.":null,context.condition(),context.preference(),"TAROT-MAP-V1","MBTI-MAP-V1",System.currentTimeMillis(),worldcupCandidates);
        synchronized(session){
            if(marble!=null){
                Object current=session.getAttribute(MARBLE_KEY);
                if(!(current instanceof MarbleTicket latest)||!latest.token().equals(marble.token()))throw new ApiException(409,"새 마블 경주가 시작됐어요. 현재 경주 결과를 확인해 주세요.");
            }
            if(tarotCards!=null){
                Object current=session.getAttribute(TarotReading.SESSION_KEY);
                if(!(current instanceof TarotReading reading)||!reading.getId().equals(Json.string(payload,"readingId","")))throw new ApiException(409,"새 타로 리딩이 시작됐어요. 다시 여행지를 찾아 주세요.");
            }
            session.setAttribute("lastRecommendation",result);
        }
        return result;
    }
}
