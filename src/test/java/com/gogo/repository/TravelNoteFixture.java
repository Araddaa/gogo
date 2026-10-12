package com.gogo.repository;

import com.gogo.model.Place;
import com.gogo.service.TravelNoteService;
import com.google.gson.*;
import java.nio.file.*;
import java.sql.*;
import java.time.*;
import java.util.*;

/** Entirely isolated: no Database.open(), .env, network, or production initialization. */
public final class TravelNoteFixture implements AutoCloseable {
    public final Clock clock=Clock.fixed(Instant.parse("2026-10-05T15:00:00Z"),TravelNoteService.ZONE);
    private final String url="jdbc:h2:mem:notes_"+UUID.randomUUID()+";MODE=MySQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000";
    public final TravelNoteRepository notes;
    public final TravelNoteService service;
    public TravelNoteFixture() throws Exception {
        execute("CREATE TABLE APP_USER(USER_ID BIGINT PRIMARY KEY,NICKNAME VARCHAR(80),USER_ROLE VARCHAR(10),IS_ACTIVE TINYINT DEFAULT 1)");
        execute("INSERT INTO APP_USER VALUES(1,'작성자','USER',1),(2,'다른 여행자','USER',1),(3,'관리자','ADMIN',1),(4,'탈퇴자','USER',0)");
        execute("CREATE TABLE TOURISM_REGION(REGION_ID BIGINT PRIMARY KEY,REGION_NAME VARCHAR(200),KTO_LDONG_REGN_CD VARCHAR(20),IS_ACTIVE TINYINT,IS_SUPPORTED TINYINT)");
        execute("INSERT INTO TOURISM_REGION VALUES(10,'종로구','11',1,1),(20,'서귀포시','50',1,1)");
        execute("CREATE TABLE TOURISM_PLACE(PLACE_ID BIGINT PRIMARY KEY,REGION_ID BIGINT,PLACE_NAME VARCHAR(200),IS_ACTIVE TINYINT)");
        execute("INSERT INTO TOURISM_PLACE VALUES(100,10,'경복궁',1),(200,20,'제주 100%_길',1),(300,10,'비활성 장소',0)");
        execute("ALTER TABLE TOURISM_PLACE ADD COLUMN IMAGE_URL VARCHAR(2048)");
        migrate();
        String reviews=Files.readString(Path.of("src/main/resources/db/reviews.sql")).replaceAll("(?m)^--[^\\r\\n]*","").replace("ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci","");
        for(String statement:reviews.split(";"))if(!statement.isBlank())execute(statement);
        notes=new TravelNoteRepository(this::open,clock,()->List.of(
            new Place(100,10,"종로구","11","서울특별시","경복궁","서울",37.5,127,"KTO","1",null,List.of(),"12",null,null),
            new Place(200,20,"서귀포시","50","제주특별자치도","제주 100%_길","제주",33.3,126,null,null,null,List.of(),null,null,null)));
        service=new TravelNoteService(notes,clock);
    }
    public Connection open() throws SQLException { return DriverManager.getConnection(url,"sa",""); }
    public void execute(String sql) throws SQLException { try(var c=open();var s=c.createStatement()) { s.execute(sql); } }
    public long count(String table) throws SQLException {
        if(!table.matches("[A-Z_]+"))throw new IllegalArgumentException();
        try(var c=open();var s=c.createStatement();var r=s.executeQuery("SELECT COUNT(*) FROM "+table)) { r.next();return r.getLong(1); }
    }
    public void migrate() throws Exception {
        String sql=Files.readString(Path.of("db/migrations/20261006_travel_notes.sql"));
        sql=sql.replaceAll("(?m)^--[^\\r\\n]*","").replace("SET NAMES utf8mb4;","")
            .replace("ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci","");
        for(String statement:sql.split(";"))if(!statement.isBlank())execute(statement);
    }
    public JsonObject draft(String title,String visit) {
        var body=new JsonObject();body.addProperty("action","CREATE");body.addProperty("placeId",100);
        body.addProperty("title",title);body.addProperty("visitDate",visit);body.addProperty("warning","입구를 찾느라 오래 걸렸어요.");body.addProperty("tip","동쪽 입구로 가세요.");
        var tags=new JsonArray();tags.add("ENTRANCE");tags.add("WAIT");body.add("tags",tags);return body;
    }
    public long create(String title,String visit) throws Exception { return ((Number)service.submit(1,draft(title,visit)).get("postId")).longValue(); }
    @Override public void close() throws SQLException { execute("SHUTDOWN"); }
}
