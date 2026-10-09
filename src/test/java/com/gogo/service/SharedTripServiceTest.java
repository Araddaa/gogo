package com.gogo.service;
import com.gogo.config.ApiException;
import com.google.gson.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class SharedTripServiceTest {
    @Test void malformedPanelFlagsReturnValidationErrorsWithoutChangingState(){
        var state=SharedTripService.initial();var original=state.deepCopy();
        for(String value:java.util.List.of("null","[]","{}","1","\"true\"")){
            var visibility=op("{\"action\":\"PANEL_VISIBILITY\",\"hidden\":"+value+"}");
            assertEquals(400,assertThrows(ApiException.class,()->SharedTripService.apply(state,visibility,null,1)).status);
            var layout=op("{\"action\":\"PANEL_LAYOUT\",\"panel\":\"SEARCH\",\"x\":0.2,\"y\":0.3,\"width\":340,\"height\":220,\"open\":"+value+"}");
            assertEquals(400,assertThrows(ApiException.class,()->SharedTripService.apply(state,layout,null,1)).status);
            assertEquals(original,state);
        }
    }
    @Test void archiveRemovalRequiresMembershipAndFinishedRoom(){
        var state=SharedTripService.initial();
        assertEquals(409,assertThrows(ApiException.class,()->SharedTripService.requireArchiveRemoval(state,"OWNER")).status);
        state.addProperty("closed",true);
        for(String role:java.util.List.of("OWNER","EDITOR","VIEWER"))assertDoesNotThrow(()->SharedTripService.requireArchiveRemoval(state,role));
        assertThrows(ApiException.class,()->SharedTripService.requireArchiveRemoval(state,null));
        assertThrows(ApiException.class,()->SharedTripService.requireArchiveRemoval(state,"OTHER"));
    }
    @Test void roomDeparturePermissionsAndClosedState(){
        assertDoesNotThrow(()->SharedTripService.requireDeparture("OWNER",true));
        for(String role:java.util.List.of("EDITOR","VIEWER")){
            assertDoesNotThrow(()->SharedTripService.requireDeparture(role,false));
            assertThrows(ApiException.class,()->SharedTripService.requireDeparture(role,true));
        }
        assertThrows(ApiException.class,()->SharedTripService.requireDeparture("OWNER",false));
        assertThrows(ApiException.class,()->SharedTripService.requireDeparture(null,false));
        assertThrows(ApiException.class,()->SharedTripService.requireDeparture(null,true));
        var state=SharedTripService.initial();assertFalse(SharedTripService.closed(state));state.addProperty("closed",true);assertTrue(SharedTripService.closed(state));
        assertThrows(ApiException.class,()->SharedTripService.requireOpen(state));
        assertThrows(ApiException.class,()->SharedTripService.apply(state,op("{\"action\":\"OPTIMIZE\"}"),null,1));
    }
    @Test void drawingsCanExceedOneHundredStrokes(){
        var draw=op("{\"action\":\"DRAW\",\"color\":\"#3866ff\",\"points\":[[37,127],[37.1,127.1]]}");
        var state=SharedTripService.initial();for(int i=0;i<150;i++)state=SharedTripService.apply(state,draw,null,1);
        assertEquals(150,state.getAsJsonArray("strokes").size());
    }
    @Test void optimizationReassignsDatesAndPreservesAllPlacesAndOtherState(){
        var state=SharedTripService.initial();
        for(int i=0;i<4;i++){var place=place(i+1);place.addProperty("latitude",37);place.addProperty("longitude",new double[]{127,127.3,127.1,127.2}[i]);state=SharedTripService.apply(state,op("{\"action\":\"ADD\",\"placeId\":"+(i+1)+",\"day\":1}"),place,1);}
        state=add(state,5,2);state.getAsJsonArray("stops").get(4).getAsJsonObject().addProperty("latitude",37);state.getAsJsonArray("stops").get(4).getAsJsonObject().addProperty("longitude",127.4);state.add("strokes",new JsonArray());
        var optimized=SharedTripService.apply(state,op("{\"action\":\"OPTIMIZE\"}"),null,1);
        var stops=optimized.getAsJsonArray("stops");
        assertEquals(1,stops.get(0).getAsJsonObject().get("placeId").getAsInt());
        assertEquals(3,stops.get(1).getAsJsonObject().get("placeId").getAsInt());
        assertEquals(4,stops.get(2).getAsJsonObject().get("placeId").getAsInt());
        assertEquals(2,stops.get(3).getAsJsonObject().get("placeId").getAsInt());
        assertEquals(state.getAsJsonArray("stops").get(4),stops.get(4));
        assertTrue(stops.asList().stream().anyMatch(p->p.getAsJsonObject().get("day").getAsInt()==1));
        assertTrue(stops.asList().stream().anyMatch(p->p.getAsJsonObject().get("day").getAsInt()==2));
        assertTrue(stops.asList().stream().limit(4).anyMatch(p->p.getAsJsonObject().get("day").getAsInt()==2));
        assertEquals(state.get("strokes"),optimized.get("strokes"));
        assertEquals(optimized,SharedTripService.apply(optimized,op("{\"action\":\"OPTIMIZE\"}"),null,1));
        assertEquals(2,state.getAsJsonArray("stops").get(1).getAsJsonObject().get("placeId").getAsInt());
        state.getAsJsonArray("stops").get(1).getAsJsonObject().remove("latitude");var invalid=state;
        assertThrows(ApiException.class,()->SharedTripService.apply(invalid,op("{\"action\":\"OPTIMIZE\"}"),null,1));
    }
    @Test void unassignedPlacesAreAllocatedWithoutDroppingAnyAndLongDaysWarn(){
        var state=SharedTripService.initial();state.addProperty("dayCount",1);
        for(int i=1;i<=8;i++){var p=place(i);p.addProperty("latitude",37);p.addProperty("longitude",127+i*.001);state=SharedTripService.apply(state,op("{\"action\":\"ADD\",\"placeId\":"+i+"}"),p,1);}
        assertTrue(state.getAsJsonArray("stops").asList().stream().allMatch(p->p.getAsJsonObject().get("day").getAsInt()==0));
        var planned=SharedTripService.apply(state,op("{\"action\":\"OPTIMIZE\"}"),null,1);
        assertEquals(8,planned.getAsJsonArray("stops").size());assertTrue(planned.has("optimizationWarning"));
        assertTrue(planned.getAsJsonArray("stops").asList().stream().allMatch(p->p.getAsJsonObject().get("day").getAsInt()==1));
        state.addProperty("dayCount",7);planned=SharedTripService.apply(state,op("{\"action\":\"OPTIMIZE\"}"),null,1);assertFalse(planned.has("optimizationWarning"));
        assertEquals(7,planned.getAsJsonArray("stops").asList().stream().map(p->p.getAsJsonObject().get("day").getAsInt()).distinct().count());
    }
    @Test void eraserDeletesOnlySelectedOwnStroke() {
        var draw=op("{\"action\":\"DRAW\",\"color\":\"#3866ff\",\"points\":[[37,127],[37.1,127.1]]}");
        var s=SharedTripService.apply(SharedTripService.initial(),draw,null,1);
        s=SharedTripService.apply(s,draw,null,2);
        String own=s.getAsJsonArray("strokes").get(0).getAsJsonObject().get("id").getAsString();
        String other=s.getAsJsonArray("strokes").get(1).getAsJsonObject().get("id").getAsString();
        var erase=op("{\"action\":\"DRAW_ERASE\",\"strokeId\":\""+own+"\"}");
        var erased=SharedTripService.apply(s,erase,null,1);
        assertEquals(1,erased.getAsJsonArray("strokes").size());
        assertEquals(other,erased.getAsJsonArray("strokes").get(0).getAsJsonObject().get("id").getAsString());
        assertEquals(2,s.getAsJsonArray("strokes").size());
        assertEquals(erased,SharedTripService.apply(erased,erase,null,1));
        var original=s;
        assertThrows(ApiException.class,()->SharedTripService.apply(original,erase,null,2));
        assertThrows(ApiException.class,()->SharedTripService.apply(original,erase,null,0));
        assertThrows(ApiException.class,()->SharedTripService.apply(original,op("{\"action\":\"DRAW_ERASE\",\"strokeId\":\"bad\"}"),null,1));
    }
    @Test void resetPanelsRestoresGeometryWithoutChangingTrip(){var s=add(SharedTripService.initial(),1,2);s.addProperty("panelsHidden",true);s=SharedTripService.apply(s,op("{\"action\":\"PANEL_LAYOUT\",\"panel\":\"SEARCH\",\"x\":0.7,\"y\":0.5,\"width\":600,\"height\":500,\"open\":false}"),null,1);var original=s.deepCopy();var reset=SharedTripService.apply(s,op("{\"action\":\"PANELS_RESET\"}"),null,1);assertEquals(340,reset.getAsJsonObject("panels").getAsJsonObject("SEARCH").get("width").getAsInt());assertEquals(0,reset.getAsJsonObject("panels").getAsJsonObject("SEARCH").get("x").getAsInt());assertEquals(320,reset.getAsJsonObject("panels").getAsJsonObject("PLAN").get("height").getAsInt());assertTrue(reset.getAsJsonObject("panels").getAsJsonObject("PLAN").get("open").getAsBoolean());assertFalse(reset.get("panelsHidden").getAsBoolean());assertEquals(original.getAsJsonArray("stops"),reset.getAsJsonArray("stops"));assertEquals(original.get("title"),reset.get("title"));assertTrue(original.get("panelsHidden").getAsBoolean());}
    @Test void independentPanelsPreserveOtherPanelAndValidateSizes(){var s=SharedTripService.apply(SharedTripService.initial(),op("{\"action\":\"PANEL_LAYOUT\",\"panel\":\"SEARCH\",\"x\":0.2,\"y\":0.3,\"width\":400,\"height\":350,\"open\":true}"),null,1);s=SharedTripService.apply(s,op("{\"action\":\"PANEL_LAYOUT\",\"panel\":\"PLAN\",\"x\":0.6,\"y\":0.5,\"width\":500,\"height\":450,\"open\":false}"),null,1);assertEquals(400,s.getAsJsonObject("panels").getAsJsonObject("SEARCH").get("width").getAsInt());var finalState=s;assertThrows(ApiException.class,()->SharedTripService.apply(finalState,op("{\"action\":\"PANEL_LAYOUT\",\"panel\":\"SEARCH\",\"x\":0,\"y\":0,\"width\":999,\"height\":350,\"open\":true}"),null,1));}
    @Test void drawingUndoAndClearOnlyRemoveOwnStrokes(){var draw=op("{\"action\":\"DRAW\",\"color\":\"#3866ff\",\"points\":[[37,127],[37.1,127.1]]}");var s=SharedTripService.apply(SharedTripService.initial(),draw,null,1);s=SharedTripService.apply(s,draw,null,2);s=SharedTripService.apply(s,draw,null,1);s=SharedTripService.apply(s,op("{\"action\":\"DRAW_UNDO\"}"),null,1);assertEquals(2,s.getAsJsonArray("strokes").size());s=SharedTripService.apply(s,op("{\"action\":\"DRAW_CLEAR\"}"),null,1);assertEquals(1,s.getAsJsonArray("strokes").size());assertEquals(2,s.getAsJsonArray("strokes").get(0).getAsJsonObject().get("userId").getAsInt());var finalState=s;assertThrows(ApiException.class,()->SharedTripService.apply(finalState,op("{\"action\":\"DRAW\",\"color\":\"red\",\"points\":[[37,127],[37.1,127.1]]}"),null,1));assertThrows(ApiException.class,()->SharedTripService.apply(finalState,op("{\"action\":\"DRAW\",\"color\":\"#3866ff\",\"points\":[[999,127],[37.1,127.1]]}"),null,1));}
    @Test void sharesValidatedPanelLayout(){var s=SharedTripService.apply(SharedTripService.initial(),op("{\"action\":\"LAYOUT\",\"x\":0.4,\"y\":0.6,\"searchOpen\":true,\"planOpen\":false,\"hidden\":false}"),null,1);assertEquals(.4,s.getAsJsonObject("layout").get("x").getAsDouble());assertThrows(ApiException.class,()->SharedTripService.apply(s,op("{\"action\":\"LAYOUT\",\"x\":2,\"y\":0}"),null,1));}
    @Test void proposedPollIsSeparateUntilConfirmedAndClosesVoting(){
        var s=SharedTripService.apply(SharedTripService.initial(),op("{\"action\":\"PROPOSE\",\"placeId\":1,\"day\":2}"),place(1),11);assertEquals(0,s.getAsJsonArray("stops").size());String id=s.getAsJsonArray("polls").get(0).getAsJsonObject().get("pollId").getAsString();
        var vote=op("{\"action\":\"POLL_VOTE\",\"pollId\":\""+id+"\",\"vote\":\"YES\"}");s=SharedTripService.apply(s,vote,null,12);assertEquals("YES",s.getAsJsonArray("polls").get(0).getAsJsonObject().getAsJsonObject("votes").get("12").getAsString());
        var pending=s;assertThrows(ApiException.class,()->SharedTripService.apply(pending,op("{\"action\":\"PROPOSE\",\"placeId\":1,\"day\":1}"),place(1),12));
        var confirmed=SharedTripService.apply(s,op("{\"action\":\"POLL_DECIDE\",\"pollId\":\""+id+"\",\"decision\":\"CONFIRMED\"}"),null,1);assertEquals(2,confirmed.getAsJsonArray("stops").get(0).getAsJsonObject().get("day").getAsInt());assertThrows(ApiException.class,()->SharedTripService.apply(confirmed,vote,null,12));
    }
    @Test void pollRejectionDoesNotAddAndConfirmationNeverDuplicates(){
        var source=add(SharedTripService.initial(),1,1);var proposed=SharedTripService.apply(source,op("{\"action\":\"PROPOSE\",\"placeId\":1,\"day\":2}"),place(1),1);String id=proposed.getAsJsonArray("polls").get(0).getAsJsonObject().get("pollId").getAsString();
        var confirmed=SharedTripService.apply(proposed,op("{\"action\":\"POLL_DECIDE\",\"pollId\":\""+id+"\",\"decision\":\"CONFIRMED\"}"),null,1);assertEquals(1,confirmed.getAsJsonArray("stops").size());assertEquals(1,confirmed.getAsJsonArray("stops").get(0).getAsJsonObject().get("day").getAsInt());
        var rejected=SharedTripService.apply(proposed,op("{\"action\":\"POLL_DECIDE\",\"pollId\":\""+id+"\",\"decision\":\"HELD\"}"),null,1);assertEquals(source.getAsJsonArray("stops"),rejected.getAsJsonArray("stops"));
        assertThrows(ApiException.class,()->SharedTripService.apply(source,op("{\"action\":\"PROPOSE\",\"placeId\":1,\"day\":1}"),place(2),1));
    }
    @Test void validatesNightsAndKeepsLegacyDurationCompatible(){
        var source=SharedTripService.initial();
        var s=SharedTripService.apply(source,op("{\"action\":\"SETTINGS\",\"title\":\"여행\",\"dayCount\":3,\"nightCount\":1}"),null);
        assertEquals(1,s.get("nightCount").getAsInt());assertEquals(3,s.get("dayCount").getAsInt());assertFalse(source.has("nightCount"));
        var legacy=SharedTripService.apply(s,op("{\"action\":\"SETTINGS\",\"title\":\"여행\",\"dayCount\":4}"),null);assertEquals(1,legacy.get("nightCount").getAsInt());
        var dayTrip=SharedTripService.apply(s,op("{\"action\":\"SETTINGS\",\"title\":\"여행\",\"dayCount\":1}"),null);assertEquals(0,dayTrip.get("nightCount").getAsInt());
        assertThrows(ApiException.class,()->SharedTripService.apply(s,op("{\"action\":\"SETTINGS\",\"title\":\"여행\",\"dayCount\":2,\"nightCount\":2}"),null));
        assertThrows(ApiException.class,()->SharedTripService.apply(s,op("{\"action\":\"SETTINGS\",\"title\":\"여행\",\"dayCount\":2,\"nightCount\":-1}"),null));
    }
    @Test void storesValidatedTopAnchoredPanelPosition(){
        var source=SharedTripService.initial();
        var state=SharedTripService.apply(source,op("{\"action\":\"PANEL_LAYOUT\",\"panel\":\"PLAN\",\"x\":0,\"y\":1,\"width\":340,\"height\":320,\"open\":true,\"topAnchored\":true}"),null,1);
        assertTrue(state.getAsJsonObject("panels").getAsJsonObject("PLAN").get("topAnchored").getAsBoolean());assertEquals(1,state.getAsJsonObject("panels").getAsJsonObject("PLAN").get("y").getAsDouble());
        assertThrows(ApiException.class,()->SharedTripService.apply(source,op("{\"action\":\"PANEL_LAYOUT\",\"panel\":\"PLAN\",\"x\":0,\"y\":1,\"width\":340,\"height\":320,\"open\":true,\"topAnchored\":\"true\"}"),null,1));
    }
    @Test void storesGripAnchoredPositionAndRejectsInvalidFlag(){
        var source=SharedTripService.initial();var request=op("{\"action\":\"PANEL_LAYOUT\",\"panel\":\"SEARCH\",\"x\":1,\"y\":1,\"width\":460,\"height\":290,\"open\":true,\"topAnchored\":true,\"gripAnchored\":true}");
        var result=SharedTripService.apply(source,request,null,1).getAsJsonObject("panels").getAsJsonObject("SEARCH");assertTrue(result.get("gripAnchored").getAsBoolean());assertTrue(result.get("topAnchored").getAsBoolean());assertEquals(1,result.get("x").getAsInt());request.addProperty("gripAnchored","true");assertThrows(ApiException.class,()->SharedTripService.apply(source,request,null,1));
    }
    JsonObject op(String json){return JsonParser.parseString(json).getAsJsonObject();}
    JsonObject place(long id){var p=new JsonObject();p.addProperty("placeId",id);p.addProperty("name","장소"+id);return p;}
    JsonObject add(JsonObject s,long id,int day){return SharedTripService.apply(s,op("{\"action\":\"ADD\",\"placeId\":"+id+",\"day\":"+day+"}"),place(id));}
    @Test void appliesChangesWithoutMutatingSource(){var source=SharedTripService.initial();var s=add(source,1,1);s=add(s,2,1);s=add(s,3,2);assertEquals(0,source.getAsJsonArray("stops").size());
        s=SharedTripService.apply(s,op("{\"action\":\"MOVE\",\"placeId\":2,\"day\":2,\"index\":0}"),null);assertEquals(2,s.getAsJsonArray("stops").get(1).getAsJsonObject().get("placeId").getAsInt());
        assertEquals(2,s.getAsJsonArray("stops").get(1).getAsJsonObject().get("day").getAsInt());
        s=SharedTripService.apply(s,op("{\"action\":\"REMOVE\",\"placeId\":1}"),null);assertEquals(2,s.getAsJsonArray("stops").size());
    }
    @Test void rejectsDuplicatesUntrustedPlacesAndInvalidDays(){var s=add(SharedTripService.initial(),1,2);assertThrows(ApiException.class,()->add(s,1,1));assertThrows(ApiException.class,()->add(s,2,3));assertThrows(ApiException.class,()->SharedTripService.apply(s,op("{\"action\":\"ADD\",\"placeId\":2,\"day\":1}"),place(3)));assertThrows(ApiException.class,()->SharedTripService.apply(s,op("{\"action\":\"SETTINGS\",\"title\":\"여행\",\"dayCount\":1}"),null));}
    @Test void validatesRolesAndIdentifiers(){assertTrue(SharedTripService.editable("OWNER"));assertTrue(SharedTripService.editable("EDITOR"));assertFalse(SharedTripService.editable("VIEWER"));assertFalse(SharedTripService.editable(null));assertThrows(ApiException.class,()->SharedTripService.room("foo"));assertThrows(ApiException.class,()->SharedTripService.integer(op("{\"day\":1.2}"),"day",1,7));}
    @Test void votesAreOnePerUserAndIndependentOfOtherUsers(){
        var original=add(SharedTripService.initial(),1,1);
        var yes=op("{\"action\":\"VOTE\",\"placeId\":1,\"vote\":\"YES\"}");var no=op("{\"action\":\"VOTE\",\"placeId\":1,\"vote\":\"NO\"}");
        var s=SharedTripService.apply(original,yes,null,11);s=SharedTripService.apply(s,no,null,12);s=SharedTripService.apply(s,no,null,11);
        var votes=s.getAsJsonArray("stops").get(0).getAsJsonObject().getAsJsonObject("votes");assertEquals(2,votes.size());assertEquals("NO",votes.get("11").getAsString());assertEquals("NO",votes.get("12").getAsString());assertFalse(original.getAsJsonArray("stops").get(0).getAsJsonObject().has("votes"));
        s=SharedTripService.apply(s,op("{\"action\":\"VOTE\",\"placeId\":1,\"vote\":\"CLEAR\"}"),null,11);assertEquals(1,s.getAsJsonArray("stops").get(0).getAsJsonObject().getAsJsonObject("votes").size());
    }
    @Test void confirmationClosesVotingUntilReopened(){
        var s=add(SharedTripService.initial(),1,1);var confirmed=SharedTripService.apply(s,op("{\"action\":\"DECIDE\",\"placeId\":1,\"decision\":\"CONFIRMED\"}"),null,1);
        var vote=op("{\"action\":\"VOTE\",\"placeId\":1,\"vote\":\"YES\"}");assertThrows(ApiException.class,()->SharedTripService.apply(confirmed,vote,null,2));
        var reopened=SharedTripService.apply(confirmed,op("{\"action\":\"DECIDE\",\"placeId\":1,\"decision\":\"PENDING\"}"),null,1);assertDoesNotThrow(()->SharedTripService.apply(reopened,vote,null,2));assertThrows(ApiException.class,()->SharedTripService.apply(reopened,vote,null,0));assertThrows(ApiException.class,()->SharedTripService.apply(reopened,op("{\"action\":\"VOTE\",\"placeId\":1,\"vote\":\"INVALID\"}"),null,2));
    }
}
