package com.gogo.service;

import com.gogo.config.ApiException;
import com.gogo.repository.TravelNoteFixture;
import com.google.gson.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.time.*;
import static org.junit.jupiter.api.Assertions.*;

class TravelNoteServiceTest {
    TravelNoteFixture f;
    @BeforeEach void setup() throws Exception { f=new TravelNoteFixture(); }
    @AfterEach void close() throws Exception { if(f!=null)f.close(); }
    @ParameterizedTest @ValueSource(strings={"2026-10-07","2026-02-30","2026-2-03","1899-12-31","tomorrow",""})
    void rejectsFutureAndInvalidDates(String date) { assertTrue(assertThrows(TravelNoteService.ValidationException.class,()->f.service.draft(f.draft("제목",date))).fields.containsKey("visitDate")); }
    @Test void visitDateUsesKoreanMidnight() {
        var before=new TravelNoteService(f.notes,Clock.fixed(Instant.parse("2026-10-05T14:59:59Z"),ZoneOffset.UTC));
        assertThrows(TravelNoteService.ValidationException.class,()->before.draft(f.draft("제목","2026-10-06")));
        assertEquals(LocalDate.of(2026,10,6),f.service.draft(f.draft("제목","2026-10-06")).visitDate());
    }
    @Test void collectsAllFieldErrorsAndRetainsPlainTextHtml() {
        var body=f.draft(" ","2026-10-07");body.addProperty("warning","");body.addProperty("tip",7);body.remove("placeId");body.add("tags",new JsonArray());
        var errors=assertThrows(TravelNoteService.ValidationException.class,()->f.service.draft(body)).fields;
        for(String key:new String[]{"title","visitDate","warning","tip","placeId","tags"})assertTrue(errors.containsKey(key));
        var html=f.draft("<img src=x onerror=alert(1)>","2026-10-01");assertEquals(html.get("title").getAsString(),f.service.draft(html).title());
    }
    @Test void validatesLimitsTypesAndDuplicateTags() {
        var body=f.draft("a".repeat(101),"2026-10-01");body.addProperty("warning","a".repeat(3001));body.addProperty("tip","a".repeat(2001));body.getAsJsonArray("tags").add("WAIT");
        var errors=assertThrows(TravelNoteService.ValidationException.class,()->f.service.draft(body)).fields;assertEquals(4,errors.size());
        var invalid=f.draft("タイトル","2026-10-01");invalid.addProperty("placeId","100");
        assertTrue(assertThrows(TravelNoteService.ValidationException.class,()->f.service.draft(invalid)).fields.containsKey("placeId"));
    }
    @Test void queriesHaveAllowlistedSortAndEncodedPersistentConditions() {
        var q=TravelNoteService.query("경복궁 & 입구","WAIT","visited","2");assertTrue(q.parameters(3).contains("%26"));assertTrue(q.parameters(3).endsWith("sort=visited&page=3"));
        assertThrows(ApiException.class,()->TravelNoteService.query(null,null,"latest; DROP TABLE APP_USER",null));
        assertThrows(ApiException.class,()->TravelNoteService.query(null,"FAKE",null,null));assertThrows(ApiException.class,()->TravelNoteService.query(null,null,null,"0"));
    }
    @Test void rejectsForgedAdminAndInvalidHelpfulType() throws Exception {
        long id=f.create("제목","2026-10-01");var body=new JsonObject();body.addProperty("action","MODERATE");body.addProperty("postId",id);body.addProperty("operation","HIDE");body.addProperty("moderatorNote","숨김");body.addProperty("isAdmin",true);body.addProperty("userId",3);
        assertEquals(403,assertThrows(ApiException.class,()->f.service.submit(2,body)).status);
        body.addProperty("action","HELPFUL");body.addProperty("helpful","true");assertEquals(400,assertThrows(ApiException.class,()->f.service.submit(2,body)).status);
    }
}
