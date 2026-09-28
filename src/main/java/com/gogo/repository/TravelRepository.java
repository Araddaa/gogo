package com.gogo.repository;

import com.gogo.config.Database;
import com.gogo.model.Place;
import com.gogo.service.NationalAreas;
import java.sql.*;
import java.util.*;

public final class TravelRepository {
    public record Region(long regionId, String name, String provinceCode, double latitude, double longitude, int placeCount) {}
    public record Province(String code, String name, double mapX, double mapY, int placeCount) {}

    public List<Place> places() throws SQLException {
        String sql = """
            SELECT p.*, r.REGION_NAME, r.KTO_LDONG_REGN_CD,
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
                    r.getString("EXTERNAL_ID"), r.getString("TAG_MAPPING_VERSION"), List.of(r.getString("THEMES").split(","))));
            }
            return out;
        }
    }
    public List<Province> provinces(List<Place> places) {
        return NationalAreas.ALL.stream().map(a -> new Province(a.code(),a.name(),a.mapX(),a.mapY(),
            (int) places.stream().filter(p -> p.provinceCode().equals(a.code())).count()))
            .filter(a -> a.placeCount()>0).toList();
    }
    public List<Region> regions(List<Place> places) throws SQLException {
        try (var c=Database.open(); var s=c.prepareStatement("SELECT REGION_ID,REGION_NAME,KTO_LDONG_REGN_CD,CENTER_LAT,CENTER_LNG FROM TOURISM_REGION WHERE IS_ACTIVE=1 AND IS_SUPPORTED=1 ORDER BY REGION_ID"); var r=s.executeQuery()) {
            List<Region> out=new ArrayList<>();
            while(r.next()) {
                long id=r.getLong(1); int count=(int) places.stream().filter(p->p.regionId()==id).count();
                if(count>0) out.add(new Region(id,r.getString(2),NationalAreas.normalize(r.getString(3)),r.getDouble(4),r.getDouble(5),count));
            }
            return out;
        }
    }
    public boolean containsPoint(double lat,double lng) throws SQLException {
        try(var c=Database.open();var s=c.prepareStatement("SELECT 1 FROM TOURISM_REGION WHERE IS_ACTIVE=1 AND IS_SUPPORTED=1 AND BOUNDARY_GEOM IS NOT NULL AND ST_Contains(BOUNDARY_GEOM,ST_GeomFromText(?,4326,'axis-order=long-lat')) LIMIT 1")) {
            s.setString(1,"POINT("+lng+" "+lat+")");try(var r=s.executeQuery()){return r.next();}
        }
    }
}