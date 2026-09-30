package com.gogo.repository;

import com.gogo.config.Database;
import com.gogo.model.User;
import com.gogo.service.RememberMeService;
import java.sql.SQLException;
import java.util.Map;

/** Only a SHA-256 digest of the random browser token is persisted. */
public final class RememberMeRepository implements RememberMeService.Store {
    @Override public void save(String hash,long userId,String passwordHash,long expiresAt) throws SQLException {
        Database.initialize();
        try(var c=Database.open()) {
            try(var cleanup=c.prepareStatement("DELETE FROM REMEMBER_LOGIN WHERE EXPIRES_AT<=?")) {
                cleanup.setLong(1,System.currentTimeMillis());cleanup.executeUpdate();
            }
            try(var s=c.prepareStatement("INSERT INTO REMEMBER_LOGIN(TOKEN_HASH,USER_ID,PASSWORD_HASH_AT_ISSUE,EXPIRES_AT) SELECT ?,USER_ID,PASSWORD_HASH,? FROM APP_USER WHERE USER_ID=? AND IS_ACTIVE=1 AND BINARY PASSWORD_HASH=BINARY ?")) {
                s.setString(1,hash);s.setLong(2,expiresAt);s.setLong(3,userId);s.setString(4,passwordHash);
                if(s.executeUpdate()!=1)throw new SQLException("Account changed during authentication");
            }
        }
    }
    @Override public User find(String hash,long now) throws SQLException {
        Database.initialize();
        try(var c=Database.open();var s=c.prepareStatement("SELECT u.USER_ID,u.LOGIN_ID,u.NICKNAME FROM REMEMBER_LOGIN r JOIN APP_USER u ON u.USER_ID=r.USER_ID WHERE r.TOKEN_HASH=? AND r.EXPIRES_AT>? AND u.IS_ACTIVE=1 AND BINARY u.PASSWORD_HASH=BINARY r.PASSWORD_HASH_AT_ISSUE")) {
            s.setString(1,hash);s.setLong(2,now);
            try(var r=s.executeQuery()){return r.next()?new User(r.getLong(1),r.getString(2),r.getString(3)):null;}
        }
    }
    @Override public void delete(String hash) throws SQLException {
        Database.initialize();
        try(var c=Database.open();var s=c.prepareStatement("DELETE FROM REMEMBER_LOGIN WHERE TOKEN_HASH=?")) {
            s.setString(1,hash);s.executeUpdate();
        }
    }
    @Override public Map<String,Integer> preferences(long userId) throws SQLException {return new UserRepository().preferences(userId);}
}
