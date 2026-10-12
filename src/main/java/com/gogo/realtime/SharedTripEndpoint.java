package com.gogo.realtime;
import com.gogo.config.Json;
import com.gogo.config.ApiException;
import com.gogo.model.User;
import com.gogo.repository.SharedTripRepository;
import com.gogo.service.SharedTripService;
import com.google.gson.*;
import jakarta.servlet.http.HttpSession;
import jakarta.websocket.*;
import jakarta.websocket.server.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
@ServerEndpoint(value="/ws/shared-trip/{room}",configurator=SharedTripEndpoint.Guard.class)
public class SharedTripEndpoint {
    private static final Map<String,Set<Session>> ROOMS=new ConcurrentHashMap<>();
    /** 개발자 화면용 현황: 접속 중인 방 수와 연결 수. */
    public static Map<String,Integer> stats(){int connections=0;for(Set<Session> peers:ROOMS.values())connections+=peers.size();return Map.of("rooms",ROOMS.size(),"connections",connections);}
    public static class Guard extends ServerEndpointConfig.Configurator {
        @Override public void modifyHandshake(ServerEndpointConfig config,HandshakeRequest request,HandshakeResponse response){
            if(request.getHttpSession()!=null)config.getUserProperties().put("http",request.getHttpSession());String origin=request.getHeaders().entrySet().stream().filter(e->e.getKey().equalsIgnoreCase("Origin")).flatMap(e->e.getValue().stream()).findFirst().orElse(null);
            String host=request.getHeaders().entrySet().stream().filter(e->e.getKey().equalsIgnoreCase("Host")).flatMap(e->e.getValue().stream()).findFirst().orElse(null);
            config.getUserProperties().put("allowed",origin!=null&&VolleyEndpoint.allowedOrigin(origin,host,null,""));
        }
    }
    private static User user(Session session){try{Object http=session.getUserProperties().get("http");return http instanceof HttpSession h?(User)h.getAttribute("user"):null;}catch(IllegalStateException e){return null;}}
    private static void close(Session s){try{s.close(new CloseReason(CloseReason.CloseCodes.VIOLATED_POLICY,"access"));}catch(Exception ignored){}}
    @OnOpen public void open(Session s,EndpointConfig config,@PathParam("room")String room){
        if(config.getUserProperties().get("http")!=null)s.getUserProperties().put("http",config.getUserProperties().get("http"));User u=user(s);
        if(!Boolean.TRUE.equals(config.getUserProperties().get("allowed"))||u==null){close(s);return;}
        try{SharedTripService.room(room);var currentRoom=new SharedTripRepository().get(room,u.userId());SharedTripService.requireOpen(currentRoom.state());if(currentRoom.role()==null){close(s);return;}}catch(Exception e){close(s);return;}
        synchronized(ROOMS){if(ROOMS.values().stream().mapToInt(Set::size).sum()>=500||ROOMS.getOrDefault(room,Set.of()).size()>=100){close(s);return;}ROOMS.computeIfAbsent(room,k->ConcurrentHashMap.newKeySet()).add(s);}
        s.setMaxTextMessageBufferSize(1024);s.setMaxIdleTimeout(65000);s.getAsyncRemote().setSendTimeout(3000);s.getUserProperties().put("room",room);s.getUserProperties().put("name",u.nickname());s.getUserProperties().put("userId",u.userId());s.getUserProperties().put("outbox",new VolleyEndpoint.Outbox(s));presence(room);
    }
    private static void send(Session s,Object event){Object out=s.getUserProperties().get("outbox");if(out instanceof VolleyEndpoint.Outbox box)box.offer(Json.GSON.toJson(event),false);}
    private static void broadcast(String room,Object event,Session except){for(Session peer:ROOMS.getOrDefault(room,Set.of()))if(peer!=except&&peer.isOpen())send(peer,event);}
    public static void changed(String room,String message){broadcast(room,Map.of("type","changed","message",message),null);}
    public static void accessEnded(String room,Long userId,String message){for(Session peer:ROOMS.getOrDefault(room,Set.of()))if(userId==null||Objects.equals(peer.getUserProperties().get("userId"),userId)){send(peer,Map.of("type","access-ended","message",message,"ended",userId==null));close(peer);}}
    private static void presence(String room){var peers=new ArrayList<Map<String,Object>>();for(Session s:ROOMS.getOrDefault(room,Set.of()))if(s.getUserProperties().get("userId")!=null)peers.add(Map.of("id",s.getId(),"userId",s.getUserProperties().get("userId"),"name",s.getUserProperties().get("name")));broadcast(room,Map.of("type","presence","peers",peers),null);}
    static JsonObject panelPreview(JsonObject message,String role,long revision){
        if(!SharedTripService.editable(role))throw new ApiException(403,"편집 권한이 필요해요.");
        if(message.get("revision").getAsBigDecimal().longValueExact()!=revision)throw new ApiException(409,"최신 일정을 확인해주세요.");
        String panel=Json.string(message,"panel","");var op=message.getAsJsonObject("layout").deepCopy();op.addProperty("action","PANEL_LAYOUT");op.addProperty("panel",panel);
        if(!op.has("topAnchored")||!op.getAsJsonPrimitive("topAnchored").isBoolean()||!op.get("topAnchored").getAsBoolean()||!op.has("gripAnchored")||!op.getAsJsonPrimitive("gripAnchored").isBoolean()||!op.get("gripAnchored").getAsBoolean())throw new ApiException(400,"패널 위치 기준을 확인해주세요.");
        return SharedTripService.apply(SharedTripService.initial(),op,null).getAsJsonObject("panels").getAsJsonObject(panel);
    }
    @OnMessage public void message(Session s,String text){
        User current=user(s);if(current==null||!Objects.equals(s.getUserProperties().get("userId"),current.userId())){close(s);return;}String room=(String)s.getUserProperties().get("room");if(room==null)return;
        long second=System.currentTimeMillis()/1000;Object old=s.getUserProperties().put("second",second);int count=Objects.equals(old,second)?(int)s.getUserProperties().getOrDefault("count",0)+1:1;s.getUserProperties().put("count",count);if(count>30){close(s);return;}
        try{var b=JsonParser.parseString(text).getAsJsonObject();String type=b.get("type").getAsString();if(type.equals("ping")){send(s,Map.of("type","pong"));return;}if(type.equals("away")){broadcast(room,Map.of("type","away","id",s.getId()),s);return;}
            if(type.equals("panel-preview")){try{var currentRoom=new SharedTripRepository().get(room,current.userId());var layout=panelPreview(b,currentRoom.role(),currentRoom.revision());broadcast(room,Map.of("type","panel-preview","id",s.getId(),"userId",current.userId(),"panel",b.get("panel").getAsString(),"revision",currentRoom.revision(),"layout",layout),s);}catch(java.sql.SQLException ignored){}return;}
            if(!type.equals("cursor"))return;
            String anchor=b.get("anchor").getAsString();double x=b.get("x").getAsDouble(),y=b.get("y").getAsDouble();if(!anchor.matches("(place-[0-9]{1,18}|day-[1-7]|map|workspace)")||!Double.isFinite(x)||!Double.isFinite(y)||x<0||x>1||y<0||y>1)return;
            var event=new LinkedHashMap<String,Object>();event.put("type","cursor");event.put("id",s.getId());event.put("userId",s.getUserProperties().get("userId"));event.put("name",s.getUserProperties().get("name"));event.put("anchor",anchor);event.put("x",x);event.put("y",y);
            if(anchor.equals("map")&&b.has("lat")&&b.has("lng")){double lat=b.get("lat").getAsDouble(),lng=b.get("lng").getAsDouble();if(!Double.isFinite(lat)||!Double.isFinite(lng)||Math.abs(lat)>90||Math.abs(lng)>180)return;event.put("lat",lat);event.put("lng",lng);}broadcast(room,event,s);
        }catch(RuntimeException ignored){}
    }
    @OnClose public void end(Session s){String room=(String)s.getUserProperties().get("room");if(room==null)return;synchronized(ROOMS){var peers=ROOMS.get(room);if(peers!=null){peers.remove(s);if(peers.isEmpty())ROOMS.remove(room);}}presence(room);}
    @OnError public void error(Session s,Throwable error){close(s);}
}
