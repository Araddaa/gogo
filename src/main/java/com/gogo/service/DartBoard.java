package com.gogo.service;

import com.google.gson.*;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * 다트 여행 지도의 서버 모델. 실제 시·군·구 경계를 SVG 좌표(가로 1000)로 바꿔 JSP가 그리게 하고,
 * 다트가 꽂힌 지점도 같은 도형으로 판정한다. 그리는 도형과 판정 도형이 같아서 화면과 결과가 어긋나지 않는다.
 * 좌표계: x = 경도, y = 웹 메르카토르 위도(남쪽이 +)에 같은 배율을 곱해 실제 모양을 유지한다.
 */
public final class DartBoard {
    public static final double WIDTH = 1000;
    private static final double D2R = Math.PI / 180;
    private static final double TOLERANCE = .7;      // SVG 단위(화면에선 0.3~0.6px). 보이지 않는 굴곡은 줄여 HTML 크기를 줄인다.
    private static final double MIN_ISLAND = .8;     // SVG 단위 면적. 이보다 작은 섬은 그리지도 판정하지도 않는다.
    private static final Set<String> FIT_SKIP = Set.of("28720"); // 옹진군 서해5도: 넣으면 지도 절반이 서해가 된다.
    private static final double DOKDO_LON = 131.5;
    private static final double[] DOKDO_PULL = {-.72, .12};      // 독도를 울릉도 곁으로 당겨 한 인셋에 담는다.
    private static final double[] INSET_SHIFT = {-1.05, .05};    // tools/build-korea-map.mjs 의 INSETS 와 같은 값
    private static final Map<String, String> METRO = Map.of("11", "서울", "26", "부산", "27", "대구", "28", "인천", "29", "광주", "30", "대전", "31", "울산");
    private static final DartBoard INSTANCE = load();

    public enum Kind { LAND, FOREIGN, SEA }

    /** JSP에서 EL로 읽는 시·군·구. */
    public static final class District {
        private final String code, name, provinceCode, provinceName, label, path;
        private final double[][] rings, shifts;
        private final double[] box;
        District(String code, String name, String provinceCode, String provinceName, String label, double[][] rings, double[][] shifts) {
            this.code = code; this.name = name; this.provinceCode = provinceCode; this.provinceName = provinceName; this.label = label;
            this.rings = rings; this.shifts = shifts; this.box = bounds(rings); this.path = path(rings);
        }
        public String getCode() { return code; }
        public String getName() { return name; }
        public String getProvinceCode() { return provinceCode; }
        public String getProvinceName() { return provinceName; }
        public String getLabel() { return label; }
        public String getPath() { return path; }
        /** 룰렛 칸에 넣는 짧은 이름. 시·도는 이미 정해져 있으므로 붙이지 않는다. */
        public String wheelName() { return name.replaceFirst("^(.+시)(.+구)$", "$1 $2"); }
    }

    public static final class Outline {
        private final String country, path;
        private final double[][] rings;
        private final double[] box;
        Outline(String country, double[][] rings) { this.country = country; this.rings = rings; this.box = bounds(rings); this.path = path(rings); }
        public String getCountry() { return country; }
        public String getPath() { return path; }
    }

    public record Hit(Kind kind, District district, String country, double x, double y, double latitude, double longitude) {}

    // 양쪽 경계의 단순화 오차만 허용한다. 넓은 간격은 중간 구를 건너뛰어 이웃으로 묶는다.
    private static final double NEIGHBOR_GAP = 2 * TOLERANCE;
    private static final double COAST_FALLBACK_KM = 4;
    private final List<District> districts;
    private final List<Outline> foreign;
    private final double minX, minY, scale, height;
    private final double[] inset;
    private final Map<String, Set<String>> neighbors;
    private final Map<String, double[]> interiors;

    private DartBoard(List<District> districts, List<Outline> foreign, double minX, double minY, double scale, double height, double[] inset,
                      Map<String, Set<String>> neighbors, Map<String, double[]> interiors) {
        this.districts = List.copyOf(districts); this.foreign = List.copyOf(foreign);
        this.minX = minX; this.minY = minY; this.scale = scale; this.height = height; this.inset = inset;
        this.neighbors = neighbors; this.interiors = interiors;
    }

    public static DartBoard get() { return INSTANCE; }
    public List<District> getDistricts() { return districts; }
    public List<Outline> getForeign() { return foreign; }
    public double getWidth() { return WIDTH; }
    public double getHeight() { return height; }
    /** 울릉도·독도 인셋 테두리 [x, y, w, h]. */
    public double[] getInset() { return inset.clone(); }

    /**
     * 여행 조건에서 고른 시·도를 지도 칸에 크게 채우는 변환. 전국이거나 없는 코드면 null.
     * 울릉도·독도처럼 구석 인셋으로 옮겨 둔 섬과, 본토에서 멀리 떨어진 섬은 확대 범위에서 뺀다.
     */
    public Focus focus(String provinceCode) {
        if (provinceCode == null || provinceCode.isEmpty()) return null;
        List<double[]> boxes = new ArrayList<>();
        String name = null;
        for (District d : districts) {
            if (!d.provinceCode.equals(provinceCode)) continue;
            if (name == null) name = d.provinceName;
            if (inInset(d.box)) continue;
            boxes.add(d.box);
        }
        if (boxes.isEmpty()) return null;
        double[] box = cluster(boxes, 48);
        double rim = Math.max(box[2] - box[0], box[3] - box[1]) * .12;
        double x0 = box[0] - rim, y0 = box[1] - rim, x1 = box[2] + rim, y1 = box[3] + rim;
        double margin = 16, availW = WIDTH - margin * 2, availH = height - margin * 2;
        double scale = Math.min(availW / (x1 - x0), availH / (y1 - y0));
        double tx = margin + (availW - (x1 - x0) * scale) / 2;
        double ty = margin + (availH - (y1 - y0) * scale) / 2;
        return new Focus(provinceCode, name, x0, y0, scale, tx, ty);
    }

    /** 고른 시·도를 지도 칸에 옮기는 변환. JSP와 조준 좌표 역변환이 같은 숫자를 쓴다. */
    public record Focus(String code, String name, double originX, double originY, double scale, double translateX, double translateY) {
        public String getName() { return name; }
        public double getScale() { return scale; }
        public double getOriginX() { return originX; }
        public double getOriginY() { return originY; }
        public double getTranslateX() { return translateX; }
        public double getTranslateY() { return translateY; }
        public String getTransform() {
            return String.format(Locale.US, "translate(%.2f %.2f) scale(%.4f) translate(%.2f %.2f)", translateX, translateY, scale, -originX, -originY);
        }
        /** 확대된 지도 위의 도장을 원래 화면 크기로 되돌리는 배율. */
        public double getInverse() { return 1 / scale; }
    }

    private boolean inInset(double[] box) {
        if (inset[2] <= 0 || inset[3] <= 0) return false;
        double cx = (box[0] + box[2]) / 2, cy = (box[1] + box[3]) / 2;
        return cx > inset[0] && cx < inset[0] + inset[2] && cy > inset[1] && cy < inset[1] + inset[3];
    }

    /** 가장 큰 구역에서 시작해 gap 안에 이어진 구역만 묶는다. */
    static double[] cluster(List<double[]> boxes, double gap) {
        int seed = 0;
        double best = -1;
        for (int i = 0; i < boxes.size(); i++) {
            double[] b = boxes.get(i);
            double area = (b[2] - b[0]) * (b[3] - b[1]);
            if (area > best) { best = area; seed = i; }
        }
        boolean[] used = new boolean[boxes.size()];
        used[seed] = true;
        double[] start = boxes.get(seed);
        double x0 = start[0], y0 = start[1], x1 = start[2], y1 = start[3];
        boolean grew = true;
        while (grew) {
            grew = false;
            for (int i = 0; i < boxes.size(); i++) {
                if (used[i]) continue;
                double[] b = boxes.get(i);
                if (b[2] < x0 - gap || b[0] > x1 + gap || b[3] < y0 - gap || b[1] > y1 + gap) continue;
                used[i] = true;
                grew = true;
                x0 = Math.min(x0, b[0]); y0 = Math.min(y0, b[1]); x1 = Math.max(x1, b[2]); y1 = Math.max(y1, b[3]);
            }
        }
        return new double[]{x0, y0, x1, y1};
    }

    public Optional<District> district(String code) { return districts.stream().filter(d -> d.code.equals(code)).findFirst(); }

    /** 당첨 시·군·구와 경계를 맞댄 시·군·구. 자기 자신은 항상 포함한다. */
    public Set<String> neighborhood(String code) {
        Set<String> found = neighbors.get(code);
        return found == null ? Set.of() : Collections.unmodifiableSet(found);
    }

    /** 행정구역 안의 한 점(위도, 경도). 테스트와 해안 보정에 쓴다. */
    public double[] sample(String code) {
        double[] point = interiors.get(code);
        if (point == null) throw new IllegalArgumentException("Unknown district " + code);
        return point.clone();
    }

    /**
     * 좌표가 속한 시·군·구. 해안선 밖으로 조금만 벗어나면 같은 시·도에서 4km 안의 가장 가까운 곳으로 붙인다.
     * 시·도가 다르면 넣지 않는다.
     */
    public District locatePlace(double latitude, double longitude, String provinceCode) {
        double[] xy = project(latitude, longitude);
        District inside = null; double insideArea = Double.POSITIVE_INFINITY;
        for (District d : districts) {
            if (!d.provinceCode.equals(provinceCode) || ringAt(d.rings, d.box, xy[0], xy[1]) < 0) continue;
            double area = 0; for (double[] ring : d.rings) area += area(ring);
            if (area < insideArea) { insideArea = area; inside = d; }
        }
        if (inside != null) return inside;
        District best = null; double bestKm = COAST_FALLBACK_KM;
        for (District d : districts) {
            if (!d.provinceCode.equals(provinceCode)) continue;
            double[] center = interiors.get(d.code);
            if (center == null) continue;
            double km = TravelRules.distanceKm(latitude, longitude, center[0], center[1]);
            if (km < bestKm) { bestKm = km; best = d; }
        }
        return best;
    }

    /** 지도 좌표 사각형 [minX, minY, maxX, maxY]에 걸치는 시·군·구. 확대 지도에서 보이는 곳만 그릴 때 쓴다. */
    public List<District> districtsIn(double[] box) {
        return districts.stream().filter(d -> d.box[2] >= box[0] && d.box[0] <= box[2] && d.box[3] >= box[1] && d.box[1] <= box[3]).toList();
    }

    /** 실제 위경도를 지도 좌표로. 울릉군처럼 인셋으로 옮긴 곳은 옮긴 자리로 보낸다. */
    public double[] project(double latitude, double longitude) {
        double lng = longitude, lat = latitude;
        if (longitude > 130.5) {
            boolean dokdo = longitude > DOKDO_LON;
            double[] shift = INSET_SHIFT;
            lng += shift[0] + (dokdo ? DOKDO_PULL[0] : 0); lat += shift[1] + (dokdo ? DOKDO_PULL[1] : 0);
        }
        return new double[]{(lng - minX) * scale, (projY(lat) - minY) * scale};
    }

    public Hit locate(double x, double y) {
        for (District d : districts) {
            int ring = ringAt(d.rings, d.box, x, y);
            if (ring >= 0) {
                double[] shift = d.shifts[ring];
                double lng = x / scale + minX - shift[0], lat = unprojY(y / scale + minY) - shift[1];
                return new Hit(Kind.LAND, d, null, x, y, lat, lng);
            }
        }
        double lng = x / scale + minX, lat = unprojY(y / scale + minY);
        for (Outline f : foreign) if (ringAt(f.rings, f.box, x, y) >= 0) return new Hit(Kind.FOREIGN, null, f.country, x, y, lat, lng);
        return new Hit(Kind.SEA, null, null, x, y, lat, lng);
    }

    /** 허용된 시·도의 육지 중 무작위 지점. 조준 없이 던지는 '운에 맡기기'에 쓴다. 면적이 넓을수록 잘 걸린다. */
    public Optional<Hit> randomLand(Set<String> allowedProvinces, Random random) {
        double[] box = null;
        for (District d : districts) {
            if (!allowedProvinces.contains(d.provinceCode)) continue;
            box = box == null ? d.box.clone() : new double[]{Math.min(box[0], d.box[0]), Math.min(box[1], d.box[1]), Math.max(box[2], d.box[2]), Math.max(box[3], d.box[3])};
        }
        if (box == null) return Optional.empty();
        for (int attempt = 0; attempt < 4000; attempt++) {
            Hit hit = locate(box[0] + random.nextDouble() * (box[2] - box[0]), box[1] + random.nextDouble() * (box[3] - box[1]));
            if (hit.kind() == Kind.LAND && allowedProvinces.contains(hit.district().provinceCode)) return Optional.of(hit);
        }
        return Optional.empty();
    }

    // ------------------------------------------------------------------ loading

    private static DartBoard load() {
        var stream = DartBoard.class.getResourceAsStream("/mapping/korea-map.json");
        if (stream == null) throw new IllegalStateException("Missing /mapping/korea-map.json");
        JsonObject raw;
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) { raw = JsonParser.parseReader(reader).getAsJsonObject(); }
        catch (java.io.IOException e) { throw new ExceptionInInitializerError(e); }
        double q = raw.get("q").getAsDouble();
        JsonObject provinceNames = raw.getAsJsonObject("provinces");

        record World(String code, String name, String province, List<double[]> rings, List<double[]> shifts, boolean inset) {}
        List<World> worlds = new ArrayList<>();
        for (JsonElement element : raw.getAsJsonArray("sgg")) {
            JsonArray row = element.getAsJsonArray();
            double[] inset = row.size() > 4 ? new double[]{row.get(4).getAsJsonArray().get(0).getAsDouble(), row.get(4).getAsJsonArray().get(1).getAsDouble()} : null;
            List<double[]> rings = new ArrayList<>(), shifts = new ArrayList<>();
            for (JsonElement ring : row.get(3).getAsJsonArray()) {
                JsonArray flat = ring.getAsJsonArray();
                double[] shift = inset == null ? new double[]{0, 0}
                    : flat.get(0).getAsDouble() / q > DOKDO_LON ? new double[]{inset[0] + DOKDO_PULL[0], inset[1] + DOKDO_PULL[1]} : inset;
                rings.add(decode(flat, q, shift)); shifts.add(shift);
            }
            worlds.add(new World(row.get(0).getAsString(), row.get(1).getAsString(), row.get(2).getAsString(), rings, shifts, inset != null));
        }

        double x0 = Double.MAX_VALUE, y0 = Double.MAX_VALUE, x1 = -Double.MAX_VALUE, y1 = -Double.MAX_VALUE;
        for (World w : worlds) {
            if (FIT_SKIP.contains(w.code)) continue;
            // 섬이 많은 시·군·구도 맞춤에는 가장 큰 땅만 쓴다 (인셋은 전체).
            List<double[]> fit = w.inset ? w.rings : List.of(w.rings.stream().max(Comparator.comparingDouble(DartBoard::area)).orElseThrow());
            for (double[] b : fit.stream().map(r -> bounds(new double[][]{r})).toList()) {
                x0 = Math.min(x0, b[0]); y0 = Math.min(y0, b[1]); x1 = Math.max(x1, b[2]); y1 = Math.max(y1, b[3]);
            }
        }
        double padX = (x1 - x0) * .04, padY = (y1 - y0) * .025;
        x0 -= padX; x1 += padX; y0 -= padY; y1 += padY;
        double scale = WIDTH / (x1 - x0), height = Math.round((y1 - y0) * scale);

        Map<String, Set<String>> provincesByName = new HashMap<>();
        for (World w : worlds) provincesByName.computeIfAbsent(w.name, k -> new HashSet<>()).add(w.province);
        List<District> districts = new ArrayList<>();
        double[] insetBox = null;
        for (World w : worlds) {
            List<double[]> rings = new ArrayList<>(), shifts = new ArrayList<>();
            for (int i = 0; i < w.rings.size(); i++) {
                double[] svg = simplify(toSvg(w.rings.get(i), x0, y0, scale), w.inset ? .1 : TOLERANCE);
                if (svg.length < 8 || !w.inset && area(svg) < MIN_ISLAND) continue;
                rings.add(svg); shifts.add(w.shifts.get(i));
            }
            if (rings.isEmpty()) { // 아주 작은 곳도 가장 큰 섬 하나는 남긴다.
                int best = 0; for (int i = 1; i < w.rings.size(); i++) if (area(w.rings.get(i)) > area(w.rings.get(best))) best = i;
                rings.add(toSvg(w.rings.get(best), x0, y0, scale)); shifts.add(w.shifts.get(best));
            }
            String provinceName = provinceNames.has(w.province) ? provinceNames.get(w.province).getAsString() : "";
            District d = new District(w.code, w.name, w.province, provinceName, label(w.name, w.province, provinceName, provincesByName.get(w.name).size() > 1),
                rings.toArray(double[][]::new), shifts.toArray(double[][]::new));
            if (w.inset) insetBox = d.box;
            districts.add(d);
        }
        districts.sort(Comparator.comparing(d -> d.code));

        List<Outline> foreign = new ArrayList<>();
        for (JsonElement element : raw.getAsJsonArray("foreign")) {
            JsonArray row = element.getAsJsonArray();
            List<double[]> rings = new ArrayList<>();
            for (JsonElement ring : row.get(1).getAsJsonArray()) {
                double[] svg = simplify(toSvg(decode(ring.getAsJsonArray(), q, new double[]{0, 0}), x0, y0, scale), TOLERANCE * 2);
                double[] b = bounds(new double[][]{svg});
                boolean visible = b[2] > -50 && b[0] < WIDTH + 50 && b[3] > -50 && b[1] < height + 50;
                if (svg.length >= 8 && visible) rings.add(svg);
            }
            if (!rings.isEmpty()) foreign.add(new Outline(row.get(0).getAsString(), rings.toArray(double[][]::new)));
        }
        double[] inset = insetBox == null ? new double[]{0, 0, 0, 0}
            : new double[]{round(insetBox[0] - 12), round(insetBox[1] - 12), round(insetBox[2] - insetBox[0] + 24), round(insetBox[3] - insetBox[1] + 24)};
        Map<String, double[]> interiors = new HashMap<>();
        for (District d : districts) interiors.put(d.code, interior(d, districts, x0, y0, scale));
        return new DartBoard(districts, foreign, x0, y0, scale, height, inset, adjacency(districts), interiors);
    }

    /** 경계가 맞닿거나 좁은 강·도로만 사이에 둔 시·군·구. */
    static Map<String, Set<String>> adjacency(List<District> districts) {
        Map<String, Set<String>> out = new HashMap<>();
        for (District d : districts) out.computeIfAbsent(d.code, k -> new HashSet<>()).add(d.code);
        for (int i = 0; i < districts.size(); i++) {
            District a = districts.get(i);
            for (int j = i + 1; j < districts.size(); j++) {
                District b = districts.get(j);
                if (!boxesNear(a.box, b.box, NEIGHBOR_GAP) || !touch(a, b, NEIGHBOR_GAP)) continue;
                out.get(a.code).add(b.code);
                out.get(b.code).add(a.code);
            }
        }
        return out;
    }

    static boolean boxesNear(double[] a, double[] b, double gap) {
        return a[2] + gap >= b[0] && b[2] + gap >= a[0] && a[3] + gap >= b[1] && b[3] + gap >= a[1];
    }

    static boolean touch(District a, District b, double gap) {
        return nearEdge(a.rings, b.rings, gap) || nearEdge(b.rings, a.rings, gap);
    }

    /** a의 꼭짓점이 b의 변에서 gap 안에 있으면 인접으로 본다. */
    static boolean nearEdge(double[][] points, double[][] edges, double gap) {
        double gap2 = gap * gap;
        for (double[] ring : points) {
            for (int i = 0; i < ring.length; i += 2) {
                double x = ring[i], y = ring[i + 1];
                for (double[] edge : edges) {
                    for (int j = 0, k = edge.length - 2; j < edge.length; k = j, j += 2) {
                        if (segmentDistance2(x, y, edge[k], edge[k + 1], edge[j], edge[j + 1]) <= gap2) return true;
                    }
                }
            }
        }
        return false;
    }

    static double segmentDistance2(double px, double py, double ax, double ay, double bx, double by) {
        double dx = bx - ax, dy = by - ay, len = dx * dx + dy * dy;
        double t = len == 0 ? 0 : Math.max(0, Math.min(1, ((px - ax) * dx + (py - ay) * dy) / len));
        double qx = ax + t * dx - px, qy = ay + t * dy - py;
        return qx * qx + qy * qy;
    }

    static double[] interior(District d, List<District> all, double minX, double minY, double scale) {
        double[] box = d.box;
        int steps = 24;
        double[] overlap = null;
        for (int iy = 0; iy < steps; iy++) {
            for (int ix = 0; ix < steps; ix++) {
                double x = box[0] + (box[2] - box[0]) * (ix + .5) / steps;
                double y = box[1] + (box[3] - box[1]) * (iy + .5) / steps;
                int ring = ringAt(d.rings, d.box, x, y);
                if (ring < 0) continue;
                double[] point = latLng(d, x, y, ring, minX, minY, scale);
                boolean shared = false;
                for (District other : all) {
                    if (other == d || !other.provinceCode.equals(d.provinceCode)) continue;
                    if (ringAt(other.rings, other.box, x, y) >= 0) { shared = true; break; }
                }
                if (!shared) return point;
                if (overlap == null) overlap = point;
            }
        }
        return overlap != null ? overlap : latLng(d, d.rings[0][0], d.rings[0][1], 0, minX, minY, scale);
    }

    static double[] latLng(District d, double x, double y, int ring, double minX, double minY, double scale) {
        double[] shift = d.shifts[ring];
        return new double[]{unprojY(y / scale + minY) - shift[1], x / scale + minX - shift[0]};
    }

    static String label(String name, String province, String provinceName, boolean ambiguous) {
        String pretty = name.replaceFirst("^(.+시)(.+구)$", "$1 $2"); // 수원시장안구 → 수원시 장안구
        if (METRO.containsKey(province)) return METRO.get(province) + " " + pretty;
        return ambiguous && !provinceName.isEmpty() ? provinceName + " " + pretty : pretty; // 강원 고성군 / 경남 고성군
    }

    // ------------------------------------------------------------------ geometry

    static double projY(double lat) { return -Math.log(Math.tan(Math.PI / 4 + lat * D2R / 2)) / D2R; }
    static double unprojY(double y) { return (2 * Math.atan(Math.exp(-y * D2R)) - Math.PI / 2) / D2R; }

    private static double[] decode(JsonArray flat, double q, double[] shift) {
        double[] pts = new double[flat.size()];
        long qx = 0, qy = 0;
        for (int i = 0; i < flat.size(); i += 2) {
            qx = i == 0 ? flat.get(0).getAsLong() : qx + flat.get(i).getAsLong();
            qy = i == 0 ? flat.get(1).getAsLong() : qy + flat.get(i + 1).getAsLong();
            pts[i] = qx / q + shift[0]; pts[i + 1] = projY(qy / q + shift[1]);
        }
        return pts;
    }
    private static double[] toSvg(double[] world, double x0, double y0, double scale) {
        double[] out = new double[world.length];
        for (int i = 0; i < world.length; i += 2) { out[i] = round((world[i] - x0) * scale); out[i + 1] = round((world[i + 1] - y0) * scale); }
        return out;
    }
    private static double round(double v) { return Math.round(v * 10) / 10.0; }

    static double[] simplify(double[] pts, double tolerance) {
        int n = pts.length / 2;
        if (n < 4) return pts;
        boolean[] keep = new boolean[n]; keep[0] = keep[n - 1] = true;
        Deque<int[]> stack = new ArrayDeque<>(); stack.push(new int[]{0, n - 1});
        while (!stack.isEmpty()) {
            int[] span = stack.pop(); int first = span[0], last = span[1];
            double ax = pts[first * 2], ay = pts[first * 2 + 1], bx = pts[last * 2], by = pts[last * 2 + 1];
            double dx = bx - ax, dy = by - ay, length = Math.hypot(dx, dy), max = tolerance; int index = -1;
            for (int i = first + 1; i < last; i++) {
                double px = pts[i * 2], py = pts[i * 2 + 1];
                double distance = length > 0 ? Math.abs(dy * px - dx * py + bx * ay - by * ax) / length : Math.hypot(px - ax, py - ay);
                if (distance > max) { max = distance; index = i; }
            }
            if (index > 0) { keep[index] = true; stack.push(new int[]{first, index}); stack.push(new int[]{index, last}); }
        }
        int count = 0; for (boolean k : keep) if (k) count++;
        double[] out = new double[count * 2]; int j = 0;
        for (int i = 0; i < n; i++) if (keep[i]) { out[j++] = pts[i * 2]; out[j++] = pts[i * 2 + 1]; }
        return out;
    }
    static double area(double[] pts) {
        double sum = 0;
        for (int i = 0, j = pts.length - 2; i < pts.length; j = i, i += 2) sum += (pts[j] + pts[i]) * (pts[j + 1] - pts[i + 1]);
        return Math.abs(sum / 2);
    }
    static double[] bounds(double[][] rings) {
        double x0 = Double.MAX_VALUE, y0 = Double.MAX_VALUE, x1 = -Double.MAX_VALUE, y1 = -Double.MAX_VALUE;
        for (double[] pts : rings) for (int i = 0; i < pts.length; i += 2) {
            x0 = Math.min(x0, pts[i]); x1 = Math.max(x1, pts[i]); y0 = Math.min(y0, pts[i + 1]); y1 = Math.max(y1, pts[i + 1]);
        }
        return new double[]{x0, y0, x1, y1};
    }
    /** even-odd 규칙으로 모든 링을 함께 판정해 섬과 구멍을 따로 다루지 않는다. 안이면 마지막으로 교차한 링 번호. */
    static int ringAt(double[][] rings, double[] box, double x, double y) {
        if (x < box[0] || x > box[2] || y < box[1] || y > box[3]) return -1;
        boolean inside = false; int last = -1;
        for (int r = 0; r < rings.length; r++) {
            double[] pts = rings[r];
            for (int i = 0, j = pts.length - 2; i < pts.length; j = i, i += 2) {
                double yi = pts[i + 1], yj = pts[j + 1];
                if ((yi > y) != (yj > y) && x < (pts[j] - pts[i]) * (y - yi) / (yj - yi) + pts[i]) { inside = !inside; last = r; }
            }
        }
        return inside ? last : -1;
    }
    /** 정수 좌표의 상대 경로("M x y l dx dy dx dy … z")로 써서 인라인 SVG 크기를 줄인다. */
    private static String path(double[][] rings) {
        StringBuilder out = new StringBuilder();
        for (double[] pts : rings) {
            long px = Math.round(pts[0]), py = Math.round(pts[1]);
            out.append('M').append(px).append(' ').append(py).append('l');
            boolean first = true;
            for (int i = 2; i < pts.length; i += 2) {
                long x = Math.round(pts[i]), y = Math.round(pts[i + 1]);
                if (x == px && y == py) continue;
                if (!first) out.append(' ');
                out.append(x - px).append(' ').append(y - py);
                px = x; py = y; first = false;
            }
            out.append('z');
        }
        return out.toString();
    }
}
