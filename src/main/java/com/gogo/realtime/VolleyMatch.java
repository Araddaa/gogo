package com.gogo.realtime;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.gogo.realtime.VolleyPhysics.Game;
import com.gogo.realtime.VolleyPhysics.Keys;
import java.util.ArrayList;
import java.util.List;

/**
 * 서버가 돌리는 온라인 경기 한 판. 판정(득점·승패)은 모두 여기서 한다.
 * 두 사람은 입력만 보내고, 서버는 초당 60번 경기를 진행해 30번 상태를 보낸다(득점·일시정지처럼 바뀌는 순간은 바로).
 * side 0 = 방장(감, 왼쪽), 1 = 참가자(귤, 오른쪽).
 */
final class VolleyMatch {
    static final double DT = 1 / 60.0;
    static final int SEND_EVERY = 2, MAX_EVENTS = 16;

    private final int target;
    private Game game;
    private final Keys[] held = {new Keys(), new Keys()};
    private final boolean[] powerPending = new boolean[2], ready = new boolean[2];
    private final List<JsonObject> events = new ArrayList<>();
    private boolean paused, forceSend = true;
    private long frames, sent;
    private String lastPhase = "play";

    VolleyMatch(int target) { this.target = target; this.game = VolleyPhysics.newGame(target); }

    /** 누르고 있는 키와, 이번에 새로 누른 파워(다음 프레임에 한 번 쓴다). */
    synchronized void input(int side, boolean left, boolean right, boolean up, boolean down, boolean power) {
        held[side] = new Keys(left, right, up, down, false);
        if (power) powerPending[side] = true;
    }

    /** 누가 눌러도 멈추고 다시 누르면 이어간다. 경기가 끝났으면 무시. */
    synchronized boolean togglePause() {
        if (game.phase().equals("over")) return false;
        paused = !paused;
        held[0] = new Keys(); held[1] = new Keys(); powerPending[0] = powerPending[1] = false;
        forceSend = true;
        return true;
    }

    /** 다시 하기 준비. 두 사람 모두 준비하면 새 경기를 시작하고 true. */
    synchronized boolean ready(int side) {
        if (!game.phase().equals("over")) return false;
        ready[side] = true;
        if (!(ready[0] && ready[1])) return false;
        game = VolleyPhysics.newGame(target); ready[0] = ready[1] = false; paused = false; events.clear();
        held[0] = new Keys(); held[1] = new Keys(); powerPending[0] = powerPending[1] = false;
        lastPhase = "play"; forceSend = true;
        return true;
    }

    /** 한 프레임 진행. 이번에 보낼 차례면 상태 메시지(JSON 문자열), 아니면 null. */
    synchronized String tick() {
        boolean running = !paused && !game.phase().equals("over");
        if (running) {
            Keys[] inputs = new Keys[2];
            for (int i = 0; i < 2; i++) { inputs[i] = held[i].copy(); inputs[i].power = powerPending[i]; powerPending[i] = false; }
            VolleyPhysics.step(game, inputs, DT, events);
            frames++;
        }
        boolean phaseChanged = !game.phase().equals(lastPhase);
        lastPhase = game.phase();
        if (forceSend || phaseChanged || (running && frames % SEND_EVERY == 0)) { forceSend = false; return state(); }
        return null;
    }

    /** tick은 보낸 순서 번호(늘 커진다). 브라우저는 더 오래된 번호가 늦게 오면 버린다. */
    synchronized String state() {
        JsonObject out = new JsonObject();
        out.addProperty("type", "state");
        out.addProperty("tick", ++sent);
        out.add("game", VolleyPhysics.toJson(game));
        out.addProperty("paused", paused);
        JsonArray list = new JsonArray();
        for (JsonObject e : events.subList(Math.max(0, events.size() - MAX_EVENTS), events.size())) list.add(e);
        events.clear();
        out.add("events", list);
        return out.toString();
    }

    synchronized String phase() { return game.phase(); }
    synchronized int[] score() { return game.score(); }
}
