package com.gogo.repository;
import com.gogo.config.*;
import com.gogo.service.SharedTripService;
import com.google.gson.*;
import java.sql.*;
import java.util.*;
public final class SharedTripRepository {
    public record Room(String id,long owner,String token,JsonObject state,long revision,String role){}
    private static Room read(Connection c,String id,long user,boolean lock)throws SQLException{
        try(var q=c.prepareStatement("SELECT t.*,m.ROLE_CODE,u.IS_ACTIVE FROM SHARED_TRIP t LEFT JOIN SHARED_TRIP_MEMBER m ON m.ROOM_ID=t.ROOM_ID AND m.USER_ID=? LEFT JOIN APP_USER u ON u.USER_ID=? WHERE t.ROOM_ID=?"+(lock?" FOR UPDATE":""))){q.setLong(1,user);q.setLong(2,user);q.setString(3,id);try(var r=q.executeQuery()){if(!r.next())throw new ApiException(404,"공유 여행방을 찾을 수 없어요.");if(!r.getBoolean("IS_ACTIVE"))throw new ApiException(401,"다시 로그인해주세요.");var state=JsonParser.parseString(r.getString("STATE_JSON")).getAsJsonObject();return new Room(id,r.getLong("OWNER_ID"),r.getString("EDIT_TOKEN"),state,r.getLong("REVISION"),r.getString("ROLE_CODE"));}}
    }
    public Room get(String id,long user)throws SQLException{try(var c=Database.open()){return read(c,id,user,false);}}
    public List<Map<String,Object>> activeRooms(long user)throws SQLException{
        var items=new ArrayList<Map<String,Object>>();
        try(var c=Database.open();var q=c.prepareStatement("SELECT t.ROOM_ID,JSON_UNQUOTE(JSON_EXTRACT(t.STATE_JSON,'$.title')) AS ROOM_TITLE,JSON_EXTRACT(t.STATE_JSON,'$.dayCount') AS DAY_COUNT,COALESCE(JSON_EXTRACT(t.STATE_JSON,'$.closed'),false) AS IS_CLOSED,t.UPDATED_AT,m.ROLE_CODE FROM SHARED_TRIP t JOIN SHARED_TRIP_MEMBER m ON m.ROOM_ID=t.ROOM_ID JOIN APP_USER u ON u.USER_ID=m.USER_ID WHERE m.USER_ID=? AND u.IS_ACTIVE=1 ORDER BY t.UPDATED_AT DESC,t.ROOM_ID")){
            q.setLong(1,user);try(var rows=q.executeQuery()){while(rows.next()){String title=rows.getString("ROOM_TITLE");items.add(Map.of("roomId",rows.getString("ROOM_ID"),"title",title==null?"함께 떠나는 여행":title,"dayCount",rows.getInt("DAY_COUNT"),"role",rows.getString("ROLE_CODE"),"closed",rows.getBoolean("IS_CLOSED"),"updatedAt",rows.getTimestamp("UPDATED_AT").toInstant().toString()));}}
        }return items;
    }
    public void depart(String id,long user,boolean ending)throws SQLException{
        try(var c=Database.open()){c.setAutoCommit(false);try{
            Room r=read(c,id,user,true);SharedTripService.requireOpen(r.state);SharedTripService.requireDeparture(r.role,ending);
            if(ending){for(var stop:r.state.getAsJsonArray("stops"))if(stop.getAsJsonObject().get("day").getAsInt()==0)throw new ApiException(409,"날짜 미배정 장소가 있어요. 날짜·동선 자동 짜기를 먼저 눌러주세요.");var state=r.state.deepCopy();state.addProperty("closed",true);try(var q=c.prepareStatement("UPDATE SHARED_TRIP SET STATE_JSON=?,EDIT_TOKEN=?,REVISION=REVISION+1 WHERE ROOM_ID=?")){q.setString(1,state.toString());q.setString(2,UUID.randomUUID().toString());q.setString(3,id);q.executeUpdate();}}
            else{try(var q=c.prepareStatement("DELETE FROM SHARED_TRIP_MEMBER WHERE ROOM_ID=? AND USER_ID=?")){q.setString(1,id);q.setLong(2,user);q.executeUpdate();}try(var q=c.prepareStatement("UPDATE SHARED_TRIP SET REVISION=REVISION+1 WHERE ROOM_ID=?")){q.setString(1,id);q.executeUpdate();}}
            c.commit();
        }catch(SQLException|RuntimeException e){c.rollback();throw e;}}
    }
    public void removeArchive(String id,long user)throws SQLException{
        try(var c=Database.open()){c.setAutoCommit(false);try{
            Room r=read(c,id,user,true);SharedTripService.requireArchiveRemoval(r.state,r.role);
            // Remove only this account's access, preserving the shared result for other members.
            try(var q=c.prepareStatement("DELETE FROM SHARED_TRIP_MEMBER WHERE ROOM_ID=? AND USER_ID=?")){
                q.setString(1,id);q.setLong(2,user);q.executeUpdate();
            }
            c.commit();
        }catch(SQLException|RuntimeException e){c.rollback();throw e;}}
    }
    public String create(long user,JsonObject seed)throws SQLException{
        String id=UUID.randomUUID().toString();try(var c=Database.open()){c.setAutoCommit(false);try{
            try(var q=c.prepareStatement("SELECT IS_ACTIVE FROM APP_USER WHERE USER_ID=? FOR UPDATE")){q.setLong(1,user);try(var r=q.executeQuery()){if(!r.next()||!r.getBoolean(1))throw new ApiException(401,"다시 로그인해주세요.");}}
            try(var q=c.prepareStatement("SELECT COUNT(*) FROM SHARED_TRIP WHERE OWNER_ID=? AND COALESCE(JSON_EXTRACT(STATE_JSON,'$.closed'),false)=false")){q.setLong(1,user);try(var r=q.executeQuery()){r.next();if(r.getInt(1)>=100)throw new ApiException(400,"공유 여행방은 계정당 최대 100개까지 만들 수 있어요.");}}
            try(var q=c.prepareStatement("INSERT INTO SHARED_TRIP(ROOM_ID,OWNER_ID,EDIT_TOKEN,STATE_JSON) VALUES(?,?,?,?)")){q.setString(1,id);q.setLong(2,user);q.setString(3,UUID.randomUUID().toString());q.setString(4,seed.toString());q.executeUpdate();}
            try(var q=c.prepareStatement("INSERT INTO SHARED_TRIP_MEMBER VALUES(?,?,'OWNER')")){q.setString(1,id);q.setLong(2,user);q.executeUpdate();}c.commit();return id;
        }catch(SQLException|RuntimeException e){c.rollback();throw e;}}
    }
    public void join(String id,long user,String token)throws SQLException{
        try(var c=Database.open()){c.setAutoCommit(false);try{Room r=read(c,id,user,true);
            if(SharedTripService.closed(r.state)){if(r.role==null)throw new ApiException(403,"종료된 방의 결과는 기존 참여자만 볼 수 있어요.");c.commit();return;}
            boolean edit=token!=null&&!token.isBlank();if(edit&&!java.security.MessageDigest.isEqual(token.getBytes(java.nio.charset.StandardCharsets.UTF_8),r.token.getBytes(java.nio.charset.StandardCharsets.UTF_8)))throw new ApiException(403,"편집 초대 링크가 만료됐어요. 새 링크를 받아주세요.");
            if(r.role==null){try(var q=c.prepareStatement("SELECT COUNT(*) FROM SHARED_TRIP_MEMBER WHERE ROOM_ID=?")){q.setString(1,id);try(var rows=q.executeQuery()){rows.next();if(rows.getInt(1)>=100)throw new ApiException(429,"이 방은 참여자 100명 한도에 도달했어요.");}}
                try(var q=c.prepareStatement("INSERT INTO SHARED_TRIP_MEMBER VALUES(?,?,?)")){q.setString(1,id);q.setLong(2,user);q.setString(3,edit?"EDITOR":"VIEWER");q.executeUpdate();}
            } // Existing per-person permissions win over invitation links.
            c.commit();
        }catch(SQLException|RuntimeException e){c.rollback();throw e;}}
    }
    public Map<String,Object> view(String id,long user)throws SQLException{
        try(var c=Database.open()){Room r=read(c,id,user,false);if(r.role==null)throw new ApiException(403,"초대 링크로 먼저 참여해주세요.");var members=new ArrayList<Map<String,Object>>();try(var q=c.prepareStatement("SELECT m.USER_ID,m.ROLE_CODE,u.NICKNAME FROM SHARED_TRIP_MEMBER m JOIN APP_USER u ON u.USER_ID=m.USER_ID WHERE m.ROOM_ID=? AND u.IS_ACTIVE=1")){q.setString(1,id);try(var rows=q.executeQuery()){while(rows.next())members.add(Map.of("userId",rows.getLong(1),"role",rows.getString(2),"nickname",rows.getString(3)));}}
            var result=new LinkedHashMap<String,Object>();result.put("roomId",id);result.put("state",r.state);result.put("revision",r.revision);result.put("role",r.role);result.put("members",members);if(r.owner==user&&!SharedTripService.closed(r.state))result.put("editToken",r.token);return result;
        }
    }
    public void change(String id,long user,long revision,JsonObject op,JsonObject place)throws SQLException{
        try(var c=Database.open()){c.setAutoCommit(false);try{Room r=read(c,id,user,true);SharedTripService.requireOpen(r.state);String action=Json.string(op,"action","");if(!SharedTripService.editable(r.role)&&!("VIEWER".equals(r.role)&&action.equals("POLL_VOTE")))throw new ApiException(403,"열람 권한으로는 일정을 수정할 수 없어요.");if(r.revision!=revision)throw new ApiException(409,"다른 참여자가 먼저 수정했어요. 최신 일정을 확인하고 다시 시도해주세요.");
            JsonObject state=r.state;
            if(action.equals("ROLE")||action.equals("ROTATE")){
                if(r.owner!=user)throw new ApiException(403,"방장만 공유 권한을 변경할 수 있어요.");
                if(action.equals("ROLE")){long target=Json.positiveId(op,"userId");String role=Json.string(op,"role","");if(target==r.owner||!Set.of("EDITOR","VIEWER").contains(role))throw new ApiException(400,"참여자 권한을 확인해주세요.");try(var q=c.prepareStatement("UPDATE SHARED_TRIP_MEMBER SET ROLE_CODE=? WHERE ROOM_ID=? AND USER_ID=?")){q.setString(1,role);q.setString(2,id);q.setLong(3,target);if(q.executeUpdate()==0)throw new ApiException(404,"참여자를 찾을 수 없어요.");}}
                else try(var q=c.prepareStatement("UPDATE SHARED_TRIP SET EDIT_TOKEN=? WHERE ROOM_ID=?")){q.setString(1,UUID.randomUUID().toString());q.setString(2,id);q.executeUpdate();}
            }else{if((action.equals("DECIDE")||action.equals("POLL_DECIDE"))&&r.owner!=user)throw new ApiException(403,"방장만 여행지를 확정하거나 투표를 다시 열 수 있어요.");state=SharedTripService.apply(state,op,place,user);}
            try(var q=c.prepareStatement("UPDATE SHARED_TRIP SET STATE_JSON=?,REVISION=REVISION+1 WHERE ROOM_ID=?")){q.setString(1,state.toString());q.setString(2,id);q.executeUpdate();}c.commit();
        }catch(SQLException|RuntimeException e){c.rollback();throw e;}}
    }
}
