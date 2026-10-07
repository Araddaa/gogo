package com.gogo.service;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * 읍면동(행정동) 경계. 보관함 '나의 여행 지도'에서 시·군·구를 누르면 그 안의 읍면동을 확대해 보여주고,
 * 다녀온 여행지가 어느 동인지 판정한다. 좌표는 다트 지도(DartBoard)와 같은 지도 좌표라 두 지도가 그대로 겹친다.
 * 데이터: tools/build-emd-map.mjs 가 만든 /mapping/korea-emd.json. 처음 쓸 때 한 번만 읽는다.
 */
public final class EmdBoard {
    /** JSP에서 EL로 읽는 읍면동 하나. path는 확대해서 보여줄 거라 소수 둘째 자리까지 쓴다. */
    public static final class Emd {
        private final String code, name, sggCode, path;
        private final double[][] rings;
        private final double[] box;
        Emd(String code, String name, String sggCode, double[][] rings) {
            this.code = code; this.name = name; this.sggCode = sggCode; this.rings = rings; this.box = bounds(rings); this.path = path(rings);
        }
        public String getCode() { return code; }
        public String getName() { return name; }
        public String getSggCode() { return sggCode; }
        public String getPath() { return path; }
    }

    private static final class Holder { static final EmdBoard INSTANCE = load(); }
    private final Map<String, List<Emd>> bySgg;
    private final Map<String, Emd> byCode;

    private EmdBoard(List<Emd> all) {
        Map<String, List<Emd>> groups = new LinkedHashMap<>();
        Map<String, Emd> codes = new HashMap<>();
        for (Emd e : all) { groups.computeIfAbsent(e.sggCode, k -> new ArrayList<>()).add(e); codes.put(e.code, e); }
        groups.replaceAll((k, v) -> List.copyOf(v));
        this.bySgg = Map.copyOf(groups); this.byCode = Map.copyOf(codes);
    }

    public static EmdBoard get() { return Holder.INSTANCE; }
    public int total() { return byCode.size(); }
    public Optional<Emd> emd(String code) { return Optional.ofNullable(byCode.get(code)); }
    /** 시·군·구 안의 읍면동 (이름순). */
    public List<Emd> in(String sggCode) { return bySgg.getOrDefault(sggCode, List.of()); }

    /** 시·군·구 안 읍면동을 모두 감싸는 사각형 [minX, minY, maxX, maxY]. 없으면 null. */
    public double[] box(String sggCode) {
        double[] box = null;
        for (Emd e : in(sggCode)) box = box == null ? e.box.clone()
            : new double[]{Math.min(box[0], e.box[0]), Math.min(box[1], e.box[1]), Math.max(box[2], e.box[2]), Math.max(box[3], e.box[3])};
        return box;
    }

    /** 지도 좌표가 속한 읍면동. 경계를 단순화해 해안·경계선 위 점이 살짝 밖에 떨어지면 가장 가까운 동을 고른다. */
    public Optional<Emd> locate(String sggCode, double x, double y) {
        Emd nearest = null; double best = Double.MAX_VALUE;
        for (Emd e : in(sggCode)) {
            if (x >= e.box[0] && x <= e.box[2] && y >= e.box[1] && y <= e.box[3])
                for (double[] ring : e.rings) if (inside(ring, x, y)) return Optional.of(e);
            for (double[] ring : e.rings) for (int i = 0; i < ring.length; i += 2) {
                double d = Math.hypot(ring[i] - x, ring[i + 1] - y);
                if (d < best) { best = d; nearest = e; }
            }
        }
        return Optional.ofNullable(nearest);
    }

    // ------------------------------------------------------------------ loading

    private static EmdBoard load() {
        var stream = EmdBoard.class.getResourceAsStream("/mapping/korea-emd.json");
        if (stream == null) throw new IllegalStateException("Missing /mapping/korea-emd.json (tools/build-emd-map.mjs 로 만들어 주세요)");
        JsonObject raw;
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) { raw = JsonParser.parseReader(reader).getAsJsonObject(); }
        catch (java.io.IOException e) { throw new ExceptionInInitializerError(e); }
        double q = raw.get("q").getAsDouble();
        DartBoard board = DartBoard.get();
        List<Emd> all = new ArrayList<>();
        for (JsonElement element : raw.getAsJsonArray("emd")) {
            JsonArray row = element.getAsJsonArray();
            List<double[]> rings = new ArrayList<>();
            for (JsonElement r : row.get(3).getAsJsonArray()) {
                JsonArray flat = r.getAsJsonArray();
                double[] ring = new double[flat.size()];
                long lon = 0, lat = 0;
                for (int i = 0; i < flat.size(); i += 2) {
                    // 첫 점은 절대값, 나머지는 앞 점과의 차이(0.0001° 단위)
                    lon = i == 0 ? flat.get(0).getAsLong() : lon + flat.get(i).getAsLong();
                    lat = i == 0 ? flat.get(1).getAsLong() : lat + flat.get(i + 1).getAsLong();
                    double[] xy = board.project(lat / q, lon / q);   // 울릉도·독도 인셋도 다트 지도와 똑같이 옮긴다
                    ring[i] = xy[0]; ring[i + 1] = xy[1];
                }
                if (ring.length >= 8) rings.add(ring);
            }
            if (!rings.isEmpty()) all.add(new Emd(row.get(0).getAsString(), row.get(1).getAsString(), row.get(2).getAsString(), rings.toArray(double[][]::new)));
        }
        all.sort(Comparator.comparing((Emd e) -> e.sggCode).thenComparing(e -> e.name));
        return new EmdBoard(all);
    }

    private static double[] bounds(double[][] rings) {
        double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
        for (double[] ring : rings) for (int i = 0; i < ring.length; i += 2) {
            minX = Math.min(minX, ring[i]); maxX = Math.max(maxX, ring[i]); minY = Math.min(minY, ring[i + 1]); maxY = Math.max(maxY, ring[i + 1]);
        }
        return new double[]{minX, minY, maxX, maxY};
    }

    private static String path(double[][] rings) {
        StringBuilder out = new StringBuilder();
        for (double[] ring : rings) {
            for (int i = 0; i < ring.length; i += 2) out.append(i == 0 ? 'M' : 'L').append(fmt(ring[i])).append(' ').append(fmt(ring[i + 1]));
            out.append('Z');
        }
        return out.toString();
    }
    private static String fmt(double v) { return String.valueOf(Math.round(v * 100) / 100.0); }

    /** 짝홀 규칙으로 점이 고리 안에 있는지. */
    private static boolean inside(double[] ring, double x, double y) {
        boolean in = false;
        for (int i = 0, j = ring.length - 2; i < ring.length; j = i, i += 2) {
            double xi = ring[i], yi = ring[i + 1], xj = ring[j], yj = ring[j + 1];
            if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) in = !in;
        }
        return in;
    }
}  