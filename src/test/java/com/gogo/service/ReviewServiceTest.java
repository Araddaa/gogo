package com.gogo.service;
import com.gogo.config.ApiException;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class ReviewServiceTest {
    @Test void tipIsOptionalAndDatesTagsAndTextAreValidated(){
        var body=JsonParser.parseString("{\"placeId\":1,\"rating\":4,\"title\":\"후기\",\"content\":\"경험\"}").getAsJsonObject();assertFalse(ReviewService.draft(body).tipProvided());
        body.add("tip",JsonParser.parseString("{\"content\":\" 아침 사진 추천 \",\"visitDate\":\"2026-01-01\",\"tags\":[\"PHOTO\",\"BEST_TIME\"]}"));assertEquals("아침 사진 추천",ReviewService.draft(body).tip().content());
        for(String bad:new String[]{"{\"content\":\"\",\"tags\":[]}","{\"content\":\"팁\",\"visitDate\":\"2999-01-01\",\"tags\":[]}","{\"content\":\"팁\",\"tags\":[\"BAD\"]}","{\"content\":\"팁\",\"tags\":[\"WAIT\",\"WAIT\"]}","[]"}){body.add("tip",JsonParser.parseString(bad));assertThrows(ApiException.class,()->ReviewService.draft(body));}
        body.add("tip",com.google.gson.JsonNull.INSTANCE);assertTrue(ReviewService.draft(body).tipProvided());assertNull(ReviewService.draft(body).tip());
    }
    @Test void validatesAndTrims(){var draft=ReviewService.draft(JsonParser.parseString("{\"placeId\":1,\"rating\":4,\"title\":\" 좋았어요 \",\"content\":\"<script>text</script>\"}").getAsJsonObject());assertEquals(4,draft.rating());assertEquals("좋았어요",draft.title());assertEquals("<script>text</script>",draft.content());}
    @Test void rejectsInvalidStarsAndIds(){for(String value:new String[]{"0","6","1.5","\"3\""}){var b=JsonParser.parseString("{\"placeId\":1,\"rating\":"+value+",\"title\":\"a\",\"content\":\"b\"}").getAsJsonObject();assertThrows(ApiException.class,()->ReviewService.draft(b));}}
    @Test void validatesLengthsAndSort(){var b=JsonParser.parseString("{\"title\":\"  \"}").getAsJsonObject();assertThrows(ApiException.class,()->ReviewService.text(b,"title",1,80));b.addProperty("content","가".repeat(1001));assertThrows(ApiException.class,()->ReviewService.text(b,"content",1,1000));assertThrows(ApiException.class,()->ReviewService.order("latest; DROP TABLE"));assertTrue(ReviewService.order("low").contains("RATING ASC"));}
}
