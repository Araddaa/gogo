package com.gogo.service;
import com.gogo.config.*;
import com.google.gson.*;
import java.util.*;

/** Server-owned operations: clients never submit arbitrary coordinates or whole-state replacements. */
public final class SharedTripService {
    public static int integer(JsonObject b,String key,int min,int max){try{int v=b.get(key).getAsBigDecimal().intValueExact();if(v<min||v>max)throw new IllegalArgumentException();return v;}catch(RuntimeException e){throw new ApiException(400,"일정 설정을 확인해주세요: "+key);}}
    public static String room(String value){try{if(value==null||!UUID.fromString(value).toString().equals(value))throw new IllegalArgumentException();return value;}catch(RuntimeException e){throw new ApiException(400,"공유 링크를 확인해주세요.");}}
    public static JsonObject initial(){var s=new JsonObject();s.addProperty("title","함께 떠나는 여행");s.addProperty("dayCount",2);s.add("stops",new JsonArray());return s;}
    public static JsonObject apply(JsonObject source,JsonObject op,JsonObject trustedPlace){return apply(source,op,trustedPlace,0);}
    public static JsonObject apply(JsonObject source,JsonObject op,JsonObject trustedPlace,long user){
        requireOpen(source);
        var s=source.deepCopy();var stops=s.getAsJsonArray("stops");String action=Json.string(op,"action","");
        if(Set.of("ADD","REMOVE","MOVE","SETTINGS","POLL_DECIDE","LODGING","CLEAR_LODGING").contains(action))s.remove("optimizationWarning");
        if(Set.of("ADD","REMOVE","MOVE","SETTINGS","POLL_DECIDE","LODGING","CLEAR_LODGING","OPTIMIZE").contains(action))s.remove("fillNotice");
        switch(action){
            case "AUTO_FILL"->{
                if(trustedPlace==null||!trustedPlace.has("stops"))throw new ApiException(400,"자동 채우기를 다시 실행해주세요.");
                s.add("stops",trustedPlace.getAsJsonArray("stops").deepCopy());
                s.addProperty("fillNotice",trustedPlace.get("fillNotice").getAsString());
                s.remove("optimizationWarning");
                if(trustedPlace.has("optimizationWarning"))s.add("optimizationWarning",trustedPlace.get("optimizationWarning").deepCopy());
            }
            case "LODGING","CLEAR_LODGING"->{
                int nights=s.has("nightCount")?s.get("nightCount").getAsInt():s.get("dayCount").getAsInt()-1;
                int night=integer(op,"night",1,nights);
                var lodgings=s.has("lodgings")?s.getAsJsonObject("lodgings"):new JsonObject();
                if(action.equals("CLEAR_LODGING"))lodgings.remove(String.valueOf(night));
                else {
                    if(trustedPlace==null||!Json.string(trustedPlace,"contentId","").equals(Json.string(op,"contentId","")))throw new ApiException(400,"숙소를 다시 검색해주세요.");
                    lodgings.add(String.valueOf(night),trustedPlace.deepCopy());
                }
                s.add("lodgings",lodgings);
            }
            case "OPTIMIZE"->{var places=new ArrayList<JsonObject>();for(var item:stops)places.add(item.getAsJsonObject());var plan=SharedTripOrderService.plan(places,s.get("dayCount").getAsInt(),s.has("lodgings")?s.getAsJsonObject("lodgings"):new JsonObject());var ordered=new JsonArray();plan.stops().forEach(ordered::add);s.add("stops",ordered);s.remove("optimizationWarning");if(plan.busiestMinutes()>480)s.addProperty("optimizationWarning","선택한 장소를 모두 넣었지만 하루 예상 일정이 8시간을 넘어요. 기간을 늘리거나 장소를 줄여주세요.");}
            case "PANELS_RESET"->{var panels=new JsonObject();for(String key:List.of("SEARCH","PLAN")){var panel=new JsonObject();panel.addProperty("x",0);panel.addProperty("y",key.equals("SEARCH")?.28:1);panel.addProperty("width",340);panel.addProperty("height",key.equals("SEARCH")?220:320);panel.addProperty("open",true);panels.add(key,panel);}s.add("panels",panels);s.addProperty("panelsHidden",false);}
            case "PANEL_VISIBILITY"->{if(!op.has("hidden")||!op.get("hidden").isJsonPrimitive()||!op.getAsJsonPrimitive("hidden").isBoolean())throw new ApiException(400,"패널 상태를 확인해주세요.");s.addProperty("panelsHidden",op.get("hidden").getAsBoolean());}
            case "PANEL_LAYOUT"->{String panel=Json.string(op,"panel","");if(!Set.of("SEARCH","PLAN").contains(panel))throw new ApiException(400,"패널을 확인해주세요.");var value=new JsonObject();for(String key:List.of("x","y")){try{double v=op.get(key).getAsDouble();if(!Double.isFinite(v)||v<0||v>1)throw new IllegalArgumentException();value.addProperty(key,v);}catch(RuntimeException e){throw new ApiException(400,"패널 위치를 확인해주세요.");}}value.addProperty("width",integer(op,"width",260,760));value.addProperty("height",integer(op,"height",180,800));if(!op.has("open")||!op.get("open").isJsonPrimitive()||!op.getAsJsonPrimitive("open").isBoolean())throw new ApiException(400,"패널 상태를 확인해주세요.");value.addProperty("open",op.get("open").getAsBoolean());for(String flag:List.of("topAnchored","gripAnchored"))if(op.has(flag)){if(!op.get(flag).isJsonPrimitive()||!op.getAsJsonPrimitive(flag).isBoolean())throw new ApiException(400,"패널 위치 기준을 확인해주세요.");value.addProperty(flag,op.get(flag).getAsBoolean());}var panels=s.has("panels")?s.getAsJsonObject("panels"):new JsonObject();panels.add(panel,value);s.add("panels",panels);}
            case "DRAW"->{if(user<1)throw new ApiException(401,"로그인이 필요해요.");var strokes=s.has("strokes")?s.getAsJsonArray("strokes"):new JsonArray();String color=Json.string(op,"color","");if(!color.matches("#[0-9a-fA-F]{6}"))throw new ApiException(400,"그림 색상을 확인해주세요.");if(!op.has("points")||!op.get("points").isJsonArray())throw new ApiException(400,"그림 좌표를 확인해주세요.");var points=op.getAsJsonArray("points");if(points.size()<2||points.size()>200)throw new ApiException(400,"그림은 2~200개 좌표로 그려주세요.");for(var p:points){if(!p.isJsonArray()||p.getAsJsonArray().size()!=2)throw new ApiException(400,"그림 좌표를 확인해주세요.");try{double lat=p.getAsJsonArray().get(0).getAsDouble(),lng=p.getAsJsonArray().get(1).getAsDouble();if(!Double.isFinite(lat)||!Double.isFinite(lng)||Math.abs(lat)>90||Math.abs(lng)>180)throw new IllegalArgumentException();}catch(RuntimeException e){throw new ApiException(400,"그림 좌표를 확인해주세요.");}}var stroke=new JsonObject();stroke.addProperty("id",UUID.randomUUID().toString());stroke.addProperty("userId",user);stroke.addProperty("color",color);stroke.add("points",points.deepCopy());strokes.add(stroke);s.add("strokes",strokes);}
            case "DRAW_ERASE"->{if(user<1)throw new ApiException(401,"로그인이 필요해요.");String id=room(Json.string(op,"strokeId",""));var strokes=s.has("strokes")?s.getAsJsonArray("strokes"):new JsonArray();for(int i=strokes.size()-1;i>=0;i--){var stroke=strokes.get(i).getAsJsonObject();if(!stroke.get("id").getAsString().equals(id))continue;if(stroke.get("userId").getAsLong()!=user)throw new ApiException(403,"내가 그린 선만 지울 수 있어요.");strokes.remove(i);break;}s.add("strokes",strokes);}
            case "DRAW_UNDO","DRAW_CLEAR"->{if(user<1)throw new ApiException(401,"로그인이 필요해요.");var strokes=s.has("strokes")?s.getAsJsonArray("strokes"):new JsonArray();for(int i=strokes.size()-1;i>=0;i--)if(strokes.get(i).getAsJsonObject().get("userId").getAsLong()==user){strokes.remove(i);if(action.equals("DRAW_UNDO"))break;}s.add("strokes",strokes);}
            case "LAYOUT"->{var layout=new JsonObject();for(String key:List.of("x","y")){try{double value=op.get(key).getAsDouble();if(!Double.isFinite(value)||value<0||value>1)throw new IllegalArgumentException();layout.addProperty(key,value);}catch(RuntimeException e){throw new ApiException(400,"패널 위치를 확인해주세요.");}}for(String key:List.of("searchOpen","planOpen","hidden")){if(!op.has(key)||!op.get(key).isJsonPrimitive()||!op.getAsJsonPrimitive(key).isBoolean())throw new ApiException(400,"패널 상태를 확인해주세요.");layout.addProperty(key,op.get(key).getAsBoolean());}s.add("layout",layout);}
            case "PROPOSE"->{
                long id=Json.positiveId(op,"placeId");int day=op.has("day")?integer(op,"day",0,s.get("dayCount").getAsInt()):0;if(user<1)throw new ApiException(401,"로그인이 필요해요.");
                if(trustedPlace==null||trustedPlace.get("placeId").getAsLong()!=id)throw new ApiException(404,"등록된 여행지를 찾을 수 없어요.");
                var polls=s.has("polls")?s.getAsJsonArray("polls"):new JsonArray();if(polls.size()>=100)throw new ApiException(400,"투표는 최대 100개까지 만들 수 있어요.");
                for(var item:polls){var p=item.getAsJsonObject();if(p.get("placeId").getAsLong()==id&&p.get("decision").getAsString().equals("PENDING"))throw new ApiException(409,"이 여행지는 이미 투표 중이에요.");}
                var poll=trustedPlace.deepCopy();poll.addProperty("pollId",UUID.randomUUID().toString());poll.addProperty("day",day);poll.addProperty("proposerId",user);poll.addProperty("decision","PENDING");poll.add("votes",new JsonObject());polls.add(poll);s.add("polls",polls);
            }
            case "POLL_VOTE","POLL_DECIDE"->{
                String id=room(Json.string(op,"pollId",""));JsonObject poll=null;if(s.has("polls"))for(var item:s.getAsJsonArray("polls"))if(item.getAsJsonObject().get("pollId").getAsString().equals(id))poll=item.getAsJsonObject();if(poll==null)throw new ApiException(404,"투표를 찾을 수 없어요.");
                if(!poll.get("decision").getAsString().equals("PENDING"))throw new ApiException(409,"이미 마감된 투표예요.");
                if(action.equals("POLL_VOTE")){if(user<1)throw new ApiException(401,"로그인이 필요해요.");String vote=Json.string(op,"vote","");if(!Set.of("YES","NO","CLEAR").contains(vote))throw new ApiException(400,"찬반을 선택해주세요.");var votes=poll.getAsJsonObject("votes");if(vote.equals("CLEAR"))votes.remove(String.valueOf(user));else votes.addProperty(String.valueOf(user),vote);}
                else{String decision=Json.string(op,"decision","");if(!Set.of("CONFIRMED","HELD").contains(decision))throw new ApiException(400,"확정 상태를 확인해주세요.");if(decision.equals("CONFIRMED")){boolean exists=false;for(var p:stops)if(p.getAsJsonObject().get("placeId").getAsLong()==poll.get("placeId").getAsLong()){exists=true;p.getAsJsonObject().addProperty("decision","CONFIRMED");}if(!exists){if(stops.size()>=50)throw new ApiException(400,"여행지는 최대 50곳까지 추가할 수 있어요.");var place=poll.deepCopy();place.remove("pollId");place.remove("proposerId");place.remove("votes");place.addProperty("day",Math.min(place.get("day").getAsInt(),s.get("dayCount").getAsInt()));place.addProperty("decision","CONFIRMED");stops.add(place);}}poll.addProperty("decision",decision);}
            }
            case "SETTINGS"->{String title=ReviewService.text(op,"title",1,80);int days=integer(op,"dayCount",1,7);int nights=op.has("nightCount")?integer(op,"nightCount",0,days-1):Math.min(s.has("nightCount")?s.get("nightCount").getAsInt():s.get("dayCount").getAsInt()-1,days-1);for(var p:stops)if(p.getAsJsonObject().get("day").getAsInt()>days)throw new ApiException(400,"마지막 날의 장소를 먼저 옮기거나 빼주세요.");s.addProperty("title",title);s.addProperty("dayCount",days);s.addProperty("nightCount",nights);}
            case "ADD"->{long id=Json.positiveId(op,"placeId");int day=op.has("day")?integer(op,"day",0,s.get("dayCount").getAsInt()):0;if(stops.size()>=50)throw new ApiException(400,"한 여행에는 최대 50곳까지 추가할 수 있어요.");if(trustedPlace==null||trustedPlace.get("placeId").getAsLong()!=id)throw new ApiException(404,"등록된 여행지를 찾을 수 없어요.");for(var p:stops)if(p.getAsJsonObject().get("placeId").getAsLong()==id)throw new ApiException(409,"이미 추가한 여행지예요.");var p=trustedPlace.deepCopy();p.addProperty("day",day);stops.add(p);}
            case "REMOVE","MOVE"->{long id=Json.positiveId(op,"placeId");int at=-1;for(int i=0;i<stops.size();i++)if(stops.get(i).getAsJsonObject().get("placeId").getAsLong()==id)at=i;if(at<0)throw new ApiException(409,"장소가 이미 삭제됐어요.");var p=stops.remove(at).getAsJsonObject();if(action.equals("MOVE")){int day=integer(op,"day",0,s.get("dayCount").getAsInt()),index=integer(op,"index",0,50);p.addProperty("day",day);var list=new ArrayList<JsonElement>();for(var item:stops)list.add(item);int insertion=list.size(),seen=0;for(int i=0;i<list.size();i++)if(list.get(i).getAsJsonObject().get("day").getAsInt()==day){if(seen++==index){insertion=i;break;}insertion=i+1;}list.add(insertion,p);var ordered=new JsonArray();list.forEach(ordered::add);s.add("stops",ordered);}}
            case "VOTE","DECIDE"->{
                long id=Json.positiveId(op,"placeId");JsonObject target=null;for(var item:stops)if(item.getAsJsonObject().get("placeId").getAsLong()==id)target=item.getAsJsonObject();if(target==null)throw new ApiException(409,"장소가 이미 삭제됐어요.");
                if(action.equals("VOTE")){if(user<1)throw new ApiException(401,"로그인이 필요해요.");if(target.has("decision")&&!target.get("decision").getAsString().equals("PENDING"))throw new ApiException(409,"투표가 마감됐어요. 방장에게 다시 열어달라고 요청해주세요.");String vote=Json.string(op,"vote","");if(!Set.of("YES","NO","CLEAR").contains(vote))throw new ApiException(400,"투표 선택을 확인해주세요.");JsonObject votes=target.has("votes")?target.getAsJsonObject("votes"):new JsonObject();if(vote.equals("CLEAR"))votes.remove(String.valueOf(user));else votes.addProperty(String.valueOf(user),vote);target.add("votes",votes);}
                else{String decision=Json.string(op,"decision","");if(!Set.of("PENDING","CONFIRMED","HELD").contains(decision))throw new ApiException(400,"확정 상태를 확인해주세요.");target.addProperty("decision",decision);}
            }
            default->throw new ApiException(400,"지원하지 않는 일정 변경이에요.");
        }
        if(action.equals("SETTINGS")&&s.has("lodgings")) {
            int nights=s.get("nightCount").getAsInt();
            s.getAsJsonObject("lodgings").entrySet().removeIf(e->Integer.parseInt(e.getKey())>nights);
        }
        return s;
    }
    public static boolean editable(String role){return "OWNER".equals(role)||"EDITOR".equals(role);}
    public static boolean closed(JsonObject state){return state.has("closed")&&state.get("closed").getAsBoolean();}
    public static void requireOpen(JsonObject state){if(closed(state))throw new ApiException(410,"종료된 방은 결과만 볼 수 있어요.");}
    public static void requireArchiveRemoval(JsonObject state,String role){
        if(role==null||!Set.of("OWNER","EDITOR","VIEWER").contains(role))throw new ApiException(403,"참여한 여행만 삭제할 수 있어요.");
        if(!closed(state))throw new ApiException(409,"완성된 여행만 목록에서 삭제할 수 있어요.");
    }
    public static void requireDeparture(String role,boolean ending){
        if(role==null)throw new ApiException(403,"이 방의 참여자가 아니에요.");
        if(ending&&!"OWNER".equals(role))throw new ApiException(403,"방장만 방을 종료할 수 있어요.");
        if(!ending&&"OWNER".equals(role))throw new ApiException(400,"방장은 방 종료를 사용해주세요. 모든 참여자의 공유가 종료돼요.");
    }
    private SharedTripService(){}
}
