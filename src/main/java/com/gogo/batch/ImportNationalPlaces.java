package com.gogo.batch;

import com.gogo.config.Database;
import com.gogo.config.Json;
import com.gogo.service.NationalAreas;
import com.gogo.service.TravelRules;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.util.*;

/** Explicit, transactional nationwide import; existing places, tags and saved snapshots are preserved. */
public final class ImportNationalPlaces {
    record Entry(String sourceCode,String externalId,String provinceCode,String name,String address,
                 double latitude,double longitude,List<String> themes,String tagSource,String sourceDate) {}
    record Dataset(String datasetVersion,String sourceUrl,String tagMappingVersion,List<Entry> places) {}
    record Existing(String provinceCode,String name,double latitude,double longitude) {}
    static String normalizedName(String name) { return name.replaceAll("[\\s·ㆍ\\-()]","").replace("유원지",""); }
    public static void main(String[] args) throws Exception {
        Dataset data;
        try(var stream=ImportNationalPlaces.class.getResourceAsStream("/db/national-places.json")) {
            if(stream==null)throw new IllegalStateException("Missing nationwide dataset");
            data=Json.GSON.fromJson(new InputStreamReader(stream,StandardCharsets.UTF_8),Dataset.class);
        }
        Set<String> seen=new HashSet<>();
        for(var p:data.places()) {
            if(!NationalAreas.contains(p.provinceCode()) || !NationalAreas.validCoordinates(p.latitude(),p.longitude())
                || p.name().isBlank() || p.address().isBlank() || p.themes().isEmpty() || p.themes().size()>3
                || !TravelRules.THEMES.containsAll(p.themes()) || new HashSet<>(p.themes()).size()!=p.themes().size()
                || !Set.of("AUTO","MANUAL").contains(p.tagSource()) || !Set.of("DATA_GO_KR","VISIT_KOREA").contains(p.sourceCode())
                || !seen.add(p.sourceCode()+":"+p.externalId())) throw new IllegalArgumentException("Invalid nationwide entry: "+p.name());
            java.time.LocalDate.parse(p.sourceDate());
        }
        Database.initialize();
        try(var c=Database.open()) {
            c.setAutoCommit(false);
            try {
                Map<String,Long> regions=new HashMap<>(); Set<String> identities=new HashSet<>(); List<Existing> existing=new ArrayList<>();
                try(var s=c.prepareStatement("SELECT p.SOURCE_CODE,p.EXTERNAL_ID,p.PLACE_NAME,p.LATITUDE,p.LONGITUDE,r.KTO_LDONG_REGN_CD FROM TOURISM_PLACE p JOIN TOURISM_REGION r ON r.REGION_ID=p.REGION_ID");var r=s.executeQuery()) {
                    while(r.next()) {identities.add(r.getString(1)+":"+r.getString(2));existing.add(new Existing(NationalAreas.normalize(r.getString(6)),normalizedName(r.getString(3)),r.getDouble(4),r.getDouble(5)));}
                }
                int inserted=0,skipped=0;
                try(var regionInsert=c.prepareStatement("INSERT INTO TOURISM_REGION(KTO_LDONG_REGN_CD,KTO_LDONG_SIGNGU_CD,REGION_NAME,IS_SUPPORTED) VALUES(?,'000',?,1) ON DUPLICATE KEY UPDATE REGION_ID=LAST_INSERT_ID(REGION_ID)",Statement.RETURN_GENERATED_KEYS);
                    var placeInsert=c.prepareStatement("INSERT INTO TOURISM_PLACE(REGION_ID,SOURCE_CODE,EXTERNAL_ID,PLACE_NAME,ADDRESS,LATITUDE,LONGITUDE,TAG_STATUS,TAG_MAPPING_VERSION,SOURCE_UPDATED_AT,LAST_SYNCED_AT) VALUES(?,?,?,?,?,?,?,?,?,?,NOW())",Statement.RETURN_GENERATED_KEYS);
                    var tagInsert=c.prepareStatement("INSERT INTO PLACE_THEME(PLACE_ID,THEME_CODE,TAG_SOURCE) VALUES(?,?,?)")) {
                    for(var p:data.places()) {
                        String key=normalizedName(p.name());
                        boolean duplicate=identities.contains(p.sourceCode()+":"+p.externalId()) || existing.stream().anyMatch(e ->
                            e.provinceCode().equals(p.provinceCode()) && key.length()>=3 && e.name().length()>=3
                            && (e.name().equals(key)||e.name().startsWith(key)||key.startsWith(e.name()))
                            && TravelRules.distanceKm(e.latitude(),e.longitude(),p.latitude(),p.longitude())<.5);
                        if(duplicate){skipped++;continue;}
                        if(!regions.containsKey(p.provinceCode())) {
                            regionInsert.setString(1,p.provinceCode());regionInsert.setString(2,NationalAreas.name(p.provinceCode()));regionInsert.executeUpdate();
                            try(var r=regionInsert.getGeneratedKeys()){if(!r.next())throw new SQLException("Missing region key");regions.put(p.provinceCode(),r.getLong(1));}
                        }
                        placeInsert.setLong(1,regions.get(p.provinceCode()));placeInsert.setString(2,p.sourceCode());placeInsert.setString(3,p.externalId());placeInsert.setString(4,p.name());placeInsert.setString(5,p.address());placeInsert.setDouble(6,p.latitude());placeInsert.setDouble(7,p.longitude());placeInsert.setString(8,p.tagSource());placeInsert.setString(9,data.tagMappingVersion());placeInsert.setTimestamp(10,Timestamp.valueOf(java.time.LocalDate.parse(p.sourceDate()).atStartOfDay()));placeInsert.executeUpdate();
                        long id;try(var r=placeInsert.getGeneratedKeys()){if(!r.next())throw new SQLException("Missing place key");id=r.getLong(1);}
                        for(String theme:p.themes()){tagInsert.setLong(1,id);tagInsert.setString(2,theme);tagInsert.setString(3,p.tagSource());tagInsert.addBatch();}
                        existing.add(new Existing(p.provinceCode(),key,p.latitude(),p.longitude()));inserted++;
                    }
                    tagInsert.executeBatch();
                }
                c.commit();System.out.println("Nationwide places imported: "+inserted+", existing/duplicates skipped: "+skipped);
            } catch(Exception e){c.rollback();throw e;}
        }
    }
}