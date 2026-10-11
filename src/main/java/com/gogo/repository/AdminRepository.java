package com.gogo.repository;

import com.gogo.config.ApiException;
import com.gogo.config.Database;
import com.gogo.service.TravelNoteService;
import java.sql.*;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** 관리자 콘솔(/admin)의 조회와 변경. 호출하는 쪽이 관리자 권한을 먼저 확인한다. */
public final class AdminRepository {
    public record UserRow(long userId, String loginId, String nickname, boolean admin, boolean active, String createdAt,
                          int reviews, int notes, int saved) {
        UserRow withActivity(int reviews, int notes, int saved) { return new UserRow(userId, loginId, nickname, admin, active, createdAt, reviews, notes, saved); }
    }
    public record UserPage(List<UserRow> rows, long total, int page, int pages, int from, int to, String query, String filter, Map<String, Long> counts) {}
    public record Overview(long activeUsers, long admins, long inactiveUsers, long newToday, long newWeek, long reviews, long notes, long saved, long places) {}
    public record DayCount(String label, String date, long count, boolean today) {}
    public record ReviewReport(long reviewId, String title, String excerpt, String author, String place, long reports, String lastAt, List<String> reasons) {}
    public record ReviewReportPage(List<ReviewReport> rows, long total, int page, int pages) {}
    public record LogRow(String time, String admin, String action, String actionCode, String detail) {}
    public record LogPage(List<LogRow> rows, long total, int page, int pages, String action) {}

    static final int PAGE_SIZE = 20, LOG_PAGE_SIZE = 30;
    public static final List<String> FILTERS = List.of("all", "admin", "active", "inactive");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final DateTimeFormatter SHORT_DAY = DateTimeFormatter.ofPattern("M/d");
    private final TravelNoteRepository.Connections connections;
    private final Clock clock;

    public AdminRepository() { this(Database::open, Clock.system(TravelNoteService.ZONE)); }
    public AdminRepository(TravelNoteRepository.Connections connections, Clock clock) { this.connections = connections; this.clock = clock.withZone(TravelNoteService.ZONE); }

    public boolean isAdmin(long userId) throws SQLException {
        try (var c = connections.open(); var s = c.prepareStatement("SELECT 1 FROM APP_USER WHERE USER_ID=? AND IS_ACTIVE=1 AND USER_ROLE='ADMIN'")) {
            s.setLong(1, userId);
            try (var r = s.executeQuery()) { return r.next(); }
        }
    }

    // ---------- dashboard ----------

    public Overview overview() throws SQLException {
        LocalDate today = LocalDate.now(clock);
        try (var c = connections.open()) {
            return new Overview(
                    count(c, "SELECT COUNT(*) FROM APP_USER WHERE IS_ACTIVE=1"),
                    count(c, "SELECT COUNT(*) FROM APP_USER WHERE IS_ACTIVE=1 AND USER_ROLE='ADMIN'"),
                    count(c, "SELECT COUNT(*) FROM APP_USER WHERE IS_ACTIVE=0"),
                    count(c, "SELECT COUNT(*) FROM APP_USER WHERE CREATED_AT>=?", today.atStartOfDay()),
                    count(c, "SELECT COUNT(*) FROM APP_USER WHERE CREATED_AT>=?", today.minusDays(6).atStartOfDay()),
                    count(c, "SELECT COUNT(*) FROM PLACE_REVIEW"),
                    count(c, "SELECT COUNT(*) FROM TRAVEL_NOTE"),
                    count(c, "SELECT COUNT(*) FROM SAVED_RECOMMENDATION"),
                    count(c, "SELECT COUNT(*) FROM TOURISM_PLACE WHERE IS_ACTIVE=1"));
        }
    }

    /** New accounts per day for the last {@code days} days, oldest first; days without sign-ups are 0. */
    public List<DayCount> signups(int days) throws SQLException {
        LocalDate today = LocalDate.now(clock), first = today.minusDays(days - 1L);
        var counts = new HashMap<LocalDate, Long>();
        try (var c = connections.open(); var s = c.prepareStatement("SELECT CAST(CREATED_AT AS DATE),COUNT(*) FROM APP_USER WHERE CREATED_AT>=? GROUP BY CAST(CREATED_AT AS DATE)")) {
            s.setObject(1, first.atStartOfDay());
            try (var r = s.executeQuery()) { while (r.next()) counts.put(r.getObject(1, LocalDate.class), r.getLong(2)); }
        }
        var out = new ArrayList<DayCount>();
        for (LocalDate d = first; !d.isAfter(today); d = d.plusDays(1))
            out.add(new DayCount(SHORT_DAY.format(d), DAY.format(d), counts.getOrDefault(d, 0L), d.equals(today)));
        return out;
    }

    public List<UserRow> recentUsers(int limit) throws SQLException {
        try (var c = connections.open(); var s = c.prepareStatement(USER_COLUMNS + " ORDER BY USER_ID DESC LIMIT ?")) {
            s.setInt(1, limit);
            return users(s);
        }
    }

    // ---------- members ----------

    private static final String USER_COLUMNS = "SELECT USER_ID,LOGIN_ID,NICKNAME,USER_ROLE,IS_ACTIVE,CREATED_AT FROM APP_USER";

    private static String filterSql(String filter) {
        return switch (filter) {
            case "admin" -> "USER_ROLE='ADMIN' AND IS_ACTIVE=1";
            case "active" -> "IS_ACTIVE=1";
            case "inactive" -> "IS_ACTIVE=0";
            default -> "1=1";
        };
    }

    /** Login ID or nickname contains the query (wildcards are literal); admins first, then newest. */
    public UserPage users(String rawFilter, String query, int requestedPage) throws SQLException {
        // List.of(...).contains(null) throws, and the default "all" link has no filter parameter.
        String filter = rawFilter != null && FILTERS.contains(rawFilter) ? rawFilter : "all";
        String q = query == null ? "" : query.strip();
        if (q.length() > 50) q = q.substring(0, 50);
        String search = q.isEmpty() ? "" : " AND (LOGIN_ID LIKE ? ESCAPE '!' OR NICKNAME LIKE ? ESCAPE '!')";
        String like = "%" + q.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
        try (var c = connections.open()) {
            var counts = new LinkedHashMap<String, Long>();
            for (String f : FILTERS) try (var s = c.prepareStatement("SELECT COUNT(*) FROM APP_USER WHERE " + filterSql(f) + search)) {
                if (!q.isEmpty()) { s.setString(1, like); s.setString(2, like); }
                try (var r = s.executeQuery()) { r.next(); counts.put(f, r.getLong(1)); }
            }
            long total = counts.get(filter);
            int pages = (int) Math.max(1, (total + PAGE_SIZE - 1) / PAGE_SIZE);
            int page = Math.min(Math.max(1, requestedPage), pages);
            List<UserRow> rows;
            try (var s = c.prepareStatement(USER_COLUMNS + " WHERE " + filterSql(filter) + search
                    + " ORDER BY CASE WHEN USER_ROLE='ADMIN' THEN 0 ELSE 1 END,USER_ID DESC LIMIT " + PAGE_SIZE + " OFFSET ?")) {
                int i = 1;
                if (!q.isEmpty()) { s.setString(i++, like); s.setString(i++, like); }
                s.setInt(i, (page - 1) * PAGE_SIZE);
                rows = withActivity(c, users(s));
            }
            int from = total == 0 ? 0 : (page - 1) * PAGE_SIZE + 1;
            return new UserPage(rows, total, page, pages, from, from == 0 ? 0 : from + rows.size() - 1, q, filter, counts);
        }
    }

    public UserRow user(long userId) throws SQLException {
        try (var c = connections.open(); var s = c.prepareStatement(USER_COLUMNS + " WHERE USER_ID=?")) {
            s.setLong(1, userId);
            var rows = users(s);
            if (rows.isEmpty()) throw new ApiException(404, "회원을 찾을 수 없어요.");
            return rows.get(0);
        }
    }

    private static List<UserRow> users(PreparedStatement s) throws SQLException {
        var rows = new ArrayList<UserRow>();
        try (var r = s.executeQuery()) {
            while (r.next()) rows.add(new UserRow(r.getLong(1), r.getString(2), r.getString(3), "ADMIN".equals(r.getString(4)), r.getBoolean(5),
                    day(r.getObject(6, LocalDateTime.class)), -1, -1, -1));
        }
        return rows;
    }

    /** Reviews, travel notes and saved trips per member. A table that is missing in this database shows as unknown (-1). */
    private static List<UserRow> withActivity(Connection c, List<UserRow> rows) {
        if (rows.isEmpty()) return rows;
        String ids = String.join(",", rows.stream().map(u -> Long.toString(u.userId())).toList()); // numeric ids only
        var reviews = perUser(c, "SELECT USER_ID,COUNT(*) FROM PLACE_REVIEW WHERE USER_ID IN (" + ids + ") GROUP BY USER_ID");
        var notes = perUser(c, "SELECT USER_ID,COUNT(*) FROM TRAVEL_NOTE WHERE USER_ID IN (" + ids + ") GROUP BY USER_ID");
        var saved = perUser(c, "SELECT USER_ID,COUNT(*) FROM SAVED_RECOMMENDATION WHERE USER_ID IN (" + ids + ") GROUP BY USER_ID");
        return rows.stream().map(u -> u.withActivity(value(reviews, u.userId()), value(notes, u.userId()), value(saved, u.userId()))).toList();
    }

    private static Map<Long, Integer> perUser(Connection c, String sql) {
        var out = new HashMap<Long, Integer>();
        try (var s = c.createStatement(); var r = s.executeQuery(sql)) { while (r.next()) out.put(r.getLong(1), r.getInt(2)); }
        catch (SQLException e) { return null; }
        return out;
    }

    private static int value(Map<Long, Integer> counts, long userId) { return counts == null ? -1 : counts.getOrDefault(userId, 0); }

    public void setRole(long userId, boolean admin) throws SQLException {
        try (var c = connections.open(); var s = c.prepareStatement("UPDATE APP_USER SET USER_ROLE=? WHERE USER_ID=?")) {
            s.setString(1, admin ? "ADMIN" : "USER"); s.setLong(2, userId);
            if (s.executeUpdate() != 1) throw new ApiException(404, "회원을 찾을 수 없어요.");
        }
    }

    /** Deactivating also ends every "remember me" login of that account. */
    public void setActive(long userId, boolean active) throws SQLException {
        try (var c = connections.open()) {
            c.setAutoCommit(false);
            try {
                try (var s = c.prepareStatement(active ? "UPDATE APP_USER SET IS_ACTIVE=1,DEACTIVATED_AT=NULL WHERE USER_ID=?"
                        : "UPDATE APP_USER SET IS_ACTIVE=0,DEACTIVATED_AT=CURRENT_TIMESTAMP WHERE USER_ID=?")) {
                    s.setLong(1, userId);
                    if (s.executeUpdate() != 1) throw new ApiException(404, "회원을 찾을 수 없어요.");
                }
                if (!active) revokeRememberedLogins(c, userId);
                c.commit();
            } catch (SQLException | RuntimeException e) { c.rollback(); throw e; }
        }
    }

    public void revokeRememberedLogins(long userId) throws SQLException {
        try (var c = connections.open()) { revokeRememberedLogins(c, userId); }
    }

    private static void revokeRememberedLogins(Connection c, long userId) throws SQLException {
        try (var s = c.prepareStatement("DELETE FROM REMEMBER_LOGIN WHERE USER_ID=?")) { s.setLong(1, userId); s.executeUpdate(); }
    }

    // ---------- reports ----------

    /** Travel-note reports waiting for a decision; -1 when the board is not installed in this database. */
    public long openReports() throws SQLException {
        try (var c = connections.open()) { return count(c, "SELECT COUNT(*) FROM TRAVEL_NOTE_REPORT WHERE STATUS='OPEN'"); }
    }

    /** Travel-note reports per status (OPEN, RESOLVED, DISMISSED, ALL); empty when the board is not installed. */
    public Map<String, Long> noteReportCounts() throws SQLException {
        var out = new LinkedHashMap<String, Long>();
        for (String status : List.of("OPEN", "RESOLVED", "DISMISSED")) out.put(status, 0L);
        try (var c = connections.open(); var s = c.createStatement(); var r = s.executeQuery("SELECT STATUS,COUNT(*) FROM TRAVEL_NOTE_REPORT GROUP BY STATUS")) {
            while (r.next()) out.put(r.getString(1), r.getLong(2));
        } catch (SQLException e) {
            if (missingTable(e)) return Map.of();
            throw e;
        }
        out.put("ALL", out.values().stream().mapToLong(Long::longValue).sum());
        return out;
    }

    /** Reported place reviews, one row per review with the newest reasons first. */
    public ReviewReportPage reviewReports(int requestedPage) throws SQLException {
        try (var c = connections.open()) {
            long total = count(c, "SELECT COUNT(DISTINCT REVIEW_ID) FROM PLACE_REVIEW_REPORT");
            if (total < 0) return new ReviewReportPage(List.of(), 0, 1, 1);
            int pages = (int) Math.max(1, (total + PAGE_SIZE - 1) / PAGE_SIZE), page = Math.min(Math.max(1, requestedPage), pages);
            var rows = new ArrayList<ReviewReport>();
            var order = new ArrayList<Long>();
            var base = new HashMap<Long, Object[]>();
            try (var s = c.prepareStatement("SELECT r.REVIEW_ID,v.TITLE,v.CONTENT,a.NICKNAME,p.PLACE_NAME,COUNT(*),MAX(r.CREATED_AT) FROM PLACE_REVIEW_REPORT r "
                    + "JOIN PLACE_REVIEW v ON v.REVIEW_ID=r.REVIEW_ID JOIN APP_USER a ON a.USER_ID=v.USER_ID LEFT JOIN TOURISM_PLACE p ON p.PLACE_ID=v.PLACE_ID "
                    + "GROUP BY r.REVIEW_ID,v.TITLE,v.CONTENT,a.NICKNAME,p.PLACE_NAME ORDER BY MAX(r.CREATED_AT) DESC,r.REVIEW_ID DESC LIMIT " + PAGE_SIZE + " OFFSET ?")) {
                s.setInt(1, (page - 1) * PAGE_SIZE);
                try (var r = s.executeQuery()) {
                    while (r.next()) {
                        long id = r.getLong(1);
                        order.add(id);
                        base.put(id, new Object[]{r.getString(2), excerpt(r.getString(3)), r.getString(4), r.getString(5), r.getLong(6), time(r.getObject(7, LocalDateTime.class))});
                    }
                }
            }
            var reasons = new HashMap<Long, List<String>>();
            if (!order.isEmpty()) {
                String ids = String.join(",", order.stream().map(String::valueOf).toList()); // numeric ids only
                try (var s = c.createStatement(); var r = s.executeQuery("SELECT REVIEW_ID,REASON FROM PLACE_REVIEW_REPORT WHERE REVIEW_ID IN (" + ids + ") ORDER BY CREATED_AT DESC")) {
                    while (r.next()) {
                        var list = reasons.computeIfAbsent(r.getLong(1), k -> new ArrayList<>());
                        if (list.size() < 3) list.add(r.getString(2));
                    }
                }
            }
            for (long id : order) {
                Object[] b = base.get(id);
                rows.add(new ReviewReport(id, (String) b[0], (String) b[1], (String) b[2], b[3] == null ? "—" : (String) b[3], (Long) b[4], (String) b[5], reasons.getOrDefault(id, List.of())));
            }
            return new ReviewReportPage(rows, total, page, pages);
        }
    }

    // ---------- audit log ----------

    static final Map<String, String> ACTIONS = new LinkedHashMap<>();
    static {
        ACTIONS.put("USER_ROLE", "권한 변경");
        ACTIONS.put("USER_ACTIVE", "계정 상태");
        ACTIONS.put("USER_LOGOUT", "강제 로그아웃");
        ACTIONS.put("REPORT", "신고 처리");
        ACTIONS.put("SWITCH", "기능 설정");
        ACTIONS.put("RELOAD_SETTINGS", "설정 다시 읽기");
        ACTIONS.put("RUN_BACKFILL", "음식점 정보 채우기");
        ACTIONS.put("CLEAR_ERRORS", "오류 기록 비우기");
    }
    public static Map<String, String> actionLabels() { return Collections.unmodifiableMap(ACTIONS); }

    public void log(long adminId, String action, String detail) throws SQLException {
        if (!ACTIONS.containsKey(action)) throw new IllegalArgumentException(action);
        String text = detail == null ? "" : detail.length() > 300 ? detail.substring(0, 300) : detail;
        try (var c = connections.open(); var s = c.prepareStatement("INSERT INTO ADMIN_ACTION_LOG(ADMIN_ID,ACTION,DETAIL) VALUES(?,?,?)")) {
            s.setLong(1, adminId); s.setString(2, action); s.setString(3, text); s.executeUpdate();
        }
    }

    public List<LogRow> recentLog(int limit) throws SQLException { return logs(null, 1, limit).rows(); }

    public LogPage logs(String action, int requestedPage) throws SQLException { return logs(action, requestedPage, LOG_PAGE_SIZE); }

    private LogPage logs(String rawAction, int requestedPage, int size) throws SQLException {
        String action = rawAction != null && ACTIONS.containsKey(rawAction) ? rawAction : null;
        String where = action == null ? "" : " WHERE l.ACTION=?";
        try (var c = connections.open()) {
            long total;
            try (var s = c.prepareStatement("SELECT COUNT(*) FROM ADMIN_ACTION_LOG l" + where)) {
                if (action != null) s.setString(1, action);
                try (var r = s.executeQuery()) { r.next(); total = r.getLong(1); }
            } catch (SQLException e) {
                if (missingTable(e)) return new LogPage(List.of(), 0, 1, 1, action);
                throw e;
            }
            int pages = (int) Math.max(1, (total + size - 1) / size), page = Math.min(Math.max(1, requestedPage), pages);
            var out = new ArrayList<LogRow>();
            try (var s = c.prepareStatement("SELECT l.CREATED_AT,u.NICKNAME,u.LOGIN_ID,l.ACTION,l.DETAIL FROM ADMIN_ACTION_LOG l "
                    + "LEFT JOIN APP_USER u ON u.USER_ID=l.ADMIN_ID" + where + " ORDER BY l.LOG_ID DESC LIMIT " + size + " OFFSET ?")) {
                int i = 1;
                if (action != null) s.setString(i++, action);
                s.setInt(i, (page - 1) * size);
                try (var r = s.executeQuery()) {
                    while (r.next()) {
                        String who = r.getString(2) == null ? "(삭제된 계정)" : r.getString(2) + " (@" + r.getString(3) + ")";
                        out.add(new LogRow(time(r.getObject(1, LocalDateTime.class)), who, ACTIONS.getOrDefault(r.getString(4), r.getString(4)), r.getString(4), r.getString(5)));
                    }
                }
            }
            return new LogPage(out, total, page, pages, action);
        }
    }

    // ---------- helpers ----------

    /** A single number; -1 when the table does not exist in this database (an optional feature not installed yet). */
    private static long count(Connection c, String sql, Object... params) throws SQLException {
        try (var s = c.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) s.setObject(i + 1, params[i]);
            try (var r = s.executeQuery()) { r.next(); return r.getLong(1); }
        } catch (SQLException e) {
            if (missingTable(e)) return -1;
            throw e;
        }
    }

    private static boolean missingTable(SQLException e) {
        return e.getErrorCode() == 1146 || "42S02".equals(e.getSQLState()) || "42S04".equals(e.getSQLState()) || "42102".equals(e.getSQLState());
    }

    private static String excerpt(String text) {
        if (text == null) return "";
        String flat = text.replaceAll("\\s+", " ").strip();
        return flat.length() > 80 ? flat.substring(0, 80) + "…" : flat;
    }

    private static String day(LocalDateTime at) { return at == null ? "" : DAY.format(at); }
    private static String time(LocalDateTime at) { return at == null ? "" : TIME.format(at); }
}
