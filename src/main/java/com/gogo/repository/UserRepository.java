package com.gogo.repository;

import com.gogo.config.*;
import com.gogo.model.User;
import com.gogo.service.TravelRules;
import java.sql.*;
import java.util.*;

public final class UserRepository {
    public record Credentials(User user,String passwordHash){}
    public record ProfileDetails(String mbtiTypeCode,String travelStyleCode,String transportCode){}
    public User create(String loginId,String passwordHash,String nickname)throws SQLException{
        try(var c=Database.open();var s=c.prepareStatement("INSERT INTO APP_USER(LOGIN_ID,PASSWORD_HASH,NICKNAME,USER_ROLE) VALUES(?,?,?,'USER')",Statement.RETURN_GENERATED_KEYS)){
            s.setString(1,loginId);s.setString(2,passwordHash);s.setString(3,nickname);s.executeUpdate();
            try(var r=s.getGeneratedKeys()){r.next();return new User(r.getLong(1),loginId,nickname);}
        }
    }
    public Credentials find(String loginId)throws SQLException{
        try(var c=Database.open();var s=c.prepareStatement("SELECT USER_ID,LOGIN_ID,NICKNAME,PASSWORD_HASH FROM APP_USER WHERE LOGIN_ID=? AND IS_ACTIVE=1")){
            s.setString(1,loginId);try(var r=s.executeQuery()){return r.next()?new Credentials(new User(r.getLong(1),r.getString(2),r.getString(3)),r.getString(4)):null;}
        }
    }
    public Map<String,Integer> preferences(long userId)throws SQLException{
        try(var c=Database.open();var s=c.prepareStatement("SELECT NATURE,CITY,SEA,FOOD,CAFE,CULTURE,ACTIVITY,RELAX FROM USER_PREFERENCE WHERE USER_ID=?")){
            s.setLong(1,userId);try(var r=s.executeQuery()){Map<String,Integer> out=new LinkedHashMap<>();for(String t:TravelRules.THEMES)out.put(t,0);if(r.next())for(String t:TravelRules.THEMES)out.put(t,r.getInt(t));return out;}
        }
    }
    public Credentials findById(long userId)throws SQLException{
        try(var c=Database.open();var s=c.prepareStatement("SELECT USER_ID,LOGIN_ID,NICKNAME,PASSWORD_HASH FROM APP_USER WHERE USER_ID=? AND IS_ACTIVE=1")){
            s.setLong(1,userId);
            try(var r=s.executeQuery()){return r.next()?new Credentials(new User(r.getLong(1),r.getString(2),r.getString(3)),r.getString(4)):null;}
        }
    }
    public User changeLoginId(long userId,String loginId)throws SQLException{
        updateCredentials(userId,"LOGIN_ID",loginId);
        Credentials changed=findById(userId);
        if(changed==null)throw new ApiException(401,"계정을 다시 확인해 주세요.");
        return changed.user();
    }
    public void changePassword(long userId,String passwordHash)throws SQLException{
        updateCredentials(userId,"PASSWORD_HASH",passwordHash);
    }
    public void deactivateAccount(long userId)throws SQLException{
        try(var c=Database.open();var s=c.prepareStatement("UPDATE APP_USER SET IS_ACTIVE=0,DEACTIVATED_AT=NOW() WHERE USER_ID=? AND IS_ACTIVE=1")){
            c.setAutoCommit(false);
            try{
                s.setLong(1,userId);
                if(s.executeUpdate()!=1)throw new ApiException(401,"계정을 다시 확인해 주세요.");
                revokeRememberedLogins(c,userId);c.commit();
            }catch(SQLException|RuntimeException e){c.rollback();throw e;}
        }
    }
    private void updateCredentials(long userId,String column,String value)throws SQLException{
        // Column comes only from the two fixed call sites above, never from a request.
        try(var c=Database.open();var s=c.prepareStatement("UPDATE APP_USER SET "+column+"=? WHERE USER_ID=? AND IS_ACTIVE=1")){
            c.setAutoCommit(false);
            try{
                s.setString(1,value);s.setLong(2,userId);
                if(s.executeUpdate()!=1)throw new ApiException(401,"계정을 다시 확인해 주세요.");
                revokeRememberedLogins(c,userId);c.commit();
            }catch(SQLException|RuntimeException e){c.rollback();throw e;}
        }
    }
    private static void revokeRememberedLogins(Connection c,long userId)throws SQLException{
        try(var s=c.prepareStatement("DELETE FROM REMEMBER_LOGIN WHERE USER_ID=?")){s.setLong(1,userId);s.executeUpdate();}
    }
    public ProfileDetails profileDetails(long userId)throws SQLException{
        try(var c=Database.open();var s=c.prepareStatement("SELECT MBTI_TYPE_CODE,TRAVEL_STYLE_CODE,TRANSPORT_CODE FROM USER_PREFERENCE WHERE USER_ID=?")){
            s.setLong(1,userId);
            try(var r=s.executeQuery()){
                return r.next()?new ProfileDetails(r.getString(1),r.getString(2),r.getString(3)):new ProfileDetails(null,null,null);
            }
        }
    }
    public void savePreferences(long id,Map<String,Integer> preferences,String mbti,String style,String transport)throws SQLException{
        String sql="INSERT INTO USER_PREFERENCE(USER_ID,NATURE,CITY,SEA,FOOD,CAFE,CULTURE,ACTIVITY,RELAX,MBTI_TYPE_CODE,TRAVEL_STYLE_CODE,TRANSPORT_CODE,SETUP_COMPLETED_AT,UPDATED_AT) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,NOW(),NOW()) ON DUPLICATE KEY UPDATE NATURE=VALUES(NATURE),CITY=VALUES(CITY),SEA=VALUES(SEA),FOOD=VALUES(FOOD),CAFE=VALUES(CAFE),CULTURE=VALUES(CULTURE),ACTIVITY=VALUES(ACTIVITY),RELAX=VALUES(RELAX),MBTI_TYPE_CODE=COALESCE(VALUES(MBTI_TYPE_CODE),MBTI_TYPE_CODE),TRAVEL_STYLE_CODE=COALESCE(VALUES(TRAVEL_STYLE_CODE),TRAVEL_STYLE_CODE),TRANSPORT_CODE=COALESCE(VALUES(TRANSPORT_CODE),TRANSPORT_CODE),UPDATED_AT=NOW()";
        try(var c=Database.open();var s=c.prepareStatement(sql)){s.setLong(1,id);int i=2;for(String t:TravelRules.THEMES)s.setInt(i++,preferences.getOrDefault(t,0));s.setString(i++,mbti);s.setString(i++,style);s.setString(i,transport);s.executeUpdate();}
    }
}
