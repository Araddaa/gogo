package com.gogo.repository;

import com.gogo.config.Database;
import com.gogo.service.TravelNoteService;
import com.gogo.service.ReviewService;
import java.sql.*;
import java.util.*;

/** A read-only combined feed. Legacy notes stay intact, without invented ratings. */
public final class TravelTipRepository {
    private final TravelNoteRepository.Connections connections;
    public TravelTipRepository(){this(Database::open);}
    public TravelTipRepository(TravelNoteRepository.Connections connections){this.connections=connections;}
    private static boolean table(Connection c,String name)throws SQLException{
        try(var tables=c.getMetaData().getTables(c.getCatalog(),null,name,new String[]{"TABLE"})){return tables.next();}
    }
    private static String sources(Connection c)throws SQLException{
        var sources=new ArrayList<String>();
        if(table(c,"TRAVEL_NOTE"))sources.add("SELECT 'NOTE' SOURCE,n.POST_ID ID,n.PLACE_ID,n.PLACE_NAME,n.REGION_NAME,n.TITLE,n.WARNING_CONTENT CONTEXT,n.SOLUTION_TIP TIP,n.VISIT_DATE,n.CREATED_AT,n.UPDATED_AT,u.NICKNAME,n.USER_ID,NULL RATING,(SELECT COUNT(*) FROM TRAVEL_NOTE_HELPFUL h JOIN APP_USER hu ON hu.USER_ID=h.USER_ID WHERE h.POST_ID=n.POST_ID AND hu.IS_ACTIVE=1) HELPFUL_COUNT FROM TRAVEL_NOTE n JOIN APP_USER u ON u.USER_ID=n.USER_ID JOIN TOURISM_PLACE p ON p.PLACE_ID=n.PLACE_ID WHERE n.IS_HIDDEN=0 AND u.IS_ACTIVE=1 AND p.IS_ACTIVE=1");
        if(table(c,"PLACE_REVIEW_TIP"))sources.add("SELECT 'REVIEW' SOURCE,r.REVIEW_ID ID,r.PLACE_ID,p.PLACE_NAME,g.REGION_NAME,r.TITLE,r.CONTENT CONTEXT,t.TIP_CONTENT TIP,t.VISIT_DATE,r.CREATED_AT,r.UPDATED_AT,u.NICKNAME,r.USER_ID,r.RATING,0 HELPFUL_COUNT FROM PLACE_REVIEW r JOIN PLACE_REVIEW_TIP t ON t.REVIEW_ID=r.REVIEW_ID JOIN APP_USER u ON u.USER_ID=r.USER_ID JOIN TOURISM_PLACE p ON p.PLACE_ID=r.PLACE_ID JOIN TOURISM_REGION g ON g.REGION_ID=p.REGION_ID WHERE u.IS_ACTIVE=1 AND p.IS_ACTIVE=1");
        return String.join(" UNION ALL ",sources);
    }
    private static String filters(TravelNoteService.Query q){
        return (q.q().isEmpty()?"":" AND (x.TITLE LIKE ? ESCAPE '!' OR x.PLACE_NAME LIKE ? ESCAPE '!' OR x.REGION_NAME LIKE ? ESCAPE '!' OR x.TIP LIKE ? ESCAPE '!')")
            +(q.tag().isEmpty()?"":" AND ((x.SOURCE='NOTE' AND EXISTS(SELECT 1 FROM TRAVEL_NOTE_POST_TAG nt WHERE nt.POST_ID=x.ID AND nt.TAG_CODE=?)) OR (x.SOURCE='REVIEW' AND EXISTS(SELECT 1 FROM PLACE_REVIEW_TIP_TAG rt WHERE rt.REVIEW_ID=x.ID AND rt.TAG_CODE=?)))");
    }
    private static int bind(PreparedStatement s,TravelNoteService.Query q)throws SQLException{
        int i=1;if(!q.q().isEmpty()){String like="%"+q.q().replace("!","!!").replace("%","!%").replace("_","!_")+"%";for(int j=0;j<4;j++)s.setString(i++,like);}
        if(!q.tag().isEmpty()){s.setString(i++,q.tag());s.setString(i++,q.tag());}return i;
    }
    private static void tags(Connection c,Map<String,Object> item)throws SQLException{
        String sql="REVIEW".equals(item.get("source"))?"SELECT TAG_CODE FROM PLACE_REVIEW_TIP_TAG WHERE REVIEW_ID=?":"SELECT TAG_CODE FROM TRAVEL_NOTE_POST_TAG WHERE POST_ID=?";
        var tags=new ArrayList<Map<String,String>>();try(var s=c.prepareStatement(sql)){s.setLong(1,(Long)item.get("postId"));try(var r=s.executeQuery()){while(r.next()){String code=r.getString(1);tags.add(Map.of("code",code,"label",ReviewService.TIP_TAGS.getOrDefault(code,code)));}}}item.put("tags",tags);
    }
    private static String imageUrl(String raw){
        if(raw==null||raw.length()>2048)return null;
        try{var uri=java.net.URI.create(raw.strip());String scheme=uri.getScheme();return uri.getHost()!=null&&uri.getUserInfo()==null&&("https".equalsIgnoreCase(scheme)||"http".equalsIgnoreCase(scheme))?uri.toASCIIString():null;}catch(IllegalArgumentException e){return null;}
    }
    /** Load only IDs/URLs for this page, never photo blobs or per-card queries. */
    private static void media(Connection c,List<Map<String,Object>> items)throws SQLException{
        if(items.isEmpty())return;
        var places=items.stream().map(item->(Long)item.get("placeId")).distinct().toList();String slots=String.join(",",Collections.nCopies(places.size(),"?"));var images=new HashMap<Long,String>();
        try(var s=c.prepareStatement("SELECT PLACE_ID,IMAGE_URL FROM TOURISM_PLACE WHERE PLACE_ID IN ("+slots+") AND IS_ACTIVE=1")){for(int i=0;i<places.size();i++)s.setLong(i+1,places.get(i));try(var r=s.executeQuery()){while(r.next()){String url=imageUrl(r.getString(2));if(url!=null)images.put(r.getLong(1),url);}}}
        var reviews=items.stream().filter(item->"REVIEW".equals(item.get("source"))).map(item->(Long)item.get("postId")).toList();var photos=new HashMap<Long,long[]>();
        if(!reviews.isEmpty()&&table(c,"PLACE_REVIEW_PHOTO")){String ids=String.join(",",Collections.nCopies(reviews.size(),"?"));try(var s=c.prepareStatement("SELECT REVIEW_ID,MIN(PHOTO_ID),COUNT(*) FROM PLACE_REVIEW_PHOTO WHERE REVIEW_ID IN ("+ids+") GROUP BY REVIEW_ID")){for(int i=0;i<reviews.size();i++)s.setLong(i+1,reviews.get(i));try(var r=s.executeQuery()){while(r.next())photos.put(r.getLong(1),new long[]{r.getLong(2),r.getLong(3)});}}}
        for(var item:items){var photo="REVIEW".equals(item.get("source"))?photos.get((Long)item.get("postId")):null;item.put("photoId",photo==null?null:photo[0]);item.put("photoCount",photo==null?0:photo[1]);item.put("placeImageUrl",images.get((Long)item.get("placeId")));}
    }
    public Map<String,Object> list(TravelNoteService.Query q,Long viewer)throws SQLException{
        try(var c=connections.open()){
            String source=sources(c);if(source.isEmpty())return Map.of("items",List.of(),"total",0L,"page",1,"pages",0,"emptyBoard",true);
            String from=" FROM ("+source+") x WHERE 1=1";long total;
            // Both legacy and new tables are present in a migrated installation.
            String filter=filters(q);
            if(!table(c,"TRAVEL_NOTE")&&!q.tag().isEmpty())filter=filter.replace("x.SOURCE='NOTE' AND EXISTS(SELECT 1 FROM TRAVEL_NOTE_POST_TAG nt WHERE nt.POST_ID=x.ID AND nt.TAG_CODE=?)","x.SOURCE='NOTE' AND ?='__none__'");
            if(!table(c,"PLACE_REVIEW_TIP")&&!q.tag().isEmpty())filter=filter.replace("x.SOURCE='REVIEW' AND EXISTS(SELECT 1 FROM PLACE_REVIEW_TIP_TAG rt WHERE rt.REVIEW_ID=x.ID AND rt.TAG_CODE=?)","x.SOURCE='REVIEW' AND ?='__none__'");
            try(var s=c.prepareStatement("SELECT COUNT(*)"+from+filter)){bind(s,q);try(var r=s.executeQuery()){r.next();total=r.getLong(1);}}
            int pages=(int)((total+9)/10),page=Math.min(q.page(),Math.max(1,pages));String order=switch(q.sort()){case "visited"->"x.VISIT_DATE DESC,x.UPDATED_AT DESC";case "helpful"->"x.HELPFUL_COUNT DESC,x.UPDATED_AT DESC";default->"x.UPDATED_AT DESC";};
            var items=new ArrayList<Map<String,Object>>();try(var s=c.prepareStatement("SELECT x.*"+from+filter+" ORDER BY "+order+",x.SOURCE,x.ID DESC LIMIT 10 OFFSET ?")){int i=bind(s,q);s.setInt(i,(page-1)*10);try(var r=s.executeQuery()){while(r.next()){var item=new LinkedHashMap<String,Object>();item.put("source",r.getString("SOURCE"));item.put("postId",r.getLong("ID"));item.put("placeId",r.getLong("PLACE_ID"));item.put("placeName",r.getString("PLACE_NAME"));item.put("regionName",r.getString("REGION_NAME"));item.put("title",r.getString("TITLE"));item.put("warning",r.getString("CONTEXT"));item.put("tip",r.getString("TIP"));item.put("visitDate",r.getDate("VISIT_DATE")==null?null:r.getDate("VISIT_DATE").toString());item.put("rating",r.getObject("RATING"));item.put("helpfulCount",r.getLong("HELPFUL_COUNT"));item.put("nickname",r.getString("NICKNAME"));item.put("mine",viewer!=null&&viewer==r.getLong("USER_ID"));items.add(item);}}}
            for(var item:items)tags(c,item);
            media(c,items);
            boolean emptyBoard=total==0;if(emptyBoard&&q.filtered())try(var s=c.prepareStatement("SELECT COUNT(*)"+from);var r=s.executeQuery()){r.next();emptyBoard=r.getLong(1)==0;}
            return Map.of("items",items,"total",total,"page",page,"pages",pages,"pageSize",10,"emptyBoard",emptyBoard);
        }
    }
    public List<Map<String,Object>> legacyAtPlace(long placeId)throws SQLException{
        try(var c=connections.open()){
            if(!table(c,"TRAVEL_NOTE"))return List.of();var items=new ArrayList<Map<String,Object>>();
            try(var s=c.prepareStatement("SELECT n.POST_ID,n.TITLE,n.WARNING_CONTENT,n.SOLUTION_TIP,u.NICKNAME FROM TRAVEL_NOTE n JOIN APP_USER u ON u.USER_ID=n.USER_ID WHERE n.PLACE_ID=? AND n.IS_HIDDEN=0 AND u.IS_ACTIVE=1 ORDER BY n.CREATED_AT DESC,n.POST_ID DESC LIMIT 5")){s.setLong(1,placeId);try(var r=s.executeQuery()){while(r.next())items.add(Map.of("postId",r.getLong(1),"title",r.getString(2),"context",r.getString(3),"tip",r.getString(4),"nickname",r.getString(5)));}}return items;
        }
    }
}
