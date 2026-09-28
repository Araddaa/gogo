package com.gogo.model;

import java.io.Serializable;
import java.util.*;

/** 세션에 저장되는 다트 한 판: 다트 세 발과 발급된 티켓, 조준선 속도. */
public final class DartRound implements Serializable {
    private static final long serialVersionUID = 1L;
    public static final int DARTS = 3;
    public static final Set<String> SPEEDS = Set.of("slow", "normal", "fast");
    private final List<DartTicket> tickets = new ArrayList<>();
    private String speed = "normal";

    public List<DartTicket> getTickets() { return Collections.unmodifiableList(tickets); }
    public int getUsed() { return tickets.size(); }
    public int getDartsLeft() { return DARTS - tickets.size(); }
    public boolean isFinished() { return tickets.size() >= DARTS; }
    public boolean isHasHit() { return tickets.stream().anyMatch(DartTicket::isHit); }
    public String getSpeed() { return speed; }

    public void setSpeed(String speed) {
        if (!SPEEDS.contains(speed)) throw new IllegalArgumentException("speed");
        this.speed = speed;
    }
    public int nextNumber() { return tickets.size() + 1; }
    public void add(DartTicket ticket) {
        if (isFinished()) throw new IllegalStateException("No darts left");
        tickets.add(ticket);
    }
    public Optional<DartTicket> hitTicket(int number) {
        return tickets.stream().filter(t -> t.getNumber() == number && t.isHit()).findFirst();
    }
}
