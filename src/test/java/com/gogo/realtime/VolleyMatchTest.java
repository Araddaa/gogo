package com.gogo.realtime;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

class VolleyMatchTest {
    private static JsonObject parse(String s) { return JsonParser.parseString(s).getAsJsonObject(); }

    @Test void sendsThirtyTimesASecondWithIncreasingNumbers() {
        VolleyMatch match = new VolleyMatch(7);
        int sent = 0; long last = 0;
        for (int f = 0; f < 60; f++) {
            String state = match.tick();
            if (state == null) continue;
            long tick = parse(state).get("tick").getAsLong();
            assertTrue(tick > last); last = tick; sent++;
        }
        assertTrue(sent >= 30 && sent <= 32, "1초에 보낸 상태: " + sent);
    }

    @Test void eachSideControlsOnlyItsOwnPlayer() {
        VolleyMatch match = new VolleyMatch(7);
        match.input(1, true, false, false, false, false); // 참가자(귤) 왼쪽
        JsonObject game = null;
        for (int f = 0; f < 10; f++) { String s = match.tick(); if (s != null) game = parse(s).getAsJsonObject("game"); }
        var players = game.getAsJsonArray("players");
        assertTrue(players.get(0).getAsJsonObject().get("x").getAsDouble() == 64, "감은 그대로");
        assertTrue(players.get(1).getAsJsonObject().get("x").getAsDouble() < 368, "귤만 왼쪽으로");
    }

    @Test void anyoneCanPauseAndResume() {
        VolleyMatch match = new VolleyMatch(7);
        match.tick();
        assertTrue(match.togglePause());
        JsonObject paused = parse(match.tick());
        assertTrue(paused.get("paused").getAsBoolean(), "멈추면 바로 알린다");
        double ballY = paused.getAsJsonObject("game").getAsJsonObject("ball").get("y").getAsDouble();
        for (int f = 0; f < 30; f++) assertNull(match.tick(), "멈춘 동안은 보내지 않는다");
        assertTrue(match.togglePause());
        JsonObject resumed = parse(match.tick());
        assertFalse(resumed.get("paused").getAsBoolean());
        assertTrue(resumed.getAsJsonObject("game").getAsJsonObject("ball").get("y").getAsDouble() > ballY, "이어서 떨어진다");
    }

    @Test void rematchStartsOnlyWhenBothAreReady() {
        VolleyMatch match = new VolleyMatch(7);
        assertFalse(match.ready(0), "경기 중에는 다시 하기가 없다");
        // 둘 다 그물 쪽으로 비켜서 서브를 받지 않으면 점수를 주고받다가 7점이 먼저 난다.
        for (int f = 0; f < 60 * 60 && !match.phase().equals("over"); f++) {
            match.input(0, false, true, false, false, false); match.input(1, true, false, false, false, false); match.tick();
        }
        assertEquals("over", match.phase());
        assertEquals(7, Math.max(match.score()[0], match.score()[1]));
        assertFalse(match.ready(0), "한 명만 준비");
        assertTrue(match.ready(1), "둘 다 준비하면 새 경기");
        assertEquals("play", match.phase());
        assertArrayEquals(new int[]{0, 0}, match.score());
        assertNotNull(match.tick(), "새 경기 상태를 바로 보낸다");
    }
}
