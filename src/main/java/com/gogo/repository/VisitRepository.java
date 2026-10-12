package com.gogo.repository;

import com.gogo.config.Database;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** 나의 여행 지도에서 사용자가 직접 '다녀왔어요'로 표시한 시·군·구(USER_VISITED_DISTRICT)와 읍면동(USER_VISITED_EMD). */
public final class VisitRepository {
    public List<String> list(long userId) throws SQLException {
        try (var c = Database.open(); var s = c.prepareStatement("SELECT DISTRICT_CODE FROM USER_VISITED_DISTRICT WHERE USER_ID=? ORDER BY CREATED_AT")) {
            s.setLong(1, userId);
            try (var r = s.executeQuery()) { List<String> out = new ArrayList<>(); while (r.next()) out.add(r.getString(1)); return out; }
        }
    }

    /** 이미 찍힌 곳이면 그대로 둔다. */
    public void add(long userId, String districtCode) throws SQLException {
        try (var c = Database.open(); var s = c.prepareStatement("INSERT IGNORE INTO USER_VISITED_DISTRICT(USER_ID,DISTRICT_CODE) VALUES(?,?)")) {
            s.setLong(1, userId); s.setString(2, districtCode); s.executeUpdate();
        }
    }

    public void remove(long userId, String districtCode) throws SQLException {
        try (var c = Database.open(); var s = c.prepareStatement("DELETE FROM USER_VISITED_DISTRICT WHERE USER_ID=? AND DISTRICT_CODE=?")) {
            s.setLong(1, userId); s.setString(2, districtCode); s.executeUpdate();
        }
    }

    public List<String> listEmd(long userId) throws SQLException {
        try (var c = Database.open(); var s = c.prepareStatement("SELECT EMD_CODE FROM USER_VISITED_EMD WHERE USER_ID=? ORDER BY CREATED_AT")) {
            s.setLong(1, userId);
            try (var r = s.executeQuery()) { List<String> out = new ArrayList<>(); while (r.next()) out.add(r.getString(1)); return out; }
        }
    }

    public void addEmd(long userId, String emdCode, String sggCode) throws SQLException {
        try (var c = Database.open(); var s = c.prepareStatement("INSERT IGNORE INTO USER_VISITED_EMD(USER_ID,EMD_CODE,SGG_CODE) VALUES(?,?,?)")) {
            s.setLong(1, userId); s.setString(2, emdCode); s.setString(3, sggCode); s.executeUpdate();
        }
    }

    public void removeEmd(long userId, String emdCode) throws SQLException {
        try (var c = Database.open(); var s = c.prepareStatement("DELETE FROM USER_VISITED_EMD WHERE USER_ID=? AND EMD_CODE=?")) {
            s.setLong(1, userId); s.setString(2, emdCode); s.executeUpdate();
        }
    }
}