package com.gogo.config;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** The most recent 5xx responses, kept in memory for the developer page. Only method, path (no query), status and
 *  exception type are stored: never messages, parameters or user data. */
public final class ServerErrorLog {
    public record Entry(Instant at, int status, String method, String path, String type) {}
    static final int CAPACITY = 50;
    private static final Deque<Entry> ENTRIES = new ArrayDeque<>();
    private static long total;
    private ServerErrorLog() {}

    private static final String RECORDED = ServerErrorLog.class.getName() + ".recorded";

    /** Records once per request: the filter, the error page and ApiFilter may each see the same failure. */
    public static void record(jakarta.servlet.http.HttpServletRequest request, int status, String path, Throwable error) {
        if (request.getAttribute(RECORDED) != null) return;
        request.setAttribute(RECORDED, Boolean.TRUE);
        record(status, request.getMethod(), path, error);
    }

    static void record(int status, String method, String path, Throwable error) {
        String safePath = path == null ? "" : path.length() > 120 ? path.substring(0, 120) + "…" : path;
        Throwable root = error;
        while (root != null && root.getCause() != null && root.getCause() != root) root = root.getCause();
        var entry = new Entry(Instant.now(), status, method, safePath, root == null ? "" : root.getClass().getSimpleName());
        synchronized (ENTRIES) {
            if (ENTRIES.size() == CAPACITY) ENTRIES.removeLast();
            ENTRIES.addFirst(entry);
            total++;
        }
    }

    /** Newest first. */
    public static List<Entry> recent() { synchronized (ENTRIES) { return new ArrayList<>(ENTRIES); } }
    /** All errors since start, including those no longer in the list. */
    public static long total() { synchronized (ENTRIES) { return total; } }
    public static void clear() { synchronized (ENTRIES) { ENTRIES.clear(); total = 0; } }
}
