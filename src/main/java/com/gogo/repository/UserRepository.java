package com.gogo.repository;

import com.gogo.config.*;
import com.gogo.model.User;
import com.gogo.service.TravelRules;
import java.sql.*;
import java.util.*;

public final class UserRepository {
    public record Credentials(User user,String passwordHash){}
    public User create(String loginId,String passwordHash,String nickname)throws SQLException{
        try(var c=Database.open();var s=c.prepareStatement("INSERT INTO APP_USER(LOGIN_ID,PASSWORD_HASH,NICKNAME,USER_ROLE) VALUES(?,?,?,'USER')",Statement.RETURN_GENERATED_KEYS)){
            s.setString(1,loginId);s.setString(2,passwordHash);s.setString(3,nickname);s.executeUpdate();
            try(var r=s.getGeneratedKeys()){r.next();return new User(r.getLong(1),loginId,nickname);}
        }
    }
    public Credentials find(String loginId)throws SQLException{
        try(var c=Database.open();var s=c.prepareStatement("SELECT USER_ID,LOGIN_ID,NICKNAME,PASSWORD_HASH FROM APP_USER WHERE LOGIN_ID=?")){
            s.setString(1,loginId);try(var r=s.executeQuery()){return r.next()?new Credentials(new User(r.getLong(1),r.getString(2),r.getString(3)),r.getString(4)):null;}
        }
    }
    public Map<String,Integer> preferences(long userId)throws SQLException{
        try(var c=Database.open();var s=c.prepareStatement("SELECT NATURE,CITY,SEA,FOOD,CAFE,CULTURE,ACTIVITY,RELAX FROM USER_PREFERENCE WHERE USER_ID=?")){
            s.setLong(1,userId);try(var r=s.executeQuery()){Map<String,Integer> out=new LinkedHashMap<>();for(String t:TravelRules.THEMES)out.put(t,0);if(r.next())for(String t:TravelRules.THEMES)out.put(t,r.getInt(t));return out;}
        }
    }
    public void savePreferences(long id,Map<String,Integer> preferences,String mbti,String style,String transport)throws SQLException{
        String sql="INSERT INTO USER_PREFERENCE(USER_ID,NATURE,CITY,SEA,FOOD,CAFE,CULTURE,ACTIVITY,RELAX,MBTI_TYPE_CODE,TRAVEL_STYLE_CODE,TRANSPORT_CODE,SETUP_COMPLETED_AT,UPDATED_AT) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,NOW(),NOW()) ON DUPLICATE KEY UPDATE NATURE=VALUES(NATURE),CITY=VALUES(CITY),SEA=VALUES(SEA),FOOD=VALUES(FOOD),CAFE=VALUES(CAFE),CULTURE=VALUES(CULTURE),ACTIVITY=VALUES(ACTIVITY),RELAX=VALUES(RELAX),MBTI_TYPE_CODE=COALESCE(VALUES(MBTI_TYPE_CODE),MBTI_TYPE_CODE),TRAVEL_STYLE_CODE=COALESCE(VALUES(TRAVEL_STYLE_CODE),TRAVEL_STYLE_CODE),TRANSPORT_CODE=COALESCE(VALUES(TRANSPORT_CODE),TRANSPORT_CODE),UPDATED_AT=NOW()";
        try(var c=Database.open();var s=c.prepareStatement(sql)){s.setLong(1,id);int i=2;for(String t:TravelRules.THEMES)s.setInt(i++,preferences.getOrDefault(t,0));s.setString(i++,mbti);s.setString(i++,style);s.setString(i,transport);s.executeUpdate();}
    }
}
