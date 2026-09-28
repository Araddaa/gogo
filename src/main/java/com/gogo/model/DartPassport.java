package com.gogo.model;

import java.io.Serializable;
import java.util.*;

/** 다트가 꽂힌 시·군·구마다 찍히는 여행 도장 모음. 판이 바뀌어도 세션 동안 유지된다. */
public final class DartPassport implements Serializable {
    private static final long serialVersionUID = 1L;

    public static final class Stamp implements Serializable {
        private static final long serialVersionUID = 1L;
        private final String code, label, provinceCode, provinceName;
        private int count;
        Stamp(String code, String label, String provinceCode, String provinceName) { this.code = code; this.label = label; this.provinceCode = provinceCode; this.provinceName = provinceName; }
        public String getCode() { return code; }
        public String getLabel() { return label; }
        public String getProvinceCode() { return provinceCode; }
        public String getProvinceName() { return provinceName; }
        public int getCount() { return count; }
    }

    private final LinkedHashMap<String, Stamp> stamps = new LinkedHashMap<>();

    public void stamp(DartTicket ticket) {
        if (!ticket.isHit()) return;
        stamps.computeIfAbsent(ticket.getCode(), code -> new Stamp(code, ticket.getLabel(), ticket.getProvinceCode(), ticket.getProvinceName())).count++;
    }
    /** 최근에 처음 찍은 도장이 앞에 오도록. */
    public List<Stamp> getStamps() { var list = new ArrayList<>(stamps.values()); Collections.reverse(list); return list; }
    public int getSize() { return stamps.size(); }
    public int getProvinceCount() { return (int) stamps.values().stream().map(Stamp::getProvinceCode).distinct().count(); }
}
