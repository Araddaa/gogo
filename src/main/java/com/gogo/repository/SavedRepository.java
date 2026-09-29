package com.gogo.repository;

import com.gogo.config.*;
import com.gogo.service.RecommendationService.Result;
import com.google.gson.JsonParser;
import java.sql.*;
import java.util.*;

public final class SavedRepository {
    public record Stats(long savedCount,long visitedCount){}
    public Stats stats(long userId)throws SQLException{
        try(var c=Database.open();var s=c.prepareStatement("SELECT COUNT(*),COALESCE(SUM(VISIT_STATUS='VISITED'),0) FROM SAVED_RECOMMENDATION WHERE USER_ID=?")){
            s.setLong(1,userId);
            try(var r=s.executeQuery()){r.next();return new Stats(r.getLong(1),r.getLong(2));}
        }
    }
    public Map<String,Object> save(long userId,String key,Result result)throws SQLException{
        String sql="INSERT INTO SAVED_RECOMMENDATION(USER_ID,PRIMARY_REGION_ID,GAME_TYPE,GAME_RESULT_SUMMARY,TRIP_CONDITION,APPLIED_PREFERENCE,RESULT_SNAPSHOT,ALGORITHM_VERSION,SAVE_KEY) VALUES(?,?,?,?,?,?,?,?,?)";
        try(var c=Database.open();var s=c.prepareStatement(sql)){
            s.setLong(1,userId);s.setLong(2,result.candidates().get(0).regionId());s.setString(3,result.gameType());s.setString(4,Json.GSON.toJson(result.gameSummary()));s.setString(5,Json.GSON.toJson(result.tripCondition()));s.setString(6,Json.GSON.toJson(result.appliedPreference()));s.setString(7,Json.GSON.toJson(result));s.setString(8,result.algorithmVersion());s.setString(9,key);
            try{s.executeUpdate();}catch(SQLException e){if(e.getErrorCode()!=1062)throw e;}
            try(var read=c.prepareStatement("SELECT SAVED_ID,SAVED_AT,RESULT_SNAPSHOT FROM SAVED_RECOMMENDATION WHERE USER_ID=? AND SAVE_KEY=?")){read.setLong(1,userId);read.setString(2,key);try(var r=read.executeQuery()){r.next();String previous=JsonParser.parseString(r.getString(3)).getAsJsonObject().get("resultToken").getAsString();if(!previous.equals(result.resultToken()))throw new ApiException(409,"다른 결과에 사용한 보관 키입니다.");return Map.of("savedId",r.getLong(1),"savedAt",r.getTimestamp(2).toLocalDateTime().toString());}}
        }
    }
    public List<Map<String,Object>> list(long userId,Long id)throws SQLException{
        try(var c=Database.open();var s=c.prepareStatement("SELECT SAVED_ID,RESULT_SNAPSHOT,SAVED_AT,VISIT_STATUS FROM SAVED_RECOMMENDATION WHERE USER_ID=?"+(id==null?"":" AND SAVED_ID=?")+" ORDER BY SAVED_ID DESC LIMIT 200")){
            s.setLong(1,userId);if(id!=null)s.setLong(2,id);try(var r=s.executeQuery()){List<Map<String,Object>> out=new ArrayList<>();while(r.next())out.add(Map.of("savedId",r.getLong(1),"snapshot",JsonParser.parseString(r.getString(2)),"savedAt",r.getTimestamp(3).toLocalDateTime().toString(),"visitStatus",r.getString(4)));return out;}
        }
    }
    public void update(long userId,long savedId,String action)throws SQLException{
        boolean remove=action.equals("REMOVE");
        try(var c=Database.open();var s=c.prepareStatement(remove?"DELETE FROM SAVED_RECOMMENDATION WHERE USER_ID=? AND SAVED_ID=?":"UPDATE SAVED_RECOMMENDATION SET VISIT_STATUS=? WHERE USER_ID=? AND SAVED_ID=?")){
            int i=1;if(!remove)s.setString(i++,action);s.setLong(i++,userId);s.setLong(i,savedId);if(s.executeUpdate()==0)throw new ApiException(404,"저장한 여행을 찾을 수 없습니다.");
        }
    }
}
