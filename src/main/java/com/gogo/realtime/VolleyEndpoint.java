package com.gogo.realtime;

import com.google.gson.*;
import jakarta.websocket.*;
import jakarta.websocket.server.ServerEndpoint;
import java.io.IOException;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 감귤 배구 온라인 방 (WebSocket /ws/volley). 서버는 방과 역할을 관리하고, 방장의 경기 상태와 참가자의 입력만 중계한다.
 * 경기 물리는 방장 브라우저(volley.js의 GogoVolley)가 돌린다.
 * 받는 메시지: hello, list, create, join, leave, input(참가자), state(방장), ready, pause(참가자).
 * 보내는 메시지: rooms, created, joined, peer-joined, peer-left, input, state, ready, pause, error.
 */
@ServerEndpoint("/ws/volley")
public class VolleyEndpoint {
    private static final int MAX_ROOMS = 200, MAX_MESSAGE = 4096;
    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final Map<String, Room> ROOMS = new ConcurrentHashMap<>();
    private static final Set<Session> LOBBY = ConcurrentHashMap.newKeySet();
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Object ROOMS_LOCK = new Object();

    static final class Room {
        final String code; final int target; final long createdAt = System.currentTimeMillis();
        volatile Session host, guest; volatile String hostName;
        Room(String code, int target) { this.code = code; this.target = target; }
    }

    @OnOpen public void open(Session session) {
        session.setMaxTextMessageBufferSize(MAX_MESSAGE);
        session.getUserProperties().put("name", "여행자" + (1000 + RANDOM.nextInt(9000)));
        LOBBY.add(session);
        send(session, rooms());
    }

    @OnMessage public void message(Session session, String text) {
        if (text.length() > MAX_MESSAGE) { error(session, "메시지가 너무 길어요."); return; }
        try {
            JsonObject m = JsonParser.parseString(text).getAsJsonObject();
            String type = m.get("type").getAsString();
            switch (type) {
                case "hello" -> { String name = m.get("name").getAsString().strip(); if (name.matches("[\\p{L}\\p{N} _-]{1,12}")) session.getUserProperties().put("name", name); }
                case "list" -> send(session, rooms());
                case "create" -> { int target = m.get("target").getAsInt(); if (target != 7 && target != 15) { error(session, "목표 점수를 확인해 주세요."); return; } create(session, target); }
                case "join" -> join(session, m.get("code").getAsString().strip().toUpperCase(Locale.ROOT));
                case "leave" -> leave(session);
                case "input" -> input(session, m);
                case "state" -> state(session, m, text);
                case "ready" -> { Room room = roomOf(session); if (room != null && room.guest != null) send(room.host == session ? room.guest : room.host, object("ready")); }
                case "pause" -> { Room room = roomOf(session); if (room != null && room.guest == session) send(room.host, object("pause")); }
                default -> error(session, "알 수 없는 요청이에요.");
            }
        } catch (RuntimeException e) {
            error(session, "메시지를 읽을 수 없어요.");
        }
    }

    @OnClose public void close(Session session) { leave(session); LOBBY.remove(session); }
    @OnError public void failed(Session session, Throwable error) { /* 연결이 끊기면 close에서 정리한다 */ }

    private void create(Session session, int target) { synchronized (ROOMS_LOCK) {
        leave(session);
        if (ROOMS.size() >= MAX_ROOMS) { error(session, "방이 너무 많아요. 잠시 후 다시 만들어 주세요."); return; }
        String code;
        do { StringBuilder b = new StringBuilder(); for (int i = 0; i < 4; i++) b.append(CODE_CHARS.charAt(RANDOM.nextInt(CODE_CHARS.length()))); code = b.toString(); } while (ROOMS.containsKey(code));
        Room room = new Room(code, target);
        room.host = session; room.hostName = name(session);
        ROOMS.put(code, room);
        session.getUserProperties().put("room", code);
        LOBBY.remove(session);
        send(session, object("created", "code", code, "target", target));
        broadcastRooms();
    } }

    private void join(Session session, String code) { synchronized (ROOMS_LOCK) {
        if (!code.matches("[A-HJ-NP-Z2-9]{4}")) { error(session, "방 코드는 네 글자예요."); return; }
        Room room = ROOMS.get(code);
        if (room == null) { error(session, "그런 방이 없어요. 코드를 확인해 주세요."); return; }
        if (room.host == null || !room.host.isOpen()) { ROOMS.remove(code); broadcastRooms(); error(session, "방장이 떠났어요. 다른 방을 골라주세요."); return; }
        if (room.host == session) return;
        if (room.guest != null) { error(session, "이미 두 명이 경기 중인 방이에요."); return; }
        leave(session);
        room.guest = session;
        session.getUserProperties().put("room", code);
        LOBBY.remove(session);
        send(session, object("joined", "code", code, "target", room.target, "opponent", room.hostName));
        send(room.host, object("peer-joined", "opponent", name(session)));
        broadcastRooms();
    } }

    /** 방장이 나가면 방이 없어지고, 참가자가 나가면 방은 다시 기다리는 상태가 된다. */
    private void leave(Session session) { synchronized (ROOMS_LOCK) {
        Room room = roomOf(session);
        session.getUserProperties().remove("room");
        if (session.isOpen()) LOBBY.add(session);
        if (room == null) return;
        if (room.host == session) {
            ROOMS.remove(room.code);
            if (room.guest != null) { room.guest.getUserProperties().remove("room"); LOBBY.add(room.guest); send(room.guest, object("peer-left", "reason", "방장이 나갔어요.")); }
        } else if (room.guest == session) {
            room.guest = null;
            send(room.host, object("peer-left", "reason", "상대가 나갔어요. 다른 참가자를 기다려요."));
        }
        broadcastRooms();
    } }

    private static void input(Session session, JsonObject message) {
        Room room = roomOf(session);
        if (room == null || room.guest != session || room.host == null) return;
        JsonObject out = new JsonObject(); out.addProperty("type", "input");
        for (String key : List.of("left", "right", "up", "down", "power")) {
            JsonElement value = message.get(key);
            if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean()) return;
            out.addProperty(key, value.getAsBoolean());
        }
        send(room.host, out.toString());
    }

    private static void state(Session session, JsonObject message, String text) {
        Room room = roomOf(session);
        if (room == null || room.host != session || room.guest == null) return;
        if (!message.has("game") || !message.get("game").isJsonObject()) return;
        if (message.has("events") && (!message.get("events").isJsonArray() || message.getAsJsonArray("events").size() > 16)) return;
        send(room.guest, text);
    }

    private static Room roomOf(Session session) {
        Object code = session.getUserProperties().get("room");
        return code == null ? null : ROOMS.get(code.toString());
    }
    private static String name(Session session) { return String.valueOf(session.getUserProperties().get("name")); }

    private static String rooms() {
        JsonArray list = new JsonArray();
        ROOMS.values().stream().filter(r -> r.guest == null).sorted(Comparator.comparingLong(r -> -r.createdAt)).limit(30).forEach(r -> {
            JsonObject o = new JsonObject(); o.addProperty("code", r.code); o.addProperty("host", r.hostName); o.addProperty("target", r.target); list.add(o);
        });
        JsonObject out = new JsonObject(); out.addProperty("type", "rooms"); out.add("rooms", list);
        return out.toString();
    }
    private static void broadcastRooms() { String text = rooms(); for (Session s : LOBBY) send(s, text); }

    private static String object(String type, Object... pairs) {
        JsonObject o = new JsonObject(); o.addProperty("type", type);
        for (int i = 0; i < pairs.length; i += 2) {
            Object v = pairs[i + 1];
            if (v instanceof Number n) o.addProperty((String) pairs[i], n); else o.addProperty((String) pairs[i], String.valueOf(v));
        }
        return o.toString();
    }
    private static void error(Session session, String message) { send(session, object("error", "message", message)); }

    /** 같은 세션에 여러 스레드가 동시에 보내지 않도록 세션 단위로 잠근다. */
    private static void send(Session session, String text) {
        if (session == null || !session.isOpen()) return;
        synchronized (session) {
            try { session.getBasicRemote().sendText(text); } catch (IOException | IllegalStateException e) { /* 끊긴 연결은 close에서 정리 */ }
        }
    }
}
