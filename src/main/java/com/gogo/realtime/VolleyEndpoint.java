package com.gogo.realtime;

import com.google.gson.*;
import jakarta.websocket.*;
import jakarta.websocket.server.HandshakeRequest;
import jakarta.websocket.server.ServerEndpoint;
import jakarta.websocket.server.ServerEndpointConfig;
import java.net.URI;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 감귤 배구 온라인 방 (WebSocket /ws/volley). 서버가 경기를 돌린다(서버 호스팅):
 * 두 사람이 입력만 보내면, 서버의 VolleyMatch가 초당 60번 판정하고 30번 두 사람에게 같은 상태를 보낸다.
 * 그래서 방장이 탭을 내려도 경기가 멈추지 않고, 방장·참가자 조건이 같으며, 점수를 브라우저가 조작할 수 없다.
 * 받는 메시지: hello, list, create, join, leave, input, ready, pause, ping.
 * 보내는 메시지: rooms, created, joined, peer-joined, peer-left, state, ready, error, pong.
 *
 * 보호 장치:
 *  - 다른 사이트의 페이지가 방문자 브라우저로 접속하지 못하게 Origin을 Host와 비교한다(허용 목록은 GOGO_ALLOWED_ORIGINS).
 *  - 동시 연결 수, 연결별 초당 메시지 수, 분당 방 만들기 횟수를 제한한다.
 *  - 아무 메시지도 없는 연결은 끊고(브라우저는 25초마다 ping), 오래 기다리기만 하는 방은 없앤다.
 *  - 보내기는 제한 시간 안에만 기다린다. 받지 않는 연결 하나가 다른 방을 멈추게 하지 못한다.
 */
@ServerEndpoint(value = "/ws/volley", configurator = VolleyEndpoint.Guard.class)
public class VolleyEndpoint {
    /** 메시지 형식 버전. 브라우저(volley.js의 PROTOCOL)와 다르면 브라우저가 "서버를 다시 시작해 주세요"라고 알린다. 2 = 서버 호스팅. */
    static final int PROTOCOL = 2;
    static final int MAX_ROOMS = 200, MAX_MESSAGE = 4096, MAX_CONNECTIONS = 400;
    static final int MESSAGES_PER_SECOND = 150, CREATES_PER_MINUTE = 10;
    static final long IDLE_MILLIS = 90_000, WAITING_ROOM_MILLIS = 30 * 60_000, SEND_TIMEOUT_MILLIS = 3_000;
    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final String ORIGIN_OK = "gogo.originOk";
    private static final Map<String, Room> ROOMS = new ConcurrentHashMap<>();
    private static final Set<Session> LOBBY = ConcurrentHashMap.newKeySet();
    private static final AtomicInteger CONNECTIONS = new AtomicInteger();
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Object ROOMS_LOCK = new Object();

    static final class Room {
        final String code; final int target; final long createdAt = System.currentTimeMillis();
        volatile long waitingSince = System.currentTimeMillis();
        volatile Session host, guest; volatile String hostName;
        /** 두 사람이 모이면 생기는 경기. 참가자가 나가면 없어진다. */
        volatile VolleyMatch match;
        Room(String code, int target) { this.code = code; this.target = target; }
    }

    // ---------- 서버 경기 루프 ----------
    /** 모든 방의 경기를 한 스레드가 초당 60번 진행한다. 보내기는 대기열(Outbox)에 넣기만 해서 느린 연결이 루프를 붙잡지 못한다. */
    private static final ScheduledExecutorService TICKER = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "volley-ticker"); thread.setDaemon(true); return thread;
    });
    static {
        TICKER.scheduleAtFixedRate(VolleyEndpoint::tickAll, 0, 1_000_000 / 60, TimeUnit.MICROSECONDS);
    }
    private static void tickAll() {
        for (Room room : ROOMS.values()) {
            try {
                VolleyMatch match = room.match;
                if (match == null) continue;
                String state = match.tick();
                if (state != null) { offer(room.host, state, true); offer(room.guest, state, true); }
            } catch (RuntimeException e) { /* 한 방의 문제로 다른 방이 멈추지 않게 한다 */ }
        }
    }
    /** 개발자 화면용 현황: 연결 수, 방 수, 경기 중인 방 수, 로비 대기 수. */
    public static java.util.Map<String, Integer> stats() {
        int playing = 0;
        for (Room room : ROOMS.values()) if (room.match != null) playing++;
        return java.util.Map.of("connections", CONNECTIONS.get(), "rooms", ROOMS.size(), "playing", playing, "lobby", LOBBY.size());
    }
    /** 웹앱을 내릴 때 경기 스레드를 멈춘다 (VolleyLifecycle). */
    static void shutdown() { TICKER.shutdownNow(); }

    /**
     * 연결마다 하나씩 두는 보내기 대기열. 한 번에 하나만 보내고(비동기), 경기 상태는 가장 최신 것 하나만 남긴다.
     * 받지 않는 연결은 쌓인 메시지가 64개를 넘거나 보내기 제한 시간을 넘으면 끊는다.
     */
    static final class Outbox implements SendHandler {
        private final Session session;
        private final Deque<String> queue = new ArrayDeque<>();
        private String latestState;
        private boolean sending;
        Outbox(Session session) { this.session = session; }
        synchronized void offer(String text, boolean state) {
            if (!session.isOpen()) return;
            if (state) latestState = text;
            else if (queue.size() >= 64) { close(session, CloseReason.CloseCodes.GOING_AWAY, "slow"); return; }
            else queue.add(text);
            if (!sending) next();
        }
        private void next() {
            String text = queue.isEmpty() ? latestState : queue.poll();
            if (text == latestState) latestState = null;
            if (text == null || !session.isOpen()) { sending = false; return; }
            sending = true;
            try { session.getAsyncRemote().sendText(text, this); }
            catch (RuntimeException e) { sending = false; close(session, CloseReason.CloseCodes.GOING_AWAY, "send"); }
        }
        @Override public synchronized void onResult(SendResult result) {
            if (!result.isOK()) { sending = false; close(session, CloseReason.CloseCodes.GOING_AWAY, "send"); return; }
            next();
        }
    }
    /** 연결의 보내기 대기열에 넣는다. 연결이 없거나 이미 정리됐으면 아무것도 하지 않는다. */
    private static void offer(Session session, String text, boolean state) {
        if (session != null && session.getUserProperties().get("outbox") instanceof Outbox box) box.offer(text, state);
    }
    private static int sideOf(Room room, Session session) { return room.host == session ? 0 : room.guest == session ? 1 : -1; }

    /** 연결마다 따로 두는 속도 제한 기록. */
    private static final class Limits {
        long second; int messages; final Deque<Long> creates = new ArrayDeque<>();
    }

    /** 핸드셰이크에서 Origin을 확인한다. 결과는 연결별 설정에 적어 두고 @OnOpen에서 읽는다. */
    public static class Guard extends ServerEndpointConfig.Configurator {
        @Override public void modifyHandshake(ServerEndpointConfig config, HandshakeRequest request, HandshakeResponse response) {
            config.getUserProperties().put(ORIGIN_OK, allowedOrigin(header(request, "Origin"), header(request, "Host"), header(request, "X-Forwarded-Host"), allowList()));
        }
        private static volatile String allowList;
        /** .env 또는 환경변수의 GOGO_ALLOWED_ORIGINS (쉼표로 구분). 처음 한 번만 읽는다. */
        private static String allowList() {
            if (allowList == null) {
                try { allowList = com.gogo.config.Database.settings().getOrDefault("GOGO_ALLOWED_ORIGINS", ""); }
                catch (java.io.IOException e) { allowList = ""; }
            }
            return allowList;
        }
        private static String header(HandshakeRequest request, String name) {
            for (var e : request.getHeaders().entrySet()) if (e.getKey().equalsIgnoreCase(name) && !e.getValue().isEmpty()) return e.getValue().get(0);
            return null;
        }
    }

    /**
     * 브라우저가 아닌 클라이언트(Origin 없음)는 허용한다. 브라우저면 Origin의 호스트:포트가 요청 Host(또는 프록시의 X-Forwarded-Host)와 같거나,
     * 쉼표로 적은 허용 목록(예: https://gogo.example.com)에 있어야 한다.
     */
    static boolean allowedOrigin(String origin, String host, String forwardedHost, String allowList) {
        if (origin == null || origin.isBlank()) return true;
        String normalized = origin.strip().toLowerCase(Locale.ROOT);
        for (String allowed : allowList.split(",")) if (!allowed.isBlank() && allowed.strip().toLowerCase(Locale.ROOT).equals(normalized)) return true;
        try {
            URI uri = new URI(normalized);
            if (!"http".equals(uri.getScheme()) && !"https".equals(uri.getScheme()) || uri.getHost() == null) return false;
            int defaultPort = "https".equals(uri.getScheme()) ? 443 : 80;
            int port = uri.getPort() != -1 ? uri.getPort() : defaultPort;
            for (String candidate : new String[]{host, forwardedHost == null ? null : forwardedHost.split(",")[0]}) {
                if (candidate == null || candidate.isBlank()) continue;
                URI target = new URI(uri.getScheme() + "://" + candidate.strip().toLowerCase(Locale.ROOT));
                int targetPort = target.getPort() != -1 ? target.getPort() : defaultPort;
                if (uri.getHost().equals(target.getHost()) && port == targetPort) return true;
            }
        } catch (Exception e) { return false; }
        return false;
    }

    @OnOpen public void open(Session session, EndpointConfig config) {
        if (!Boolean.TRUE.equals(config.getUserProperties().get(ORIGIN_OK))) { close(session, CloseReason.CloseCodes.VIOLATED_POLICY, "origin"); return; }
        if (CONNECTIONS.incrementAndGet() > MAX_CONNECTIONS) { CONNECTIONS.decrementAndGet(); close(session, CloseReason.CloseCodes.TRY_AGAIN_LATER, "busy"); return; }
        session.getUserProperties().put("counted", true);
        session.setMaxTextMessageBufferSize(MAX_MESSAGE);
        session.setMaxIdleTimeout(IDLE_MILLIS);
        session.getUserProperties().put("limits", new Limits());
        session.getAsyncRemote().setSendTimeout(SEND_TIMEOUT_MILLIS);
        session.getUserProperties().put("outbox", new Outbox(session));
        session.getUserProperties().put("name", "여행자" + (1000 + RANDOM.nextInt(9000)));
        LOBBY.add(session);
        send(session, rooms());
    }

    @OnMessage public void message(Session session, String text) {
        if (!session.getUserProperties().containsKey("limits")) return;
        if (text.length() > MAX_MESSAGE) { error(session, "메시지가 너무 길어요."); return; }
        if (!withinRate(session)) { close(session, CloseReason.CloseCodes.VIOLATED_POLICY, "rate"); return; }
        try {
            JsonObject m = JsonParser.parseString(text).getAsJsonObject();
            String type = m.get("type").getAsString();
            switch (type) {
                case "ping" -> { // 연결 유지용. 시각 t를 보내면 그대로 돌려줘 왕복 지연을 잴 수 있게 한다
                    JsonElement t = m.get("t");
                    if (t != null && t.isJsonPrimitive() && t.getAsJsonPrimitive().isNumber() && Double.isFinite(t.getAsDouble())) send(session, object("pong", "t", t.getAsDouble()));
                }
                case "hello" -> { String name = m.get("name").getAsString().strip(); if (name.matches("[\\p{L}\\p{N}][\\p{L}\\p{N} _-]{0,11}")) session.getUserProperties().put("name", name); }
                case "list" -> send(session, rooms());
                case "create" -> { int target = m.get("target").getAsInt(); if (target != 7 && target != 15) { error(session, "목표 점수를 확인해 주세요."); return; } create(session, target); }
                case "join" -> join(session, m.get("code").getAsString().strip().toUpperCase(Locale.ROOT));
                case "leave" -> { leave(session); broadcastRooms(); }
                case "input" -> input(session, m);
                case "ready" -> { // 경기가 끝난 뒤 다시 하기. 상대에게 알리고, 둘 다 준비되면 서버가 새 경기를 시작한다
                    Room room = roomOf(session); VolleyMatch match = room == null ? null : room.match; int side = room == null ? -1 : sideOf(room, session);
                    if (match != null && side >= 0 && match.phase().equals("over")) { send(side == 0 ? room.guest : room.host, object("ready")); match.ready(side); }
                }
                case "pause" -> { // 누구든 멈추고, 다시 누르면 이어간다
                    Room room = roomOf(session); VolleyMatch match = room == null ? null : room.match;
                    if (match != null && sideOf(room, session) >= 0) match.togglePause();
                }
                default -> error(session, "알 수 없는 요청이에요.");
            }
        } catch (RuntimeException e) {
            error(session, "메시지를 읽을 수 없어요.");
        }
    }

    @OnClose public void close(Session session) {
        if (session.getUserProperties().remove("counted") != null) CONNECTIONS.decrementAndGet();
        LOBBY.remove(session);
        if (leave(session)) broadcastRooms();
    }
    @OnError public void failed(Session session, Throwable error) { /* 연결이 끊기면 close에서 정리한다 */ }

    private static boolean withinRate(Session session) {
        Limits limits = (Limits) session.getUserProperties().get("limits");
        long second = System.currentTimeMillis() / 1000;
        synchronized (limits) {
            if (limits.second != second) { limits.second = second; limits.messages = 0; }
            return ++limits.messages <= MESSAGES_PER_SECOND;
        }
    }

    private void create(Session session, int target) {
        Limits limits = (Limits) session.getUserProperties().get("limits");
        long now = System.currentTimeMillis();
        synchronized (limits) {
            while (!limits.creates.isEmpty() && now - limits.creates.peekFirst() > 60_000) limits.creates.pollFirst();
            if (limits.creates.size() >= CREATES_PER_MINUTE) { error(session, "방을 너무 자주 만들었어요. 잠시 후 다시 만들어 주세요."); return; }
            limits.creates.addLast(now);
        }
        String code;
        synchronized (ROOMS_LOCK) {
            leave(session);
            sweep();
            if (ROOMS.size() >= MAX_ROOMS) { error(session, "방이 너무 많아요. 잠시 후 다시 만들어 주세요."); return; }
            do { StringBuilder b = new StringBuilder(); for (int i = 0; i < 4; i++) b.append(CODE_CHARS.charAt(RANDOM.nextInt(CODE_CHARS.length()))); code = b.toString(); } while (ROOMS.containsKey(code));
            Room room = new Room(code, target);
            room.host = session; room.hostName = name(session);
            ROOMS.put(code, room);
            session.getUserProperties().put("room", code);
            LOBBY.remove(session);
        }
        send(session, object("created", "code", code, "target", target));
        broadcastRooms();
    }

    private void join(Session session, String code) {
        Room room;
        synchronized (ROOMS_LOCK) {
            if (!code.matches("[A-HJ-NP-Z2-9]{4}")) { error(session, "방 코드는 네 글자예요."); return; }
            room = ROOMS.get(code);
            if (room == null) { error(session, "그런 방이 없어요. 코드를 확인해 주세요."); return; }
            if (room.host == session) return;
            if (room.host == null || !room.host.isOpen()) { ROOMS.remove(code); error(session, "방장이 떠났어요. 다른 방을 골라주세요."); room = null; }
            else if (room.guest != null) { error(session, "이미 두 명이 경기 중인 방이에요."); return; }
            else {
                leave(session);
                room.guest = session;
                session.getUserProperties().put("room", code);
                LOBBY.remove(session);
                room.match = new VolleyMatch(room.target); // 두 사람이 모이면 서버가 경기를 시작한다
            }
        }
        if (room != null) {
            send(session, object("joined", "code", code, "target", room.target, "opponent", room.hostName));
            send(room.host, object("peer-joined", "opponent", name(session)));
        }
        broadcastRooms();
    }

    /** 방장이 나가면 방이 없어지고, 참가자가 나가면 방은 다시 기다리는 상태가 된다. 방 목록이 바뀌었으면 true. */
    private static boolean leave(Session session) {
        Room room; Session notify = null; String reason = null;
        synchronized (ROOMS_LOCK) {
            room = roomOf(session);
            session.getUserProperties().remove("room");
            if (session.isOpen() && session.getUserProperties().containsKey("limits")) LOBBY.add(session);
            if (room == null) return false;
            room.match = null; // 한 사람이라도 나가면 경기는 끝난다
            if (room.host == session) {
                ROOMS.remove(room.code);
                if (room.guest != null) { notify = room.guest; notify.getUserProperties().remove("room"); if (notify.isOpen()) LOBBY.add(notify); reason = "방장이 나갔어요."; }
            } else if (room.guest == session) {
                room.guest = null; room.waitingSince = System.currentTimeMillis();
                notify = room.host; reason = "상대가 나갔어요. 다른 참가자를 기다려요.";
            }
        }
        if (notify != null) send(notify, object("peer-left", "reason", reason));
        return true;
    }

    /** 방장이 끊겼거나 30분 넘게 아무도 오지 않은 대기 방을 없앤다. ROOMS_LOCK 안에서 부른다. */
    private static void sweep() {
        long now = System.currentTimeMillis();
        for (Room room : List.copyOf(ROOMS.values())) {
            boolean hostGone = room.host == null || !room.host.isOpen();
            if (hostGone || (room.guest == null && now - room.waitingSince > WAITING_ROOM_MILLIS)) {
                ROOMS.remove(room.code);
                if (!hostGone) { room.host.getUserProperties().remove("room"); close(room.host, CloseReason.CloseCodes.NORMAL_CLOSURE, "expired"); }
            }
        }
    }

    /** 방장이면 왼쪽(감), 참가자면 오른쪽(귤) 선수의 입력으로 경기에 넣는다. 다섯 키 모두 true/false여야 받는다. */
    private static void input(Session session, JsonObject message) {
        Room room = roomOf(session);
        VolleyMatch match = room == null ? null : room.match;
        int side = room == null ? -1 : sideOf(room, session);
        if (match == null || side < 0) return;
        boolean[] keys = new boolean[5];
        List<String> names = List.of("left", "right", "up", "down", "power");
        for (int i = 0; i < 5; i++) {
            JsonElement value = message.get(names.get(i));
            if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean()) return;
            keys[i] = value.getAsBoolean();
        }
        match.input(side, keys[0], keys[1], keys[2], keys[3], keys[4]);
    }

    private static Room roomOf(Session session) {
        Object code = session.getUserProperties().get("room");
        return code == null ? null : ROOMS.get(code.toString());
    }
    private static String name(Session session) { return String.valueOf(session.getUserProperties().get("name")); }

    private static String rooms() {
        JsonArray list = new JsonArray();
        ROOMS.values().stream().filter(r -> r.guest == null && r.host != null && r.host.isOpen())
            .sorted(Comparator.comparingLong(r -> -r.createdAt)).limit(30).forEach(r -> {
                JsonObject o = new JsonObject(); o.addProperty("code", r.code); o.addProperty("host", r.hostName); o.addProperty("target", r.target); list.add(o);
            });
        JsonObject out = new JsonObject(); out.addProperty("type", "rooms"); out.addProperty("protocol", PROTOCOL); out.add("rooms", list);
        return out.toString();
    }
    private static void broadcastRooms() { String text = rooms(); for (Session s : List.copyOf(LOBBY)) send(s, text); }

    private static String object(String type, Object... pairs) {
        JsonObject o = new JsonObject(); o.addProperty("type", type);
        for (int i = 0; i < pairs.length; i += 2) {
            Object v = pairs[i + 1];
            if (v instanceof Number n) o.addProperty((String) pairs[i], n); else o.addProperty((String) pairs[i], String.valueOf(v));
        }
        return o.toString();
    }
    private static void error(Session session, String message) { send(session, object("error", "message", message)); }

    /** 순서를 지켜 보내기 대기열에 넣는다(기다리지 않는다). */
    private static void send(Session session, String text) { offer(session, text, false); }
    private static void close(Session session, CloseReason.CloseCode code, String reason) {
        try { if (session.isOpen()) session.close(new CloseReason(code, reason)); } catch (Exception ignored) { /* 이미 닫힘 */ }
    }
}
