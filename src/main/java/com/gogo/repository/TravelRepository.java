package com.gogo.repository;

import com.gogo.config.Database;
import com.gogo.model.Place;
import com.gogo.service.NationalAreas;
import java.sql.*;
import java.util.*;

public final class TravelRepository {
    public record Region(long regionId, String name, String provinceCode, double latitude, double longitude, int placeCount) {}
    public record Province(String code, String name, double mapX, double mapY, int placeCount) {}

    /**
     * 관광공사 자료까지 3만 곳이 넘어 원격 DB에서 매번 읽으면 수 초가 걸린다. 서버 메모리에 두고, 10분이 지나면
     * 기존 목록을 계속 쓰면서 뒤에서 다시 읽는다. 서버가 켜질 때 미리 읽어 둔다 (PlaceCacheWarmup).
     */
    private static final long CACHE_MILLIS = 10 * 60 * 1000;
    private static final RefreshingCache<List<Place>> PLACES = new RefreshingCache<>("place-cache", () -> List.copyOf(load()), CACHE_MILLIS);

    public List<Place> places() throws SQLException { return PLACES.get(); }
    /** 적재 직후 바로 반영하고 싶을 때 (다음 요청에서 다시 읽는다). */
    public static void invalidate() { PLACES.invalidate(); }
    /** 서버 시작 때 장소 목록을 뒤에서 미리 읽는다. */
    public static void warmUp() { PLACES.warm(); }

    private static List<Place> load() throws SQLException {
        // p.* 대신 아래에서 읽는 컬럼만 받는다. 원격 DB에서는 받는 양이 곧 대기 시간이다.
        String sql = """
            SELECT p.PLACE_ID, p.REGION_ID, p.PLACE_NAME, p.ADDRESS, p.LATITUDE, p.LONGITUDE, p.SOURCE_CODE, p.EXTERNAL_ID,
                   p.TAG_MAPPING_VERSION, p.CONTENT_TYPE_ID, p.IMAGE_URL, p.IMAGE_COPYRIGHT_CODE,
                   r.REGION_NAME, r.KTO_LDONG_REGN_CD,
                   GROUP_CONCAT(t.THEME_CODE ORDER BY t.THEME_CODE) THEMES
            FROM TOURISM_PLACE p
            JOIN TOURISM_REGION r ON r.REGION_ID=p.REGION_ID
            JOIN PLACE_THEME t ON t.PLACE_ID=p.PLACE_ID
            WHERE p.IS_ACTIVE=1 AND r.IS_ACTIVE=1 AND r.IS_SUPPORTED=1
              AND p.TAG_STATUS IN ('AUTO','MANUAL')
              AND p.LATITUDE BETWEEN 33 AND 38.7 AND p.LONGITUDE BETWEEN 124.5 AND 132
            GROUP BY p.PLACE_ID, r.REGION_NAME, r.KTO_LDONG_REGN_CD
            HAVING COUNT(t.THEME_CODE) BETWEEN 1 AND 3
            ORDER BY p.PLACE_ID
            """;
        try (var c=Database.open(); var s=c.prepareStatement(sql); var r=s.executeQuery()) {
            List<Place> out=new ArrayList<>();
            while (r.next()) {
                String code=NationalAreas.normalize(r.getString("KTO_LDONG_REGN_CD"));
                if (!NationalAreas.contains(code)) continue;
                out.add(new Place(r.getLong("PLACE_ID"), r.getLong("REGION_ID"), r.getString("REGION_NAME"),
                    code, NationalAreas.name(code), r.getString("PLACE_NAME"), r.getString("ADDRESS"),
                    r.getDouble("LATITUDE"), r.getDouble("LONGITUDE"), r.getString("SOURCE_CODE"),
                    r.getString("EXTERNAL_ID"), r.getString("TAG_MAPPING_VERSION"), List.of(r.getString("THEMES").split(",")),
                    r.getString("CONTENT_TYPE_ID"), r.getString("IMAGE_URL"), r.getString("IMAGE_COPYRIGHT_CODE")));
            }
            return out;
        }
    }
    public List<Province> provinces(List<Place> places) {
        Map<String,Integer> counts=new HashMap<>();
        for (Place p : places) counts.merge(p.provinceCode(), 1, Integer::sum);
        return NationalAreas.ALL.stream().map(a -> new Province(a.code(),a.name(),a.mapX(),a.mapY(),counts.getOrDefault(a.code(),0)))
            .filter(a -> a.placeCount()>0).toList();
    }
    // 원격 DB는 연결(SSL)만 1~2초가 걸려, 같은 장소 목록에서 나온 지역 목록도 함께 캐시한다.
    private static volatile List<Place> regionsFor;
    private static volatile List<Region> regionsCached;

    public List<Region> regions(List<Place> places) throws SQLException {
        if (places == regionsFor && regionsCached != null) return regionsCached;
        Map<Long,Integer> counts=new HashMap<>();
        for (Place p : places) counts.merge(p.regionId(), 1, Integer::sum);
        try (var c=Database.open(); var s=c.prepareStatement("SELECT REGION_ID,REGION_NAME,KTO_LDONG_REGN_CD,CENTER_LAT,CENTER_LNG FROM TOURISM_REGION WHERE IS_ACTIVE=1 AND IS_SUPPORTED=1 ORDER BY REGION_ID"); var r=s.executeQuery()) {
            List<Region> out=new ArrayList<>();
            while(r.next()) {
                long id=r.getLong(1); int count=counts.getOrDefault(id,0);
                if(count>0) out.add(new Region(id,r.getString(2),NationalAreas.normalize(r.getString(3)),r.getDouble(4),r.getDouble(5),count));
            }
            regionsCached=List.copyOf(out); regionsFor=places;
            return regionsCached;
        }
    }
    public boolean containsPoint(double lat,double lng) throws SQLException {
        try(var c=Database.open();var s=c.prepareStatement("SELECT 1 FROM TOURISM_REGION WHERE IS_ACTIVE=1 AND IS_SUPPORTED=1 AND BOUNDARY_GEOM IS NOT NULL AND ST_Contains(BOUNDARY_GEOM,ST_GeomFromText(?,4326,'axis-order=long-lat')) LIMIT 1")) {
            s.setString(1,"POINT("+lng+" "+lat+")");try(var r=s.executeQuery()){return r.next();}
        }
    }
}
