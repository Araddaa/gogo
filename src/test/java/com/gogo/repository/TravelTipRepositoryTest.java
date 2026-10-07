package com.gogo.repository;
import com.gogo.config.ApiException;
import com.gogo.service.*;
import com.google.gson.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
class TravelTipRepositoryTest {
    @Test void tipCardsUseOwnReviewPhotosAndCatalogFallbackWithoutLoadingBlobs()throws Exception{
        try(var f=new TravelNoteFixture()){
            f.create("기존 사진 없는 메모","2026-10-01");f.execute("UPDATE TOURISM_PLACE SET IMAGE_URL='https://example.com/place.jpg' WHERE PLACE_ID=100");
            var reviews=new ReviewRepository(f::open);reviews.save(1,draft("{\"content\":\"사진 팁\",\"tags\":[]}"),List.of(),List.of(new byte[]{1},new byte[]{2}));var feed=new TravelTipRepository(f::open);
            var items=(List<Map<String,Object>>)feed.list(TravelNoteService.query(null,null,null,null),null).get("items");
            var review=items.stream().filter(i->"REVIEW".equals(i.get("source"))).findFirst().orElseThrow();var legacy=items.stream().filter(i->"NOTE".equals(i.get("source"))).findFirst().orElseThrow();
            assertNotNull(review.get("photoId"));assertEquals(2L,review.get("photoCount"));assertNull(legacy.get("photoId"),"overlapping legacy IDs must not borrow review photos");assertEquals("https://example.com/place.jpg",legacy.get("placeImageUrl"));assertFalse(review.containsKey("imageData"));
            reviews.save(1,draft("{\"content\":\"사진 없는 팁\",\"tags\":[]}"),List.of(),List.of());items=(List<Map<String,Object>>)feed.list(TravelNoteService.query(null,null,null,null),null).get("items");assertTrue(items.stream().allMatch(i->i.get("photoId")==null&&"https://example.com/place.jpg".equals(i.get("placeImageUrl"))));
            f.execute("UPDATE TOURISM_PLACE SET IMAGE_URL='javascript:alert(1)' WHERE PLACE_ID=100");items=(List<Map<String,Object>>)feed.list(TravelNoteService.query(null,null,null,null),null).get("items");assertTrue(items.stream().allMatch(i->i.get("placeImageUrl")==null));
        }
    }
    private static ReviewService.Draft draft(String tip){return ReviewService.draft(JsonParser.parseString("{\"placeId\":100,\"rating\":4,\"title\":\"즐거웠어요\",\"content\":\"다시 가고 싶어요\",\"tip\":"+tip+"}").getAsJsonObject());}
    @Test void reviewAndTipSaveTogetherAndLegacyIsNotConverted()throws Exception{
        try(var f=new TravelNoteFixture()){
            f.create("기존 여행 메모","2026-10-01");var reviews=new ReviewRepository(f::open);var feed=new TravelTipRepository(f::open);
            reviews.save(1,draft("{\"content\":\"아침에 사진을 찍어요\",\"visitDate\":\"2026-10-01\",\"tags\":[\"PHOTO\"]}"));
            var result=feed.list(TravelNoteService.query(null,null,null,null),1L);assertEquals(2L,result.get("total"));
            var items=(List<Map<String,Object>>)result.get("items");assertTrue(items.stream().anyMatch(i->i.get("source").equals("NOTE")&&i.get("rating")==null));assertTrue(items.stream().anyMatch(i->i.get("source").equals("REVIEW")&&i.get("rating").toString().equals("4")));
            assertEquals(1L,feed.list(TravelNoteService.query(null,"PHOTO",null,null),null).get("total"));
            assertEquals(1L,feed.list(TravelNoteService.query("사진",null,null,null),null).get("total"));
            assertEquals(1L,feed.list(TravelNoteService.query(null,"WAIT",null,null),null).get("total"));
            var mine=(Map<String,Object>)reviews.list(100,1L,"latest",0,true).get("mine");assertNotNull(mine.get("tip"));
            long id=((Number)mine.get("reviewId")).longValue();reviews.save(1,new ReviewService.Draft(100,5,"수정","팁 없는 기존 API 요청"));assertEquals(1,f.count("PLACE_REVIEW_TIP"),"omitted tip preserves the existing tip");
            reviews.save(1,draft("null"));assertEquals(0,f.count("PLACE_REVIEW_TIP_TAG"));assertEquals(1L,feed.list(TravelNoteService.query(null,null,null,null),null).get("total"));
            reviews.save(1,draft("{\"content\":\"팁\",\"tags\":[]}"));assertEquals(1,f.count("PLACE_REVIEW_TIP"));
            assertThrows(ApiException.class,()->reviews.delete(2,100,id));reviews.delete(1,100,id);assertEquals(0,f.count("PLACE_REVIEW_TIP"));assertEquals(1,f.count("TRAVEL_NOTE"));
        }
    }
    @Test void invalidPhotosRollbackReviewAndTipAndHiddenOrInactiveSourcesAreExcluded()throws Exception{
        try(var f=new TravelNoteFixture()){
            var reviews=new ReviewRepository(f::open);var tip=draft("{\"content\":\"팁\",\"tags\":[\"WAIT\"]}");
            assertThrows(ApiException.class,()->reviews.save(1,tip,List.of(999L),List.of()));assertEquals(0,f.count("PLACE_REVIEW"));assertEquals(0,f.count("PLACE_REVIEW_TIP"));
            long note=f.create("기존 메모","2026-10-01");reviews.save(1,tip);f.execute("UPDATE TRAVEL_NOTE SET IS_HIDDEN=1 WHERE POST_ID="+note);
            var feed=new TravelTipRepository(f::open);assertEquals(1L,feed.list(TravelNoteService.query(null,null,null,null),null).get("total"));f.execute("UPDATE APP_USER SET IS_ACTIVE=0 WHERE USER_ID=1");assertEquals(0L,feed.list(TravelNoteService.query(null,null,null,null),null).get("total"));
        }
    }
    @Test void tipsWithoutLegacySchemaStillFilterAndPage()throws Exception{
        try(var f=new TravelNoteFixture()){
            f.execute("DROP TABLE TRAVEL_NOTE_REPORT");f.execute("DROP TABLE TRAVEL_NOTE_HELPFUL");f.execute("DROP TABLE TRAVEL_NOTE_POST_TAG");f.execute("DROP TABLE TRAVEL_NOTE");
            var reviews=new ReviewRepository(f::open);reviews.save(1,draft("{\"content\":\"주차 100%_팁\",\"tags\":[\"WAIT\"]}"));var feed=new TravelTipRepository(f::open);
            assertEquals(1L,feed.list(TravelNoteService.query("100%_","WAIT","visited","999"),null).get("total"));assertEquals(0L,feed.list(TravelNoteService.query("없는 팁",null,null,null),null).get("total"));
        }
    }
}
