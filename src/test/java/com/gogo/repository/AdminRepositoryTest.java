package com.gogo.repository;

import com.gogo.config.ApiException;
import com.gogo.service.TravelNoteService;
import java.sql.*;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Isolated H2 database: no .env, network or production initialization. */
class AdminRepositoryTest {
    private final String url = "jdbc:h2:mem:admin_" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1";
    /** 2026-10-11 15:00 in Seoul. */
    private final Clock clock = Clock.fixed(Instant.parse("2026-10-11T06:00:00Z"), TravelNoteService.ZONE);
    private AdminRepository admins;

    private Connection open() throws SQLException { return DriverManager.getConnection(url, "sa", ""); }
    private void execute(String sql) throws SQLException { try (var c = open(); var s = c.createStatement()) { s.execute(sql); } }
    private long count(String sql) throws SQLException { try (var c = open(); var s = c.createStatement(); var r = s.executeQuery(sql)) { r.next(); return r.getLong(1); } }

    @BeforeEach void setUp() throws SQLException {
        execute("CREATE TABLE APP_USER(USER_ID BIGINT PRIMARY KEY,LOGIN_ID VARCHAR(50),NICKNAME VARCHAR(50),USER_ROLE VARCHAR(10),IS_ACTIVE TINYINT DEFAULT 1,DEACTIVATED_AT DATETIME NULL,CREATED_AT DATETIME DEFAULT CURRENT_TIMESTAMP)");
        execute("INSERT INTO APP_USER(USER_ID,LOGIN_ID,NICKNAME,USER_ROLE,IS_ACTIVE,CREATED_AT) VALUES"
                + "(1,'boss','대장','ADMIN',1,'2026-09-01 10:00:00'),(2,'trip_lover','여행자','USER',1,'2026-10-11 09:00:00'),"
                + "(3,'tripper','떠남','USER',0,'2026-10-09 23:59:00'),(4,'x%y','퍼센트','USER',1,'2026-10-11 00:00:00')");
        execute("CREATE TABLE REMEMBER_LOGIN(TOKEN_HASH CHAR(64) PRIMARY KEY,USER_ID BIGINT)");
        execute("INSERT INTO REMEMBER_LOGIN VALUES('a',2),('b',2),('c',1)");
        execute("CREATE TABLE ADMIN_ACTION_LOG(LOG_ID BIGINT AUTO_INCREMENT PRIMARY KEY,ADMIN_ID BIGINT,ACTION VARCHAR(40),DETAIL VARCHAR(300) DEFAULT '',CREATED_AT DATETIME DEFAULT CURRENT_TIMESTAMP)");
        execute("CREATE TABLE PLACE_REVIEW(REVIEW_ID BIGINT PRIMARY KEY,PLACE_ID BIGINT,USER_ID BIGINT,TITLE VARCHAR(80),CONTENT VARCHAR(1000))");
        execute("INSERT INTO PLACE_REVIEW VALUES(10,100,2,'좋아요','정말 좋았어요'),(11,100,4,'별로','광고 같아요'),(12,101,2,'두번째','또 갔어요')");
        admins = new AdminRepository(this::open, clock);
    }

    @Test void adminRoleRequiresAnActiveAccount() throws SQLException {
        assertTrue(admins.isAdmin(1));
        assertFalse(admins.isAdmin(2));
        execute("UPDATE APP_USER SET IS_ACTIVE=0 WHERE USER_ID=1");
        assertFalse(admins.isAdmin(1));
    }

    @Test void searchMatchesLoginIdOrNicknameAndTreatsWildcardsLiterally() throws SQLException {
        var all = admins.users("all", "", 1);
        assertEquals(4, all.total());
        assertEquals(1, all.rows().get(0).userId(), "admins are listed first");
        assertEquals(1, all.from());
        assertEquals(4, all.to());
        assertEquals(2, admins.users("all", "trip", 1).total());
        assertEquals(1, admins.users("all", "여행", 1).total());
        assertEquals(1, admins.users("all", "%", 1).total());
        assertEquals(0, admins.users("all", "_x", 1).total());
        assertEquals(1, admins.users("all", "", 99).page(), "page is clamped to what exists");
    }

    @Test void filtersCountEachGroupWithinTheSearch() throws SQLException {
        var page = admins.users("inactive", "", 1);
        assertEquals("inactive", page.filter());
        assertEquals(1, page.total());
        assertEquals(3, page.rows().get(0).userId());
        assertEquals(4L, page.counts().get("all"));
        assertEquals(1L, page.counts().get("admin"));
        assertEquals(3L, page.counts().get("active"));
        assertEquals(1L, admins.users("bogus", "trip", 1).counts().get("inactive"));
        assertEquals("all", admins.users("bogus", "", 1).filter());
        // /admin/users without ?filter= or ?q=
        var plain = admins.users(null, null, 1);
        assertEquals("all", plain.filter());
        assertEquals(4, plain.total());
    }

    @Test void activityIsCountedAndMissingTablesAreUnknown() throws SQLException {
        var rows = admins.users("all", "trip_lover", 1).rows();
        assertEquals(2, rows.get(0).reviews());
        assertEquals(-1, rows.get(0).notes(), "TRAVEL_NOTE is not installed in this database");
        assertEquals(0, admins.users("all", "boss", 1).rows().get(0).reviews());
    }

    @Test void overviewAndSignupTrendUseSeoulDays() throws SQLException {
        var o = admins.overview();
        assertEquals(3, o.activeUsers());
        assertEquals(1, o.admins());
        assertEquals(1, o.inactiveUsers());
        assertEquals(2, o.newToday());
        assertEquals(3, o.newWeek());
        assertEquals(3, o.reviews());
        assertEquals(-1, o.notes());

        var days = admins.signups(14);
        assertEquals(14, days.size());
        assertEquals("2026-09-28", days.get(0).date());
        var today = days.get(13);
        assertTrue(today.today());
        assertEquals(2, today.count());
        assertEquals(1, days.get(11).count());
        assertEquals(0, days.get(12).count());
        assertEquals(3, days.stream().mapToLong(AdminRepository.DayCount::count).sum(), "the September sign-up is outside the window");
    }

    @Test void roleAndActiveChanges() throws SQLException {
        admins.setRole(2, true);
        assertTrue(admins.isAdmin(2));
        admins.setRole(2, false);
        assertFalse(admins.isAdmin(2));

        admins.setActive(2, false);
        assertFalse(admins.user(2).active());
        assertEquals(0, count("SELECT COUNT(*) FROM REMEMBER_LOGIN WHERE USER_ID=2"), "deactivation ends remembered logins");
        assertEquals(1, count("SELECT COUNT(*) FROM REMEMBER_LOGIN WHERE USER_ID=1"));
        admins.setActive(2, true);
        assertTrue(admins.user(2).active());
        assertEquals(0, count("SELECT COUNT(*) FROM APP_USER WHERE USER_ID=2 AND DEACTIVATED_AT IS NOT NULL"));

        assertEquals(404, assertThrows(ApiException.class, () -> admins.setRole(99, true)).status);
        assertEquals(404, assertThrows(ApiException.class, () -> admins.user(99)).status);
    }

    @Test void logIsNewestFirstFilterableAndLabelled() throws SQLException {
        admins.log(1, "USER_ROLE", "여행자 (@trip_lover) → 관리자");
        admins.log(1, "CLEAR_ERRORS", "3건");
        var log = admins.recentLog(20);
        assertEquals(2, log.size());
        assertEquals("오류 기록 비우기", log.get(0).action());
        assertEquals("CLEAR_ERRORS", log.get(0).actionCode());
        assertEquals("대장 (@boss)", log.get(0).admin());
        var roles = admins.logs("USER_ROLE", 1);
        assertEquals(1, roles.total());
        assertEquals("USER_ROLE", roles.action());
        assertNull(admins.logs("DROP TABLE", 1).action(), "unknown filters show everything");
        assertThrows(IllegalArgumentException.class, () -> admins.log(1, "DROP", ""));
    }

    @Test void reportsAreOptionalTables() throws SQLException {
        assertEquals(-1, admins.openReports());
        assertTrue(admins.noteReportCounts().isEmpty());
        assertEquals(0, admins.reviewReports(1).total());

        execute("CREATE TABLE TRAVEL_NOTE_REPORT(REPORT_ID BIGINT PRIMARY KEY,STATUS VARCHAR(12))");
        execute("INSERT INTO TRAVEL_NOTE_REPORT VALUES(1,'OPEN'),(2,'RESOLVED'),(3,'OPEN')");
        assertEquals(2, admins.openReports());
        var counts = admins.noteReportCounts();
        assertEquals(2L, counts.get("OPEN"));
        assertEquals(0L, counts.get("DISMISSED"));
        assertEquals(3L, counts.get("ALL"));
    }

    @Test void reviewReportsAreGroupedPerReview() throws SQLException {
        execute("CREATE TABLE TOURISM_PLACE(PLACE_ID BIGINT PRIMARY KEY,PLACE_NAME VARCHAR(200),IS_ACTIVE TINYINT)");
        execute("INSERT INTO TOURISM_PLACE VALUES(100,'경복궁',1)");
        execute("CREATE TABLE PLACE_REVIEW_REPORT(REVIEW_ID BIGINT,USER_ID BIGINT,REASON VARCHAR(300),CREATED_AT DATETIME,PRIMARY KEY(REVIEW_ID,USER_ID))");
        execute("INSERT INTO PLACE_REVIEW_REPORT VALUES(11,1,'광고','2026-10-10 10:00:00'),(11,2,'도배','2026-10-11 10:00:00'),(12,4,'욕설','2026-10-09 10:00:00')");
        var page = admins.reviewReports(1);
        assertEquals(2, page.total());
        var first = page.rows().get(0);
        assertEquals(11, first.reviewId());
        assertEquals(2, first.reports());
        assertEquals("경복궁", first.place());
        assertEquals("퍼센트", first.author());
        assertEquals(java.util.List.of("도배", "광고"), first.reasons());
        assertEquals("—", page.rows().get(1).place(), "a place missing from the catalog still lists the review");
    }
}
