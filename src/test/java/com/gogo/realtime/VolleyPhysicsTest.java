package com.gogo.realtime;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.*;
import com.gogo.realtime.VolleyPhysics.*;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class VolleyPhysicsTest {
    /** 브라우저(JS) 물리로 만든 기록(tools/volley-parity.cjs)을 서버(Java) 물리로 같은 입력으로 재생하면 같은 상태가 나와야 한다. */
    @Test void serverPhysicsMatchesTheBrowserFrameByFrame() throws Exception {
        JsonObject data;
        try (var reader = new InputStreamReader(VolleyPhysicsTest.class.getResourceAsStream("/volley-parity.json"), StandardCharsets.UTF_8)) {
            data = JsonParser.parseReader(reader).getAsJsonObject();
        }
        double dt = data.get("dt").getAsDouble();
        int checked = 0;
        for (JsonElement element : data.getAsJsonArray("scenarios")) {
            JsonObject scenario = element.getAsJsonObject();
            Game game = VolleyPhysics.newGame(15);
            JsonArray inputs = scenario.getAsJsonArray("inputs"), checkpoints = scenario.getAsJsonArray("checkpoints");
            int next = 0;
            for (int f = 1; f <= inputs.size(); f++) {
                JsonArray pair = inputs.get(f - 1).getAsJsonArray();
                VolleyPhysics.step(game, new Keys[]{keys(pair.get(0).getAsInt()), keys(pair.get(1).getAsInt())}, dt, new ArrayList<>());
                if (next < checkpoints.size() && checkpoints.get(next).getAsJsonObject().get("frame").getAsInt() == f) {
                    compare(checkpoints.get(next++).getAsJsonObject(), game, scenario.get("seed").getAsInt() + "번 기록 " + f + "프레임");
                    checked++;
                }
            }
        }
        assertTrue(checked >= 300, "비교한 지점: " + checked);
    }

    @Test void pointsServesAndMatchEnd() {
        Game game = VolleyPhysics.newGame(1);
        List<JsonObject> events = new ArrayList<>();
        Keys awayFromServe = new Keys(false, true, false, false, false); // 감이 그물 쪽으로 비켜서 서브(x=64)를 받지 않는다
        for (int f = 0; f < 600 && !game.phase.equals("over"); f++) VolleyPhysics.step(game, new Keys[]{awayFromServe, new Keys()}, 1 / 60.0, events);
        assertEquals("over", game.phase);
        assertEquals(1, game.winner, "왼쪽 코트에 떨어지면 오른쪽 득점");
        assertArrayEquals(new int[]{0, 1}, game.score());
        assertTrue(events.stream().anyMatch(e -> e.get("type").getAsString().equals("over")));
        JsonObject state = VolleyPhysics.toJson(game);
        assertEquals("over", state.get("phase").getAsString());
        assertEquals(2, state.getAsJsonArray("players").size());
        assertTrue(state.getAsJsonArray("players").get(0).getAsJsonObject().has("keys"));
    }

    private static Keys keys(int bits) { return new Keys((bits & 1) != 0, (bits & 2) != 0, (bits & 4) != 0, (bits & 8) != 0, (bits & 16) != 0); }

    private static void compare(JsonObject expected, Game game, String where) {
        assertEquals(expected.get("phase").getAsString(), game.phase, where + " phase");
        JsonArray score = expected.getAsJsonArray("score");
        assertArrayEquals(new int[]{score.get(0).getAsInt(), score.get(1).getAsInt()}, game.score(), where + " score");
        JsonArray players = expected.getAsJsonArray("players");
        for (int i = 0; i < 2; i++) {
            JsonArray p = players.get(i).getAsJsonArray();
            Player q = game.players[i];
            double[] actual = {q.x, q.y, q.vx, q.vy, q.ground ? 1 : 0, q.dive, q.lying, q.power, q.cool, q.run};
            for (int k = 0; k < actual.length; k++) assertEquals(p.get(k).getAsDouble(), actual[k], 1e-9, where + " 선수" + i + " 값" + k);
        }
        JsonArray b = expected.getAsJsonArray("ball");
        double[] ball = {game.ball.x, game.ball.y, game.ball.vx, game.ball.vy, game.ball.spin};
        for (int k = 0; k < ball.length; k++) assertEquals(b.get(k).getAsDouble(), ball[k], 1e-9, where + " 공 값" + k);
    }
}
