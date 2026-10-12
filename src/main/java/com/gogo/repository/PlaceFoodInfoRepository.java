package com.gogo.repository;

import com.gogo.config.Database;
import com.gogo.service.PlaceFoodInfoService.FoodInfo;
import com.gogo.service.PlaceFoodInfoService.Target;
import java.sql.*;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class PlaceFoodInfoRepository implements com.gogo.service.PlaceFoodInfoService.Store, com.gogo.service.FoodInfoBackfill.Store {
    @Override public Optional<Target> target(long placeId) throws SQLException {
        try (var c = Database.open(); var s = c.prepareStatement("SELECT SOURCE_CODE,EXTERNAL_ID,CONTENT_TYPE_ID FROM TOURISM_PLACE WHERE PLACE_ID=? AND IS_ACTIVE=1")) {
            s.setLong(1, placeId);
            try (var r = s.executeQuery()) { return r.next() ? Optional.of(new Target(r.getString(1), r.getString(2), r.getString(3))) : Optional.empty(); }
        }
    }
    @Override public Optional<FoodInfo> cached(long placeId) throws SQLException {
        try (var c = Database.open(); var s = c.prepareStatement("SELECT FIRST_MENU,TREAT_MENU,OPEN_TIME,REST_DATE,PHONE,PACKING,PARKING,RESERVATION,FETCHED_AT FROM TOURISM_PLACE_FOOD_INFO WHERE PLACE_ID=?")) {
            s.setLong(1, placeId);
            try (var r = s.executeQuery()) {
                if (!r.next()) return Optional.empty();
                return Optional.of(new FoodInfo(r.getString(1), r.getString(2), r.getString(3), r.getString(4), r.getString(5), r.getString(6), r.getString(7), r.getString(8), r.getTimestamp(9).toInstant()));
            }
        }
    }
    public record Pending(long placeId, String contentId) {}
    private static final String PENDING = " FROM TOURISM_PLACE p LEFT JOIN TOURISM_PLACE_FOOD_INFO f ON f.PLACE_ID=p.PLACE_ID"
        + " WHERE p.SOURCE_CODE='KTO_TOURAPI' AND p.CONTENT_TYPE_ID='39' AND p.IS_ACTIVE=1 AND (f.PLACE_ID IS NULL OR f.FETCHED_AT<?)";

    /** 아직 받지 않은 음식점 먼저, 그다음 오래된 순. staleBefore보다 오래된 저장값은 다시 받는다. */
    @Override public List<Pending> pending(Instant staleBefore, int limit) throws SQLException {
        try (var c = Database.open(); var s = c.prepareStatement("SELECT p.PLACE_ID,p.EXTERNAL_ID" + PENDING + " ORDER BY f.FETCHED_AT IS NOT NULL,f.FETCHED_AT,p.PLACE_ID LIMIT ?")) {
            s.setTimestamp(1, Timestamp.from(staleBefore)); s.setInt(2, limit);
            var out = new ArrayList<Pending>();
            try (var r = s.executeQuery()) { while (r.next()) out.add(new Pending(r.getLong(1), r.getString(2))); }
            return out;
        }
    }
    @Override public long pendingCount(Instant staleBefore) throws SQLException {
        try (var c = Database.open(); var s = c.prepareStatement("SELECT COUNT(*)" + PENDING)) {
            s.setTimestamp(1, Timestamp.from(staleBefore));
            try (var r = s.executeQuery()) { r.next(); return r.getLong(1); }
        }
    }
    /** since 이후 API로 받은 음식점 수(상세 창 조회 포함). 하루 호출 예산 계산에 쓴다. */
    @Override public long fetchedSince(Instant since) throws SQLException {
        try (var c = Database.open(); var s = c.prepareStatement("SELECT COUNT(*) FROM TOURISM_PLACE_FOOD_INFO WHERE FETCHED_AT>=?")) {
            s.setTimestamp(1, Timestamp.from(since));
            try (var r = s.executeQuery()) { r.next(); return r.getLong(1); }
        }
    }

    private static final String UPSERT = "INSERT INTO TOURISM_PLACE_FOOD_INFO(PLACE_ID,FIRST_MENU,TREAT_MENU,OPEN_TIME,REST_DATE,PHONE,PACKING,PARKING,RESERVATION,FETCHED_AT) VALUES(?,?,?,?,?,?,?,?,?,?) "
        + "ON DUPLICATE KEY UPDATE FIRST_MENU=VALUES(FIRST_MENU),TREAT_MENU=VALUES(TREAT_MENU),OPEN_TIME=VALUES(OPEN_TIME),REST_DATE=VALUES(REST_DATE),PHONE=VALUES(PHONE),PACKING=VALUES(PACKING),PARKING=VALUES(PARKING),RESERVATION=VALUES(RESERVATION),FETCHED_AT=VALUES(FETCHED_AT)";

    @Override public void save(long placeId, FoodInfo info) throws SQLException { saveAll(Map.of(placeId, info)); }

    /** 한 연결·한 번의 일괄 전송으로 저장한다 (원격 DB에서 곳마다 연결을 여는 비용을 줄임). */
    @Override public void saveAll(Map<Long, FoodInfo> rows) throws SQLException {
        if (rows.isEmpty()) return;
        try (var c = Database.open(); var s = c.prepareStatement(UPSERT)) {
            for (var row : rows.entrySet()) {
                FoodInfo info = row.getValue();
                int i = 1;
                s.setLong(i++, row.getKey());
                for (String value : new String[]{info.firstMenu(), info.treatMenu(), info.openTime(), info.restDate(), info.phone(), info.packing(), info.parking(), info.reservation()}) s.setString(i++, value);
                s.setTimestamp(i, Timestamp.from(info.fetchedAt()));
                s.addBatch();
            }
            s.executeBatch();
        }
    }

    /** 만료됐거나 내 것이면 가져가고 만료 시각을 늘린다. SET은 왼쪽부터 적용되므로 EXPIRES_AT은 바뀐 HOLDER를 본다. */
    @Override public boolean lease(String job, String holder, java.time.Duration ttl) throws SQLException {
        try (var c = Database.open()) {
            try (var s = c.prepareStatement("INSERT INTO JOB_LEASE(JOB_NAME,HOLDER,EXPIRES_AT) VALUES(?,?,NOW()+INTERVAL ? SECOND) "
                    + "ON DUPLICATE KEY UPDATE HOLDER=IF(EXPIRES_AT<NOW() OR HOLDER=VALUES(HOLDER),VALUES(HOLDER),HOLDER),EXPIRES_AT=IF(HOLDER=VALUES(HOLDER),VALUES(EXPIRES_AT),EXPIRES_AT)")) {
                s.setString(1, job); s.setString(2, holder); s.setLong(3, ttl.toSeconds()); s.executeUpdate();
            }
            try (var s = c.prepareStatement("SELECT HOLDER FROM JOB_LEASE WHERE JOB_NAME=?")) {
                s.setString(1, job);
                try (var r = s.executeQuery()) { return r.next() && holder.equals(r.getString(1)); }
            }
        }
    }
    @Override public void release(String job, String holder) throws SQLException {
        try (var c = Database.open(); var s = c.prepareStatement("DELETE FROM JOB_LEASE WHERE JOB_NAME=? AND HOLDER=?")) {
            s.setString(1, job); s.setString(2, holder); s.executeUpdate();
        }
    }
}
