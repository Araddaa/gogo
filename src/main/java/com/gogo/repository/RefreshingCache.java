package com.gogo.repository;

import java.sql.SQLException;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongSupplier;

/**
 * 느린 원격 조회 결과를 메모리에 둔다. 처음 한 번만 요청이 기다리고, 유효 시간이 지나면 기존 값을 계속 주면서
 * 뒤에서 한 번만 다시 읽는다. 다시 읽기에 실패하면 기존 값을 그대로 쓰고 1분 뒤에 다시 시도한다.
 */
final class RefreshingCache<T> {
    interface Loader<T> { T load() throws SQLException; }

    static final long RETRY_MILLIS = 60_000;
    private final String name;
    private final Loader<T> loader;
    private final long ttlMillis;
    private final LongSupplier clock;
    private final Executor background;
    private final Object lock = new Object();
    private final AtomicBoolean refreshing = new AtomicBoolean();
    private volatile T value;
    private volatile long loadedAt;

    RefreshingCache(String name, Loader<T> loader, long ttlMillis) {
        this(name, loader, ttlMillis, System::currentTimeMillis, task -> {
            Thread thread = new Thread(task, name);
            thread.setDaemon(true);
            thread.start();
        });
    }

    RefreshingCache(String name, Loader<T> loader, long ttlMillis, LongSupplier clock, Executor background) {
        this.name = name;
        this.loader = loader;
        this.ttlMillis = ttlMillis;
        this.clock = clock;
        this.background = background;
    }

    T get() throws SQLException {
        T current = value;
        if (current != null) {
            if (clock.getAsLong() - loadedAt >= ttlMillis) refreshInBackground();
            return current;
        }
        synchronized (lock) {
            if (value == null) store(loader.load());
            return value;
        }
    }

    /** Loads in the background now (server start), so the first visitor does not wait for it. */
    void warm() {
        background.execute(() -> {
            try { get(); } catch (SQLException | RuntimeException e) { report("warm-up", e); }
        });
    }

    /** Forgets the value; the next request reads it again and waits for it (used right after data imports). */
    void invalidate() { value = null; }

    private void refreshInBackground() {
        if (!refreshing.compareAndSet(false, true)) return;
        try {
            background.execute(() -> {
                try {
                    T fresh = loader.load();
                    synchronized (lock) { store(fresh); }
                } catch (SQLException | RuntimeException e) {
                    loadedAt = clock.getAsLong() - ttlMillis + RETRY_MILLIS;
                    report("refresh", e);
                } finally {
                    refreshing.set(false);
                }
            });
        } catch (RuntimeException e) {
            refreshing.set(false);
            report("refresh start", e);
        }
    }

    private void store(T fresh) {
        value = fresh;
        loadedAt = clock.getAsLong();
    }

    private void report(String step, Exception e) {
        System.err.println("[" + name + "] " + step + " failed, keeping the cached value: " + e.getClass().getSimpleName());
    }
}
