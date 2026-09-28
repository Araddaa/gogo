package com.gogo.batch;

import com.gogo.config.Database;
import com.gogo.service.TravelRules;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.sql.*;

/** Explicit, repeatable initial import. Existing records and manual tags are never overwritten. */
public final class ImportCuratedPlaces {
    public static void main(String[] args)throws Exception{
        Database.initialize();
        try(var c=Database.open();var input=ImportCuratedPlaces.class.getResourceAsStream("/db/curated-places.tsv")){
            if(input==null)throw new IllegalStateException("Missing curated dataset");
            c.setAutoCommit(false);int inserted=0;
            try(var reader=new BufferedReader(new InputStreamReader(input,StandardCharsets.UTF_8))){
                for(String line;(line=reader.readLine())!=null;){
                    if(line.isBlank()||line.startsWith("#"))continue;
                    String[] v=line.split("\t");if(v.length!=8)throw new IllegalArgumentException("Invalid curated row");
                    try(var existing=c.prepareStatement("SELECT PLACE_ID FROM TOURISM_PLACE WHERE SOURCE_CODE='VISIT_BUSAN' AND EXTERNAL_ID=?")){existing.setString(1,v[0]);try(var r=existing.executeQuery()){if(r.next())continue;}}
                    double lat=Double.parseDouble(v[4]),lng=Double.parseDouble(v[5]);
                    if(lat<34.85||lat>35.45||lng<128.7||lng>129.4)throw new IllegalArgumentException("Place outside Busan bounds");
                    long region;
                    try(var s=c.prepareStatement("INSERT INTO TOURISM_REGION(KTO_LDONG_REGN_CD,KTO_LDONG_SIGNGU_CD,REGION_NAME,CENTER_LAT,CENTER_LNG,VWORLD_BOUNDARY_CODE,IS_SUPPORTED) VALUES('26',?,?,?,?,?,1) ON DUPLICATE KEY UPDATE REGION_ID=LAST_INSERT_ID(REGION_ID)",Statement.RETURN_GENERATED_KEYS)){
                        s.setString(1,v[2]);s.setString(2,v[1]);s.setDouble(3,lat);s.setDouble(4,lng);s.setString(5,"26"+v[2]);s.executeUpdate();try(var r=s.getGeneratedKeys()){r.next();region=r.getLong(1);}
                    }
                    long place;
                    try(var s=c.prepareStatement("INSERT INTO TOURISM_PLACE(REGION_ID,SOURCE_CODE,EXTERNAL_ID,PLACE_NAME,ADDRESS,LATITUDE,LONGITUDE,TAG_STATUS,TAG_MAPPING_VERSION,LAST_SYNCED_AT) VALUES(?,'VISIT_BUSAN',?,?,?,?,?,'MANUAL','TAG-V1',NOW())",Statement.RETURN_GENERATED_KEYS)){
                        s.setLong(1,region);s.setString(2,v[0]);s.setString(3,v[3]);s.setString(4,v[6]);s.setDouble(5,lat);s.setDouble(6,lng);s.executeUpdate();try(var r=s.getGeneratedKeys()){r.next();place=r.getLong(1);}
                    }
                    String[] themes=v[7].split(",");if(themes.length<1||themes.length>3)throw new IllegalArgumentException("Invalid theme count");
                    try(var s=c.prepareStatement("INSERT INTO PLACE_THEME(PLACE_ID,THEME_CODE,TAG_SOURCE) VALUES(?,?,'MANUAL')")){
                        for(String theme:themes){if(!TravelRules.THEMES.contains(theme))throw new IllegalArgumentException("Invalid theme");s.setLong(1,place);s.setString(2,theme);s.addBatch();}s.executeBatch();
                    }
                    inserted++;
                }
                c.commit();System.out.println("Curated places imported: "+inserted);
            }catch(Exception e){c.rollback();throw e;}
        }
    }
}
