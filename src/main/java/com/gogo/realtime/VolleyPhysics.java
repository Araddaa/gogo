package com.gogo.realtime;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.List;

/**
 * 감귤 배구 물리 (서버 판정용). 브라우저의 GogoVolley(assets/js/volley.js)와 같은 규칙·같은 연산 순서로 옮겼다.
 * 온라인 대전은 어시스트가 없으므로 어시스트 0(끄기) 규칙만 쓴다.
 * 두 구현이 어긋나지 않는지는 JS가 만든 기록(src/test/resources/volley-parity.json)을 Java로 재생해 확인한다(VolleyPhysicsTest).
 * 부동소수 결과를 맞추려고 거리 계산은 양쪽 모두 Math.sqrt(x*x + y*y)를 쓴다.
 */
public final class VolleyPhysics {
    static final double W = 432, SAND = 260, NET_X = 216, NET_HALF = 4, NET_TOP = 176;
    static final double BR = 17, PR = 26, STAND_Y = SAND - 30;
    static final double SPEED = 230, JUMP = 640, GRAVITY_P = 1750, GRAVITY_B = 1000, MAX_V = 1100;
    static final double POINT_PAUSE = 1.4, SPIKE_WINDOW = .28;

    private VolleyPhysics() {}

    public static final class Keys {
        public boolean left, right, up, down, power;
        public Keys() {}
        public Keys(boolean left, boolean right, boolean up, boolean down, boolean power) { this.left = left; this.right = right; this.up = up; this.down = down; this.power = power; }
        Keys copy() { return new Keys(left, right, up, down, power); }
    }

    public static final class Player {
        final int side;
        double x, y, vx, vy, dive, diveDir, lying, power, cool, run, buffer;
        boolean ground = true;
        Keys keys = new Keys();
        Player(int side) { this.side = side; x = side < 0 ? 64 : 368; y = STAND_Y; }
    }

    public static final class Ball {
        double x, y, vx, vy, spin;
        boolean spike;
        Ball(int side) { x = side < 0 ? 64 : 368; y = 40; }
    }

    public static final class Game {
        Player[] players = {new Player(-1), new Player(1)};
        Ball ball;
        final int[] score = {0, 0};
        final int target;
        String phase = "play";
        double timer;
        int winner = -1, lastScorer = -1;
        Game(int target, int serve) { this.target = target; ball = new Ball(serve); }
        public String phase() { return phase; }
        public int winner() { return winner; }
        public int[] score() { return score.clone(); }
    }

    public static Game newGame(int target) { return new Game(target, -1); }

    private static double clamp(double v, double a, double b) { return Math.max(a, Math.min(b, v)); }
    private static double[] bounds(Player p) { return p.side < 0 ? new double[]{PR, NET_X - NET_HALF - PR} : new double[]{NET_X + NET_HALF + PR, W - PR}; }

    static void stepPlayer(Player p, Keys input, double dt) {
        p.keys = input; p.cool = Math.max(0, p.cool - dt); p.power = Math.max(0, p.power - dt); p.buffer = Math.max(0, p.buffer - dt);
        double[] b = bounds(p);
        double minX = b[0], maxX = b[1];
        if (p.lying > 0) { p.lying -= dt; p.vx = 0; return; }
        if (p.dive > 0) {
            p.dive -= dt; p.vx = p.diveDir * 420; p.x = clamp(p.x + p.vx * dt, minX, maxX);
            if (p.dive <= 0) p.lying = .35;
            return;
        }
        int dir = (input.right ? 1 : 0) - (input.left ? 1 : 0);
        p.vx = dir * SPEED;
        if (input.power) {
            if (!p.ground) p.power = SPIKE_WINDOW;
            else if (dir != 0) { p.dive = .3; p.diveDir = dir; p.vx = dir * 420; return; }
            else p.buffer = 0;
        }
        if (p.ground && input.up) { p.vy = -JUMP; p.ground = false; }
        p.x = clamp(p.x + p.vx * dt, minX, maxX);
        if (!p.ground) {
            p.vy += GRAVITY_P * dt; p.y += p.vy * dt;
            if (p.y >= STAND_Y) { p.y = STAND_Y; p.vy = 0; p.ground = true; }
        }
        p.run = dir != 0 && p.ground ? p.run + dt * 14 : 0;
    }

    /** 공이 모래에 닿으면 떨어진 쪽(-1/+1), 아니면 0. */
    static int moveBall(Ball b, double dt, List<JsonObject> events) {
        b.vy += GRAVITY_B * dt;
        double speed = Math.sqrt(b.vx * b.vx + b.vy * b.vy);
        if (speed > MAX_V) { b.vx *= MAX_V / speed; b.vy *= MAX_V / speed; }
        b.x += b.vx * dt; b.y += b.vy * dt; b.spin += b.vx * dt / BR;
        if (b.x < BR) { b.x = BR; b.vx = Math.abs(b.vx) * .9; event(events, "wall", b.x, b.y); }
        if (b.x > W - BR) { b.x = W - BR; b.vx = -Math.abs(b.vx) * .9; event(events, "wall", b.x, b.y); }
        if (b.y < BR) { b.y = BR; b.vy = Math.abs(b.vy) * .7; }
        hitNet(b, events);
        if (b.y + BR >= SAND) { b.y = SAND - BR; return b.x < NET_X ? -1 : 1; }
        return 0;
    }

    static void hitNet(Ball b, List<JsonObject> events) {
        double cx = clamp(b.x, NET_X - NET_HALF, NET_X + NET_HALF), cy = clamp(b.y, NET_TOP, SAND);
        double dx = b.x - cx, dy = b.y - cy, d = Math.sqrt(dx * dx + dy * dy);
        if (d >= BR) return;
        if (b.y < NET_TOP && d > 0) {
            double nx = dx / d, ny = dy / d, dot = b.vx * nx + b.vy * ny;
            if (dot < 0) { b.vx -= 1.8 * dot * nx; b.vy -= 1.8 * dot * ny; }
            b.x = cx + nx * BR; b.y = cy + ny * BR;
        } else {
            int s = b.x < NET_X ? -1 : 1;
            b.x = NET_X + s * (NET_HALF + BR);
            if (Math.signum(b.vx) != s) b.vx = -b.vx * .7;
        }
        event(events, "net", b.x, b.y);
    }

    static boolean hitPlayer(Ball b, Player p, List<JsonObject> events) {
        if (p.cool > 0) return false;
        double py = p.y + (p.dive > 0 || p.lying > 0 ? 14 : 0);
        double dx = b.x - p.x, dy = b.y - py, d = Math.sqrt(dx * dx + dy * dy);
        if (d >= BR + PR + 0) return false;
        p.cool = .15;
        int toward = -p.side;
        boolean fwd = p.side < 0 ? p.keys.right : p.keys.left, back = p.side < 0 ? p.keys.left : p.keys.right;
        if (p.power > 0 && !p.ground) {
            b.vx = toward * (back ? 440 : fwd ? 900 : 820);
            b.vy = p.keys.down ? 560 : p.keys.up ? -520 : 140;
            b.spike = true; p.power = 0;
            JsonObject e = event(events, "spike", b.x, b.y);
            if (e != null) { e.addProperty("side", p.side); e.addProperty("aimed", false); }
        } else {
            b.vx = clamp(dx * 11 + p.vx * .25 + toward * 0.0, -480, 480);
            b.vy = -Math.max(440, Math.abs(b.vy) * .45 + 270);
            b.spike = false;
            JsonObject e = event(events, "hit", b.x, b.y);
            if (e != null) e.addProperty("side", p.side);
        }
        double n = d != 0 ? d : 1;
        b.x = p.x + (d != 0 ? dx / n : 0) * (BR + PR); b.y = py + (d != 0 ? dy / n : -1) * (BR + PR);
        return true;
    }

    /** 한 프레임. inputs[0] 왼쪽(감), inputs[1] 오른쪽(귤). events에 소리·연출용 사건을 쌓는다. */
    public static void step(Game s, Keys[] inputs, double dt, List<JsonObject> events) {
        if (s.phase.equals("over")) return;
        if (s.phase.equals("point")) {
            s.timer -= dt;
            for (Player p : s.players) stepPlayer(p, new Keys(), dt);
            if (s.timer <= 0) {
                int serve = s.lastScorer == 0 ? -1 : 1;
                s.players = new Player[]{new Player(-1), new Player(1)}; s.ball = new Ball(serve); s.phase = "play";
            }
            return;
        }
        for (int i = 0; i < 2; i++) stepPlayer(s.players[i], inputs[i] == null ? new Keys() : inputs[i], dt);
        int landed = moveBall(s.ball, dt, events);
        for (Player p : s.players) hitPlayer(s.ball, p, events);
        if (landed != 0) {
            int scorer = landed < 0 ? 1 : 0;
            s.score[scorer]++; s.lastScorer = scorer; s.phase = "point"; s.timer = POINT_PAUSE;
            JsonObject e = event(events, "point", s.ball.x, null);
            if (e != null) { e.addProperty("scorer", scorer); e.addProperty("spike", s.ball.spike); }
            if (s.score[scorer] >= s.target) {
                s.phase = "over"; s.winner = scorer;
                if (events != null) { JsonObject o = new JsonObject(); o.addProperty("type", "over"); o.addProperty("winner", scorer); events.add(o); }
            }
        }
    }

    private static JsonObject event(List<JsonObject> events, String type, Double x, Double y) {
        if (events == null) return null;
        JsonObject e = new JsonObject();
        e.addProperty("type", type);
        if (x != null) e.addProperty("x", short2(x));
        if (y != null) e.addProperty("y", short2(y));
        events.add(e);
        return e;
    }

    /**
     * 브라우저가 그리고 예측하는 데 쓰는 상태 (volley.js의 게임 객체와 같은 모양).
     * 숫자는 반올림하지 않는다: 두 물리가 비트 단위로 같으므로, 정확한 상태에서 시작하면 브라우저 예측이 서버와 똑같이 흘러간다.
     * (소수 둘째 자리로 줄였을 때는 몸에 닿을락 말락 한 공의 판정이 갈려 화면이 멈칫했다.)
     */
    public static JsonObject toJson(Game s) {
        JsonObject out = new JsonObject();
        JsonArray players = new JsonArray();
        for (Player p : s.players) {
            JsonObject o = new JsonObject();
            o.addProperty("side", p.side);
            o.addProperty("x", p.x); o.addProperty("y", p.y); o.addProperty("vx", p.vx); o.addProperty("vy", p.vy);
            o.addProperty("ground", p.ground); o.addProperty("dive", p.dive); o.addProperty("diveDir", p.diveDir); o.addProperty("lying", p.lying);
            o.addProperty("power", p.power); o.addProperty("cool", p.cool); o.addProperty("run", p.run); o.addProperty("buffer", 0); o.addProperty("assist", 0);
            JsonObject k = new JsonObject();
            k.addProperty("left", p.keys.left); k.addProperty("right", p.keys.right); k.addProperty("up", p.keys.up); k.addProperty("down", p.keys.down); k.addProperty("power", false);
            o.add("keys", k);
            players.add(o);
        }
        out.add("players", players);
        JsonObject b = new JsonObject();
        b.addProperty("x", s.ball.x); b.addProperty("y", s.ball.y); b.addProperty("vx", s.ball.vx); b.addProperty("vy", s.ball.vy);
        b.addProperty("spin", s.ball.spin); b.addProperty("spike", s.ball.spike);
        out.add("ball", b);
        JsonArray score = new JsonArray(); score.add(s.score[0]); score.add(s.score[1]);
        out.add("score", score);
        out.addProperty("target", s.target); out.addProperty("phase", s.phase); out.addProperty("timer", s.timer);
        out.addProperty("winner", s.winner); out.addProperty("lastScorer", s.lastScorer);
        JsonArray assists = new JsonArray(); assists.add(0); assists.add(0); out.add("assists", assists);
        return out;
    }

    /** 사건 좌표(소리·연출용)만 줄인다. */
    private static double short2(double v) { return Math.round(v * 100) / 100.0; }
}
