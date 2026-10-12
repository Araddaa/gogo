package com.gogo.service;

import com.gogo.config.ApiException;
import com.gogo.model.*;
import com.google.gson.*;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * 추천 결과(후보 최대 12곳)로 여행 루트를 짠다.
 * 1) 여행 기간 × 스타일별 안전 상한만큼 후보를 고르고, 이동·방문시간으로 하루를 채운다.
 * 2) 출발지에서 가까운 곳부터 잇고(최근접 이웃), 교차하는 구간을 풀어(2-opt) 이동 거리를 줄인다.
 * 3) 이동·머무는 시간이 10:00~18:00에 들어오도록 날짜에 나눈다.
 * 이동 시간은 LegTimer가 정한다. 기본은 직선거리 × 1.3(도로 보정) 추정치이고, RouteServlet은 실제 도로·보행 경로(OSRM) 값을 넘긴다.
 */
public final class RouteService {
    /** 한 구간의 이동. source는 화면 표시용 근거 (도로 실측, 도보 실측, 추정). */
    public record Timing(double km, int minutes, String source) {}
    public interface LegTimer { Timing time(double fromLat, double fromLng, double toLat, double toLng, boolean transit); }
    /** 직선거리 × 1.3 추정. 실제 경로를 받지 못한 구간도 이 값을 쓴다. */
    public static final LegTimer ESTIMATE = (aLat, aLng, bLat, bLng, transit) -> {
        double road = TravelRules.distanceKm(aLat, aLng, bLat, bLng) * RouteService.ROAD_FACTOR;
        return new Timing(road, travelMinutes(road, transit), transit ? "대중교통 추정" : "추정");
    };
    /** 직선거리를 도로 거리로 어림할 때 곱하는 값. */
    public static final double ROAD_FACTOR = 1.3;
    private static final int DAY_START = 10 * 60;
    private static final int DAY_END = 18 * 60;
    private static final double RANK_PENALTY_KM = 3;   // 추천 순위가 한 칸 내려갈 때 더하는 거리
    private static final String[] COLORS = {"#ff8164", "#3866ff", "#2f9a70", "#8a6fd1"};
    private final DartBoard board;

    public RouteService(DartBoard board) { this.board = board; }

    record Spot(long placeId, String name, String address, String regionName, String provinceName, List<String> themes, double lat, double lng, int rank) {}

    public TripRoute plan(JsonObject snapshot, Long startPlaceId) { return plan(snapshot, startPlaceId, ESTIMATE); }

    /** 경로 요청용 후보 동선. 시간 제한으로 빠질 후보도 포함해 실제 이동 시간을 먼저 확인한다. */
    public TripRoute planForRouting(JsonObject snapshot, Long startPlaceId) {
        return plan(snapshot, startPlaceId, ESTIMATE, false);
    }

    /** 후보 순서는 직선거리로 정하고, timer의 이동 시간에 따라 날짜 배정·방문 수를 조정한다. */
    public TripRoute plan(JsonObject snapshot, Long startPlaceId, LegTimer timer) {
        return plan(snapshot, startPlaceId, timer, true);
    }

    private TripRoute plan(JsonObject snapshot, Long startPlaceId, LegTimer timer, boolean limitHours) {
        List<Spot> pool = spots(snapshot);
        if (pool.isEmpty()) throw new ApiException(404, "루트를 짤 추천 여행지가 없어요. 게임으로 여행지를 먼저 찾아주세요.");
        JsonObject condition = snapshot.has("tripCondition") && snapshot.get("tripCondition").isJsonObject() ? snapshot.getAsJsonObject("tripCondition") : new JsonObject();
        String period = text(condition, "periodCode", "ONE_NIGHT"), style = text(condition, "travelStyleCode", "BALANCED"), transport = text(condition, "transportCode", "PUBLIC");
        int dayCount = switch (period) { case "DAY_TRIP" -> 1; case "TWO_NIGHTS" -> 3; case "LONG_TRIP" -> 4; default -> 2; };
        int perDay = switch (style) { case "BUSY" -> 6; case "RELAXED" -> 4; default -> 5; };
        int stay = switch (style) { case "BUSY" -> 60; case "RELAXED" -> 120; default -> 90; };
        boolean transit = transport.equals("PUBLIC");

        RouteOrigin origin=RouteOrigin.read(snapshot);
        boolean manual=snapshot.has("manualRouteOrder")&&snapshot.get("manualRouteOrder").getAsBoolean()&&startPlaceId==null;
        Spot defaultStart=origin==null?pool.get(0):Collections.min(pool,Comparator.comparingDouble(s->TravelRules.distanceKm(origin.lat(),origin.lng(),s.lat,s.lng)));
        Spot start = manual?pool.get(0):pool.stream().filter(s -> startPlaceId != null && s.placeId == startPlaceId).findFirst().orElse(defaultStart);
        int need = Math.min(pool.size(), dayCount * perDay);
        Set<Long> selectedIds = new HashSet<>();
        if(snapshot.has("routeSelectedIds"))for(JsonElement e:snapshot.getAsJsonArray("routeSelectedIds"))selectedIds.add(e.getAsLong());
        List<Spot> chosen = pool.stream()
            .sorted(Comparator.comparingInt((Spot s)->s==start?-1:selectedIds.contains(s.placeId)?0:1)
                .thenComparingDouble(s -> km(start, s) + s.rank * RANK_PENALTY_KM))
            .limit(need).toList();
        List<Spot> order = manual?new ArrayList<>(pool):improve(nearestNeighbour(chosen, start));
        Map<Integer, Lodge> lodges = lodges(snapshot);
        Map<Long,Integer> hotelDays = new HashMap<>();
        if(!manual&&!lodges.isEmpty()&&dayCount>1){
            var anchors=new JsonObject();
            for(var entry:lodges.entrySet())if(entry.getKey()<dayCount){
                var anchor=new JsonObject();anchor.addProperty("latitude",entry.getValue().lat());anchor.addProperty("longitude",entry.getValue().lng());
                anchors.add(String.valueOf(entry.getKey()),anchor);
            }
            var points=new ArrayList<JsonObject>();
            for(var spot:chosen){var point=new JsonObject();point.addProperty("placeId",spot.placeId);point.addProperty("latitude",spot.lat);point.addProperty("longitude",spot.lng);points.add(point);}
            var anchored=SharedTripOrderService.plan(points,dayCount,anchors,start.placeId);
            var byId=new HashMap<Long,Spot>();for(var spot:chosen)byId.put(spot.placeId,spot);
            order=new ArrayList<>();
            for(var point:anchored.stops()){long id=point.get("placeId").getAsLong();order.add(byId.get(id));hotelDays.put(id,point.get("day").getAsInt());}
        }

        int requestedDays = dayCount;
        dayCount = Math.min(dayCount, order.size()+(origin==null?0:1));
        List<RouteDay> days = new ArrayList<>();
        List<String> notes = new ArrayList<>();
        double totalKm = 0; int totalMove = 0, index = 0, globalOrder = 1, tooFar = 0;
        Spot previous = origin==null?null:new Spot(-1,origin.name(),"출발지","","",List.of(),origin.lat(),origin.lng(),-1);
        String morningLodge = null;   // 오늘 아침 출발지가 된 전날 숙소 이름
        for (int d = 0; d < dayCount && index < order.size(); d++) {
            // Fill today's available hours, reserving at least one stop for each remaining day.
            int size = Math.min(perDay, Math.max(1,order.size()-index-(dayCount-d-1)));
            if(!hotelDays.isEmpty()){
                int assigned=0;for(int i=index;i<order.size()&&hotelDays.get(order.get(i).placeId)<=d+1;i++)assigned++;
                size=Math.min(perDay,Math.max(1,assigned));
            }
            List<RouteStop> stops = new ArrayList<>();
            List<String> legUrls = new ArrayList<>();
            Spot morningFrom = previous;
            String overnightUrl = null;
            double dayKm = 0; int dayMove = 0, clock = d==0&&origin!=null?origin.departure():DAY_START;
            while (stops.size() < size && index < order.size()) {
                Spot spot = order.get(index);
                double legKm = 0; int legMinutes = 0; String legSource = null;
                if (previous != null && previous!=spot) {
                    Timing timing = timer.time(previous.lat, previous.lng, spot.lat, spot.lng, transit);
                    legKm = timing.km(); legMinutes = timing.minutes(); legSource = timing.source();
                }
                if(d==0&&index==0&&origin!=null&&origin.intercityMinutes()!=null){legMinutes=origin.intercityMinutes();legSource="장거리 이동 · 직접 입력";}
                Lodge tonight=d<dayCount-1?lodges.get(d+1):null;
                int hotelMinutes=tonight==null?0:timer.time(spot.lat,spot.lng,tonight.lat(),tonight.lng(),transit).minutes();
                if(d==0&&index==0&&origin!=null&&limitHours&&(origin.arrivalDayOnly()||(long)clock+legMinutes+stay>DAY_END)){
                    RouteLodging arrivalLodging=null;
                    Spot arrivalAt=spot;
                    if(tonight!=null){
                        arrivalAt=new Spot(-101,tonight.name(),tonight.address(),"","",List.of(),tonight.lat(),tonight.lng(),-1);
                        Timing arrival=timer.time(previous.lat,previous.lng,arrivalAt.lat,arrivalAt.lng,transit);
                        legKm=arrival.km();legMinutes=origin.intercityMinutes()==null?arrival.minutes():origin.intercityMinutes();
                        legSource=origin.intercityMinutes()==null?arrival.source():"장거리 이동 · 직접 입력";
                        double[] xy=board.project(arrivalAt.lat,arrivalAt.lng);
                        arrivalLodging=new RouteLodging(1,tonight.contentId(),tonight.name(),tonight.address(),tonight.tel(),arrivalAt.lat,arrivalAt.lng,xy[0],xy[1],time(clock+legMinutes),legKm,legMinutes,legSource,legUrl(previous,arrivalAt,transit));
                    }
                    if((long)clock+legMinutes>=24*60)throw new ApiException(422,"장거리 이동이 하루를 넘어요. 실제 기차·버스 이동시간을 직접 입력해주세요.");
                    days.add(new RouteDay(1,List.of(),null,List.of(),COLORS[0],legKm,legMinutes).lodging(arrivalLodging).travelOnly(time(clock),time(clock+legMinutes),origin.name()+" → "+arrivalAt.name()+(arrivalLodging==null?" 인근":"")+" · "+legSource+". "+(dayCount>1?"첫날은 이동 후 쉬고 다음 날 관광을 시작해요.":"오늘은 이동일만 배정돼요. 관광하려면 여행 기간을 늘려주세요.")));
                    totalKm+=legKm;totalMove+=legMinutes;previous=arrivalAt;morningLodge=arrivalLodging==null?null:arrivalLodging.getName();break;
                }
                // 큰 이동 시간도 정수 넘침으로 시간 제한을 벗어나지 않도록 long으로 비교한다.
                // Touring ends at 18:00; intercity return travel may finish later and is warned separately.
                if (limitHours && (long) clock + legMinutes + stay + hotelMinutes > DAY_END) {
                    // Once today's visits exist, defer this stop rather than dropping it:
                    // tomorrow's departure is the hotel, not the last tourist attraction.
                    if(!stops.isEmpty()&&tonight!=null)break;
                    if ((long) (d==0&&origin!=null?origin.departure():DAY_START) + legMinutes + stay + hotelMinutes > DAY_END) {
                        tooFar++; index++; // 하루를 써도 못 가는 후보는 건너뛰고 뒤의 가까운 후보를 확인한다.
                        continue;
                    }
                    break; // 오늘만 시간이 부족하면 이 후보부터 다음 날 아침에 다시 시작한다.
                }
                boolean first = stops.isEmpty();
                if (previous != null) {
                    clock += legMinutes;
                    dayKm += legKm; dayMove += legMinutes;
                    if (legKm > 80) notes.add(previous.name + " → " + spot.name + " 구간은 약 " + Math.round(legKm) + "km로 이동이 길어요. 출발지를 바꿔보거나 이동 시간을 넉넉히 잡으세요.");
                    if (first) overnightUrl = legUrl(previous, spot, transit);
                    else legUrls.add(legUrl(previous, spot, transit));
                }
                double[] xy = board.project(spot.lat, spot.lng);
                String arrive = time(clock);
                clock += stay;
                stops.add(new RouteStop(globalOrder++, spot.placeId, spot.name, spot.address, spot.regionName, spot.themes, spot.lat, spot.lng,
                    xy[0], xy[1], arrive, time(clock), legKm, legMinutes, previous != null && first && d>0, legSource));
                previous = spot; index++;
            }
            if(stops.isEmpty()&&d==0&&!days.isEmpty()&&days.get(0).isTravelOnly())continue;
            if (stops.isEmpty()) break;
            totalKm += dayKm; totalMove += dayMove;
            // 이 날 밤 숙소: 다음 날이 있을 때만. 마지막 방문지 → 숙소 이동을 오늘에 더하고, 내일은 숙소에서 출발한다.
            RouteLodging lodging = null;
            Lodge lodge = lodges.get(d + 1);
            if (lodge != null && d < dayCount - 1 && index < order.size()) {
                Spot at = new Spot(-100 - (d + 1), lodge.name(), lodge.address(), "", "", List.of(), lodge.lat(), lodge.lng(), -1);
                Timing timing = timer.time(previous.lat, previous.lng, at.lat, at.lng, transit);
                double[] xy = board.project(at.lat, at.lng);
                lodging = new RouteLodging(d + 1, lodge.contentId(), lodge.name(), lodge.address(), lodge.tel(), at.lat, at.lng, xy[0], xy[1],
                    time(clock + timing.minutes()), timing.km(), timing.minutes(), timing.source(), legUrl(previous, at, transit));
                if (timing.km() > 30) notes.add((d + 1) + "일차 숙소(" + lodge.name() + ")가 마지막 방문지에서 약 " + Math.round(timing.km()) + "km 떨어져 있어요. 동선 근처 숙소도 살펴보세요.");
                if (limitHours && (long) clock + timing.minutes() > DAY_END) notes.add((d + 1) + "일차는 숙소 도착이 " + time(clock + timing.minutes()) + "로 18시를 넘어요. 체크인 시간을 확인하거나 마지막 방문지를 줄여보세요.");
                dayKm += timing.km(); dayMove += timing.minutes();
                totalKm += timing.km(); totalMove += timing.minutes();
                previous = at;
            }
            String dayUrl = transit || (morningFrom == null && stops.size() < 2 && lodging==null) ? null : dayUrl(morningFrom, stops,lodging);
            var day=new RouteDay(d + 1, stops, dayUrl, legUrls, COLORS[d % COLORS.length], dayKm, dayMove, overnightUrl).lodging(lodging).morningFrom(morningLodge);
            morningLodge = lodging == null ? null : lodging.getName();
            if(d==0&&origin!=null)day.departureFrom(origin.getDepartureText());days.add(day);
        }
        if(days.isEmpty())throw new ApiException(422,"출발지 이동시간을 포함하면 18시까지 방문할 수 있는 장소가 없어요. 더 일찍 출발하거나 가까운 여행지를 선택해주세요.");
        if(origin!=null){
            notes.add("출발지: "+origin.name()+" · "+origin.getDepartureText()+" 출발. 첫 관광지까지 이동시간을 포함했어요.");
            if(origin.returnHome()&&globalOrder>1){
                var visited=days.stream().flatMap(day->day.getStops().stream()).toList();var last=visited.get(visited.size()-1);
                Timing home=homeTiming(last.getLatitude(),last.getLongitude(),origin,transit);
                String[] end=last.getLeave().split(":");int arrival=Integer.parseInt(end[0])*60+Integer.parseInt(end[1])+home.minutes();
                if(days.size()<requestedDays){
                    arrival=DAY_START+home.minutes();int returnDay=days.size()+1;
                    days.add(new RouteDay(returnDay,List.of(),null,List.of(),COLORS[(returnDay-1)%COLORS.length],home.km(),home.minutes()).travelOnly(time(DAY_START),time(arrival),last.getName()+" 인근 → "+origin.name()+" · 귀가 이동일. 이동시간은 전체 합계에 포함돼요."));
                }
                notes.add("귀가: "+last.getName()+" → "+origin.name()+" · 이동 약 "+RouteDay.duration(home.minutes())+" · "+time(arrival)+" 도착 예상 ("+(origin.intercityMinutes()==null?"추정":"입력한 편도 시간과 동일하게 가정")+")."+(arrival>DAY_END?" 귀가가 18시를 넘으므로 일정을 줄이거나 조정해주세요.":""));
                totalKm+=home.km();totalMove+=home.minutes();
            }
        }
        if (tooFar > 0) notes.add("이동과 방문을 하루 안에 마치기 어려운 " + tooFar + "곳은 루트에서 뺐어요. 아래 추천지에서 출발지로 선택하면 그 주변으로 다시 짤 수 있어요.");
        if (index < order.size()) notes.add("18:00까지 마칠 수 있도록 " + (order.size() - index) + "곳은 루트에 넣지 않았어요.");
        if (days.size() < requestedDays) notes.add("일정에 넣을 수 있는 여행지가 적어 " + days.size() + "일만 배정했어요.");
        if (pool.size() < dayCount * perDay) notes.add("추천 여행지가 " + pool.size() + "곳이라 하루 일정이 여유 있게 짜였어요.");
        if(manual)notes.add("직접 정한 방문 순서를 유지했어요. 하루 시간 제한으로 배정하지 못한 장소는 제외 목록에 표시해요.");
        if (transit) notes.add("대중교통 시간은 평균 속도로 어림한 값이에요(장거리 직접 입력은 입력값 사용). 배차 간격에 따라 달라질 수 있어요.");
        if (limitHours) notes.add("하루 일정은 10:00~18:00 기준이에요. 식사·숙박과 운영 시간은 별도로 확인해 주세요.");

        Set<Long> used = new HashSet<>(); for (RouteDay day : days) for (RouteStop s : day.getStops()) used.add(s.getPlaceId());
        if(snapshot.has("routeFillMode")){
            if("AUTO_FILL".equals(text(snapshot,"routeFillMode",""))){
                Set<Long> added=new HashSet<>();for(JsonElement e:snapshot.getAsJsonArray("routeAddedIds"))added.add(e.getAsLong());
                List<String> names=pool.stream().filter(s->added.contains(s.placeId)&&used.contains(s.placeId)).map(Spot::name).toList();
                notes.add(names.isEmpty()?"자동 채우기: 일정에 추가할 수 있는 주변 관광지가 없어요. 선택한 여행지로 구성했어요.":"주변 관광지 자동 추가: "+String.join(", ",names));
                notes.add("자동 추가는 기본 동선에서 10km 이내 · 선택한 시·도 안의 관광지를 대상으로, 취향·추가 이동시간·하루 여유 시간을 고려해요. 우회시간은 추정값이며 실제 도로·환승·운영시간과 다를 수 있어요. 숙소는 아직 포함하지 않아요.");
            }else notes.add("선택한 여행지만으로 구성했어요. 다른 관광지는 추가하지 않았어요.");
            long omitted=selectedIds.stream().filter(i->!used.contains(i)).count();
            if(omitted>0)notes.add("기간·이동시간 제한으로 선택한 여행지 "+omitted+"곳이 제외됐어요. 기간을 늘리거나 선택 장소를 줄여주세요.");
        }
        List<TripRoute.Candidate> unused = pool.stream().filter(s -> !used.contains(s.placeId)).map(s -> new TripRoute.Candidate(s.placeId, s.name, s.regionName)).toList();
        String area = order.stream().map(Spot::provinceName).filter(s -> !s.isBlank()).findFirst().orElse("국내");
        String periodLabel = switch (period) { case "DAY_TRIP" -> "당일치기"; case "TWO_NIGHTS" -> "2박 3일"; case "LONG_TRIP" -> "3박 4일"; default -> "1박 2일"; };
        String styleLabel = switch (style) { case "BUSY" -> "빼곡하게"; case "RELAXED" -> "느긋하게"; default -> "균형 있게"; };
        String transportLabel = switch (transport) { case "CAR" -> "자차"; case "RENTAL" -> "렌터카"; case "ANY" -> "자동차 기준"; default -> "대중교통"; };
        return new TripRoute(area + " " + periodLabel + " 여행 루트", periodLabel, styleLabel, transportLabel, transit ? "traffic" : "car",
            days, unused, notes, totalKm, totalMove, globalOrder - 1, pool.size(), start.placeId);
    }

    /** 지도에서 루트가 보이도록 자른 viewBox [x, y, w, h]. 너무 가까운 곳끼리여도 최소 크기를 둔다. */
    public double[] viewBox(TripRoute route) {
        double x0 = Double.MAX_VALUE, y0 = Double.MAX_VALUE, x1 = -Double.MAX_VALUE, y1 = -Double.MAX_VALUE;
        for (RouteDay day : route.getDays()) for (RouteStop s : day.getStops()) {
            x0 = Math.min(x0, s.getX()); x1 = Math.max(x1, s.getX()); y0 = Math.min(y0, s.getY()); y1 = Math.max(y1, s.getY());
        }
        for(RouteDay day:route.getDays())if(day.getLodging()!=null){
            var hotel=day.getLodging();x0=Math.min(x0,hotel.getX());x1=Math.max(x1,hotel.getX());y0=Math.min(y0,hotel.getY());y1=Math.max(y1,hotel.getY());
        }
        double size = Math.max(Math.max(x1 - x0, y1 - y0), 60), pad = size * .28;
        double cx = (x0 + x1) / 2, cy = (y0 + y1) / 2, w = Math.max(x1 - x0, 60) + pad * 2, h = Math.max(y1 - y0, 60) + pad * 2;
        // 너무 길쭉하면 읽기 어려우니 가로:세로를 3:4 ~ 4:3 사이로 맞춘다.
        if (w / h > 4 / 3.0) h = w * 3 / 4; else if (h / w > 4 / 3.0) w = h * 3 / 4;
        return new double[]{round(cx - w / 2), round(cy - h / 2), round(w), round(h)};
    }

    /**
     * 지도에 이름표를 붙일 방문 순서 번호. 방문 순서대로 놓아 보다가 앞선 이름표와 겹치면 번호 핀만 남긴다.
     * unit은 화면 1px에 해당하는 지도 단위이며, 이름표는 핀 위 16px에 12px 글자로 그려진다.
     */
    public Set<Integer> labelled(TripRoute route, double unit) {
        Set<Integer> shown = new HashSet<>();
        List<double[]> boxes = new ArrayList<>();
        // 번호 핀(반지름 11px)도 가리면 안 되는 자리로 먼저 둔다. 자기 핀은 이름표 아래에 있어 겹치지 않는다.
        for (RouteDay day : route.getDays()) for (RouteStop s : day.getStops())
            boxes.add(new double[]{s.getX() - 11 * unit, s.getY() - 11 * unit, s.getX() + 11 * unit, s.getY() + 11 * unit});
        for (RouteDay day : route.getDays()) for (RouteStop s : day.getStops()) {
            double w = (s.getName().length() * 12 + 8) * unit, h = 14 * unit, cy = s.getY() - 20 * unit; // 아래 끝 -13px: 자기 핀(-11px)과 닿지 않는다
            double[] box = {s.getX() - w / 2, cy - h / 2, s.getX() + w / 2, cy + h / 2};
            if (boxes.stream().noneMatch(b -> b[0] < box[2] && box[0] < b[2] && b[1] < box[3] && box[1] < b[3])) { boxes.add(box); shown.add(s.getOrder()); }
        }
        return shown;
    }

    /** 세션에서 고른 숙소 (RouteLodgings가 snapshot.routeLodgings로 넣어 준다). 밤 번호 → 숙소. */
    record Lodge(String contentId, String name, String address, String tel, double lat, double lng) {}
    static Map<Integer, Lodge> lodges(JsonObject snapshot) {
        Map<Integer, Lodge> out = new HashMap<>();
        if (!snapshot.has("routeLodgings") || !snapshot.get("routeLodgings").isJsonObject()) return out;
        for (var entry : snapshot.getAsJsonObject("routeLodgings").entrySet()) {
            try {
                int night = Integer.parseInt(entry.getKey());
                JsonObject o = entry.getValue().getAsJsonObject();
                double lat = o.get("lat").getAsDouble(), lng = o.get("lng").getAsDouble();
                String name = text(o, "name", "").strip();
                if (night < 1 || night > 3 || name.isEmpty() || !NationalAreas.validCoordinates(lat, lng)) continue;
                out.put(night, new Lodge(text(o, "contentId", ""), name, text(o, "address", ""), text(o, "tel", ""), lat, lng));
            } catch (RuntimeException ignored) { }   // 잘못된 숙소 한 건 때문에 루트 전체를 막지 않는다
        }
        return out;
    }
    // ------------------------------------------------------------------ ordering

    static List<Spot> nearestNeighbour(List<Spot> spots, Spot start) {
        List<Spot> left = new ArrayList<>(spots), order = new ArrayList<>();
        left.remove(start); order.add(start);
        while (!left.isEmpty()) {
            Spot last = order.get(order.size() - 1);
            Spot next = Collections.min(left, Comparator.comparingDouble(s -> km(last, s)));
            left.remove(next); order.add(next);
        }
        return order;
    }
    /**
     * 출발지를 고정한 열린 경로 다듬기.
     * 2-opt: 두 구간을 바꿔 이었을 때 짧아지면 사이를 뒤집는다.
     * Or-opt: 한 곳을 빼서 다른 자리에 넣었을 때 짧아지면 옮긴다 (가까운 곳을 두고 되돌아오는 동선을 없앤다).
     */
    static List<Spot> improve(List<Spot> path) {
        List<Spot> p = new ArrayList<>(path);
        boolean better = true;
        for (int pass = 0; better && pass < 50; pass++) {
            better = false;
            for (int i = 1; i < p.size() - 1; i++) for (int k = i + 1; k < p.size(); k++) {
                double before = km(p.get(i - 1), p.get(i)) + (k + 1 < p.size() ? km(p.get(k), p.get(k + 1)) : 0);
                double after = km(p.get(i - 1), p.get(k)) + (k + 1 < p.size() ? km(p.get(i), p.get(k + 1)) : 0);
                if (after + 1e-9 < before) { Collections.reverse(p.subList(i, k + 1)); better = true; }
            }
            double current = length(p);
            for (int i = 1; i < p.size(); i++) for (int j = 1; j < p.size(); j++) {
                if (i == j) continue;
                List<Spot> moved = new ArrayList<>(p);
                moved.add(j, moved.remove(i));
                double length = length(moved);
                if (length + 1e-9 < current) { p = moved; current = length; better = true; }
            }
        }
        return p;
    }
    static double length(List<Spot> path) {
        double sum = 0; for (int i = 1; i < path.size(); i++) sum += km(path.get(i - 1), path.get(i)); return sum;
    }

    // ------------------------------------------------------------------ helpers

    static int travelMinutes(double roadKm, boolean transit) {
        double minutes = transit ? roadKm / 25 * 60 + 10 : roadKm / 45 * 60 + 5; // 대중교통 평균 25km/h + 대기, 자동차 45km/h + 주차
        return (int) Math.ceil(minutes / 5) * 5;
    }
    private static double km(Spot a, Spot b) { return TravelRules.distanceKm(a.lat, a.lng, b.lat, b.lng); }
    private static Timing homeTiming(double lat,double lng,RouteOrigin origin,boolean transit){
        Timing estimate=ESTIMATE.time(lat,lng,origin.lat(),origin.lng(),transit);
        return origin.intercityMinutes()==null?estimate:new Timing(estimate.km(),origin.intercityMinutes(),"직접 입력한 편도 시간");
    }
    private static String time(int minutes) { return (minutes>=1440?"+"+(minutes/1440)+"일 ":"")+String.format(Locale.ROOT, "%02d:%02d", (minutes / 60)%24, minutes % 60); }
    private static double round(double v) { return Math.round(v * 10) / 10.0; }
    private static String text(JsonObject o, String key, String fallback) {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : fallback;
    }
    private static String point(String name, double lat, double lng) {
        String clean = name.replaceAll("[,/]", " ").strip();
        return URLEncoder.encode(clean, StandardCharsets.UTF_8).replace("+", "%20") + String.format(Locale.ROOT, ",%.6f,%.6f", lat, lng);
    }
    private static String legUrl(Spot from, Spot to, boolean transit) {
        return "https://map.kakao.com/link/by/" + (transit ? "traffic" : "car") + "/" + point(from.name, from.lat, from.lng) + "/" + point(to.name, to.lat, to.lng);
    }
    /** Do not silently truncate a day when Kakao's seven-point link limit is exceeded. */
    private static String dayUrl(Spot morningFrom, List<RouteStop> stops,RouteLodging lodging) {
        StringBuilder url = new StringBuilder("https://map.kakao.com/link/by/car");
        if (morningFrom != null) url.append('/').append(point(morningFrom.name, morningFrom.lat, morningFrom.lng));
        if(stops.size()+(morningFrom==null?0:1)+(lodging==null?0:1)>7)return null;
        for (RouteStop s : stops) url.append('/').append(point(s.getName(), s.getLatitude(), s.getLongitude()));
        if(lodging!=null)url.append('/').append(point(lodging.getName(),lodging.getLatitude(),lodging.getLongitude()));
        return url.toString();
    }

    static List<Spot> spots(JsonObject snapshot) {
        List<Spot> out = new ArrayList<>();
        if (!snapshot.has("candidates") || !snapshot.get("candidates").isJsonArray()) return out;
        int rank = 0;
        for (JsonElement element : snapshot.getAsJsonArray("candidates")) {
            if (!element.isJsonObject()) continue;
            JsonObject c = element.getAsJsonObject();
            double lat = number(c, "latitude"), lng = number(c, "longitude");
            if (!NationalAreas.validCoordinates(lat, lng)) continue;
            List<String> themes = new ArrayList<>();
            if (c.has("themes") && c.get("themes").isJsonArray()) for (JsonElement t : c.getAsJsonArray("themes")) themes.add(TravelRules.LABELS.getOrDefault(t.getAsString(), t.getAsString()));
            out.add(new Spot(c.has("placeId") ? c.get("placeId").getAsLong() : rank + 1, text(c, "name", "여행지"), text(c, "address", ""),
                text(c, "regionName", ""), text(c, "provinceName", ""), themes, lat, lng, rank++));
        }
        return out;
    }
    private static double number(JsonObject o, String key) {
        try { return o.get(key).getAsDouble(); } catch (RuntimeException e) { return Double.NaN; }
    }
}
