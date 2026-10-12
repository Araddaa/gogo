package com.gogo.repository;

import com.gogo.config.*;
import com.gogo.service.TravelNoteService;
import com.gogo.service.TravelNoteService.Draft;
import com.gogo.service.TravelNoteService.Query;
import java.sql.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** JDBC DAO. Does not initialize or migrate the configured database. */
public final class TravelNoteRepository {
    @FunctionalInterface public interface Connections { Connection open() throws SQLException; }
    @FunctionalInterface public interface Catalog { List<com.gogo.model.Place> places() throws SQLException; }
    @FunctionalInterface private interface Work<T> { T run(Connection c) throws SQLException; }
    private final Connections connections;
    private final Clock clock;
    private final Catalog catalog;
    private static final DateTimeFormatter DISPLAY_TIME=DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final String VISIBLE=" FROM TRAVEL_NOTE n JOIN APP_USER u ON u.USER_ID=n.USER_ID WHERE n.IS_HIDDEN=0 AND u.IS_ACTIVE=1";
    private static final String HELP_COUNT="(SELECT COUNT(*) FROM TRAVEL_NOTE_HELPFUL h JOIN APP_USER hu ON hu.USER_ID=h.USER_ID WHERE h.POST_ID=n.POST_ID AND hu.IS_ACTIVE=1)";
    public TravelNoteRepository() { this(Database::open,Clock.system(TravelNoteService.ZONE),new TravelRepository()::places); }
    public TravelNoteRepository(Connections connections,Clock clock,Catalog catalog) {
        this.connections=connections;this.clock=clock.withZone(TravelNoteService.ZONE);this.catalog=catalog;
    }
    public Connections connections(){return connections;}
    private LocalDateTime now() { return LocalDateTime.now(clock); }

    private <T> T transaction(Work<T> work) throws SQLException {
        try(var c=connections.open()) {
            c.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);c.setAutoCommit(false);
            try { T result=work.run(c);c.commit();return result; }
            catch(SQLException|RuntimeException e) { c.rollback();throw e; }
        }
    }
    private static void actor(Connection c,long id,boolean admin) throws SQLException {
        try(var s=c.prepareStatement("SELECT USER_ROLE,IS_ACTIVE FROM APP_USER WHERE USER_ID=? FOR UPDATE")) {
            s.setLong(1,id);try(var r=s.executeQuery()) {
                if(!r.next()||!r.getBoolean("IS_ACTIVE"))throw new ApiException(401,"로그인 후 이용해 주세요.");
                if(admin&&!"ADMIN".equals(r.getString("USER_ROLE")))throw new ApiException(403,"관리자만 이용할 수 있어요.");
            }
        }
    }
    public boolean isAdmin(Long id) throws SQLException {
        if(id==null)return false;
        try(var c=connections.open();var s=c.prepareStatement("SELECT USER_ROLE FROM APP_USER WHERE USER_ID=? AND IS_ACTIVE=1")) {
            s.setLong(1,id);try(var r=s.executeQuery()) { return r.next()&&"ADMIN".equals(r.getString(1)); }
        }
    }
    private static long lockedPost(Connection c,long post,boolean includeHidden) throws SQLException {
        // Do not lock the author's user row after the post: writers always lock actor -> post.
        long author;
        try(var s=c.prepareStatement("SELECT USER_ID,IS_HIDDEN FROM TRAVEL_NOTE WHERE POST_ID=? FOR UPDATE")) {
            s.setLong(1,post);try(var r=s.executeQuery()) {
                if(!r.next()||(!includeHidden&&r.getBoolean("IS_HIDDEN")))throw new ApiException(404,"게시글을 찾을 수 없어요.");
                author=r.getLong("USER_ID");
            }
        }
        if(!includeHidden)try(var s=c.prepareStatement("SELECT IS_ACTIVE FROM APP_USER WHERE USER_ID=?")) {
            s.setLong(1,author);try(var r=s.executeQuery()) { if(!r.next()||!r.getBoolean(1))throw new ApiException(404,"게시글을 찾을 수 없어요."); }
        }
        return author;
    }
    private static void owner(Connection c,long post,long user) throws SQLException {
        if(lockedPost(c,post,false)!=user)throw new ApiException(403,"작성자만 수정하거나 삭제할 수 있어요.");
    }
    private static Map<String,Object> place(Connection c,long id) throws SQLException {
        try(var s=c.prepareStatement("SELECT p.PLACE_ID,p.PLACE_NAME,r.REGION_NAME,r.KTO_LDONG_REGN_CD FROM TOURISM_PLACE p JOIN TOURISM_REGION r ON r.REGION_ID=p.REGION_ID WHERE p.PLACE_ID=? AND p.IS_ACTIVE=1 AND r.IS_ACTIVE=1 AND r.IS_SUPPORTED=1")) {
            s.setLong(1,id);try(var r=s.executeQuery()) {
                if(!r.next())throw new TravelNoteService.ValidationException(Map.of("placeId","이 여행지는 더 이상 선택할 수 없어요. 다시 검색해 주세요."));
                String code=com.gogo.service.NationalAreas.normalize(r.getString("KTO_LDONG_REGN_CD"));
                if(!com.gogo.service.NationalAreas.contains(code))throw new TravelNoteService.ValidationException(Map.of("placeId","지원하는 여행지를 선택해 주세요."));
                String province=com.gogo.service.NationalAreas.name(code);
                return Map.of("placeId",r.getLong("PLACE_ID"),"name",r.getString("PLACE_NAME"),"region",province+" "+r.getString("REGION_NAME"));
            }
        }
    }
    public Map<String,Object> place(long id) throws SQLException { try(var c=connections.open()) { return place(c,id); } }
    /** Public evidence only; bounded by actual visit date, never by a model-provided SQL fragment. */
    public List<Map<String,Object>> recentPublicForPlace(long placeId) throws SQLException {
        try(var c=connections.open()) {
            var items=new ArrayList<Map<String,Object>>();
            try(var s=c.prepareStatement("SELECT n.*,u.NICKNAME,"+HELP_COUNT+" HELPFUL_COUNT"+VISIBLE
                    +" AND n.PLACE_ID=? AND n.VISIT_DATE<=? ORDER BY n.VISIT_DATE DESC,n.POST_ID DESC LIMIT 5")) {
                s.setLong(1,placeId);s.setObject(2,LocalDate.now(clock));
                try(var r=s.executeQuery()) { while(r.next())items.add(row(r,null)); }
            }
            tags(c,items);return items;
        }
    }
    public List<Map<String,Object>> searchPlaces(String query) throws SQLException {
        // Reuse the existing catalog and its search rules without invoking automatic schema initialization.
        com.gogo.service.RoutePlaceService.search(List.of(),query);
        return com.gogo.service.RoutePlaceService.search(catalog.places(),query).stream()
            .map(p->Map.<String,Object>of("placeId",p.placeId(),"name",p.name(),"region",p.provinceName()+" "+p.regionName())).toList();
    }
    private static String pattern(String q) { return "%"+q.replace("!","!!").replace("%","!%").replace("_","!_")+"%"; }
    private static String filters(Query q) {
        return (q.q().isEmpty()?"":" AND (n.TITLE LIKE ? ESCAPE '!' OR n.PLACE_NAME LIKE ? ESCAPE '!' OR n.REGION_NAME LIKE ? ESCAPE '!')")
            +(q.tag().isEmpty()?"":" AND EXISTS(SELECT 1 FROM TRAVEL_NOTE_POST_TAG nt WHERE nt.POST_ID=n.POST_ID AND nt.TAG_CODE=?)");
    }
    private static int bindFilters(PreparedStatement s,Query q,int i) throws SQLException {
        if(!q.q().isEmpty())for(int j=0;j<3;j++)s.setString(i++,pattern(q.q()));
        if(!q.tag().isEmpty())s.setString(i++,q.tag());return i;
    }
    private static long count(Connection c,String sql,Query q) throws SQLException {
        try(var s=c.prepareStatement(sql)) { bindFilters(s,q,1);try(var r=s.executeQuery()) { r.next();return r.getLong(1); } }
    }
    private static Map<String,Object> row(ResultSet r,Long viewer) throws SQLException {
        var item=new LinkedHashMap<String,Object>();
        item.put("postId",r.getLong("POST_ID"));item.put("placeId",r.getLong("PLACE_ID"));
        item.put("title",r.getString("TITLE"));item.put("placeName",r.getString("PLACE_NAME"));item.put("regionName",r.getString("REGION_NAME"));
        item.put("nickname",r.getString("NICKNAME"));item.put("visitDate",r.getDate("VISIT_DATE").toLocalDate().toString());
        item.put("createdAt",r.getTimestamp("CREATED_AT").toLocalDateTime().format(DISPLAY_TIME));
        item.put("updatedAt",r.getTimestamp("UPDATED_AT").toLocalDateTime().format(DISPLAY_TIME));
        item.put("warning",r.getString("WARNING_CONTENT"));item.put("tip",r.getString("SOLUTION_TIP"));
        item.put("hidden",r.getBoolean("IS_HIDDEN"));item.put("mine",viewer!=null&&r.getLong("USER_ID")==viewer);
        item.put("helpfulCount",r.getLong("HELPFUL_COUNT"));return item;
    }
    private static void tags(Connection c,List<Map<String,Object>> posts) throws SQLException {
        if(posts.isEmpty())return;
        var byId=new HashMap<Long,List<Map<String,String>>>();
        for(var post:posts) { var list=new ArrayList<Map<String,String>>();post.put("tags",list);byId.put((Long)post.get("postId"),list); }
        String slots=String.join(",",Collections.nCopies(posts.size(),"?"));
        try(var s=c.prepareStatement("SELECT pt.POST_ID,t.TAG_CODE,t.TAG_NAME FROM TRAVEL_NOTE_POST_TAG pt JOIN TRAVEL_NOTE_TAG t ON t.TAG_CODE=pt.TAG_CODE WHERE pt.POST_ID IN ("+slots+") ORDER BY t.TAG_CODE")) {
            for(int i=0;i<posts.size();i++)s.setLong(i+1,(Long)posts.get(i).get("postId"));
            try(var r=s.executeQuery()) { while(r.next())byId.get(r.getLong(1)).add(Map.of("code",r.getString(2),"label",r.getString(3))); }
        }
    }
    public Map<String,Object> list(Query query,Long viewer) throws SQLException {
        try(var c=connections.open()) {
            long total=count(c,"SELECT COUNT(*)"+VISIBLE+filters(query),query);
            int pages=(int)((total+TravelNoteService.PAGE_SIZE-1)/TravelNoteService.PAGE_SIZE);
            int page=Math.min(query.page(),Math.max(1,pages));var items=new ArrayList<Map<String,Object>>();
            String sql="SELECT n.*,u.NICKNAME,"+HELP_COUNT+" HELPFUL_COUNT"+VISIBLE+filters(query)+" ORDER BY "+TravelNoteService.order(query.sort())+" LIMIT ? OFFSET ?";
            try(var s=c.prepareStatement(sql)) {
                int i=bindFilters(s,query,1);s.setInt(i++,TravelNoteService.PAGE_SIZE);s.setInt(i,(page-1)*TravelNoteService.PAGE_SIZE);
                try(var r=s.executeQuery()) { while(r.next())items.add(row(r,viewer)); }
            }
            tags(c,items);
            boolean emptyBoard=total==0&&(!query.filtered()||count(c,"SELECT COUNT(*)"+VISIBLE,new Query("","","latest",1))==0);
            return Map.of("items",items,"total",total,"page",page,"pages",pages,"pageSize",TravelNoteService.PAGE_SIZE,"emptyBoard",emptyBoard);
        }
    }
    public Map<String,Object> detail(long post,Long viewer,boolean moderation) throws SQLException {
        try(var c=connections.open()) {
            if(moderation) { if(viewer==null)throw new ApiException(401,"로그인 후 이용해 주세요.");actor(c,viewer,true); }
            String from=moderation?" FROM TRAVEL_NOTE n JOIN APP_USER u ON u.USER_ID=n.USER_ID WHERE 1=1":VISIBLE;
            Map<String,Object> item;
            try(var s=c.prepareStatement("SELECT n.*,u.NICKNAME,"+HELP_COUNT+" HELPFUL_COUNT"+from+" AND n.POST_ID=?")) {
                s.setLong(1,post);try(var r=s.executeQuery()) { if(!r.next())throw new ApiException(404,"게시글을 찾을 수 없어요.");item=row(r,viewer); }
            }
            tags(c,List.of(item));boolean helped=false,reported=false;
            if(viewer!=null) {
                try(var s=c.prepareStatement("SELECT 1 FROM TRAVEL_NOTE_HELPFUL WHERE POST_ID=? AND USER_ID=?")) { s.setLong(1,post);s.setLong(2,viewer);try(var r=s.executeQuery()) { helped=r.next(); } }
                try(var s=c.prepareStatement("SELECT 1 FROM TRAVEL_NOTE_REPORT WHERE POST_ID=? AND USER_ID=?")) { s.setLong(1,post);s.setLong(2,viewer);try(var r=s.executeQuery()) { reported=r.next(); } }
            }
            item.put("helped",helped);item.put("reported",reported);return item;
        }
    }
    private static void saveTags(Connection c,long post,List<String> tags) throws SQLException {
        try(var s=c.prepareStatement("DELETE FROM TRAVEL_NOTE_POST_TAG WHERE POST_ID=?")) { s.setLong(1,post);s.executeUpdate(); }
        try(var s=c.prepareStatement("INSERT INTO TRAVEL_NOTE_POST_TAG(POST_ID,TAG_CODE) VALUES(?,?)")) {
            for(String tag:tags) { s.setLong(1,post);s.setString(2,tag);s.addBatch(); }s.executeBatch();
        }
    }
    private static void draft(PreparedStatement s,Draft d,Map<String,Object> place) throws SQLException {
        s.setLong(1,d.placeId());s.setString(2,(String)place.get("name"));s.setString(3,(String)place.get("region"));
        s.setString(4,d.title());s.setObject(5,d.visitDate());s.setString(6,d.warning());s.setString(7,d.tip());
    }
    public long create(long user,Draft d) throws SQLException {
        return transaction(c->{
            actor(c,user,false);var place=place(c,d.placeId());long id;var time=now();
            try(var s=c.prepareStatement("INSERT INTO TRAVEL_NOTE(PLACE_ID,PLACE_NAME,REGION_NAME,TITLE,VISIT_DATE,WARNING_CONTENT,SOLUTION_TIP,USER_ID,CREATED_AT,UPDATED_AT) VALUES(?,?,?,?,?,?,?,?,?,?)",Statement.RETURN_GENERATED_KEYS)) {
                draft(s,d,place);s.setLong(8,user);s.setObject(9,time);s.setObject(10,time);s.executeUpdate();
                try(var r=s.getGeneratedKeys()) { if(!r.next())throw new SQLException("Missing post key");id=r.getLong(1); }
            }
            saveTags(c,id,d.tags());return id;
        });
    }
    public void update(long user,long post,Draft d) throws SQLException {
        transaction(c->{actor(c,user,false);owner(c,post,user);var place=place(c,d.placeId());
            try(var s=c.prepareStatement("UPDATE TRAVEL_NOTE SET PLACE_ID=?,PLACE_NAME=?,REGION_NAME=?,TITLE=?,VISIT_DATE=?,WARNING_CONTENT=?,SOLUTION_TIP=?,UPDATED_AT=? WHERE POST_ID=? AND USER_ID=?")) {
                draft(s,d,place);s.setObject(8,now());s.setLong(9,post);s.setLong(10,user);s.executeUpdate();
            }
            saveTags(c,post,d.tags());return null;
        });
    }
    public void delete(long user,long post) throws SQLException {
        transaction(c->{actor(c,user,false);owner(c,post,user);
            try(var s=c.prepareStatement("DELETE FROM TRAVEL_NOTE WHERE POST_ID=? AND USER_ID=?")) { s.setLong(1,post);s.setLong(2,user);s.executeUpdate(); }return null;
        });
    }
    public Map<String,Object> helpful(long user,long post,boolean desired) throws SQLException {
        return transaction(c->{actor(c,user,false);lockedPost(c,post,false);boolean exists;
            try(var s=c.prepareStatement("SELECT 1 FROM TRAVEL_NOTE_HELPFUL WHERE POST_ID=? AND USER_ID=?")) { s.setLong(1,post);s.setLong(2,user);try(var r=s.executeQuery()) { exists=r.next(); } }
            if(desired&&!exists)try(var s=c.prepareStatement("INSERT INTO TRAVEL_NOTE_HELPFUL(POST_ID,USER_ID,CREATED_AT) VALUES(?,?,?)")) { s.setLong(1,post);s.setLong(2,user);s.setObject(3,now());s.executeUpdate(); }
            if(!desired&&exists)try(var s=c.prepareStatement("DELETE FROM TRAVEL_NOTE_HELPFUL WHERE POST_ID=? AND USER_ID=?")) { s.setLong(1,post);s.setLong(2,user);s.executeUpdate(); }
            long count;
            try(var s=c.prepareStatement("SELECT COUNT(*) FROM TRAVEL_NOTE_HELPFUL h JOIN APP_USER u ON u.USER_ID=h.USER_ID WHERE h.POST_ID=? AND u.IS_ACTIVE=1")) { s.setLong(1,post);try(var r=s.executeQuery()) { r.next();count=r.getLong(1); } }
            return Map.of("helped",desired,"helpfulCount",count);
        });
    }
    public boolean report(long user,long post,String reason,String detail) throws SQLException {
        return transaction(c->{actor(c,user,false);if(lockedPost(c,post,false)==user)throw new ApiException(400,"본인 글은 신고할 수 없어요.");
            try(var s=c.prepareStatement("SELECT 1 FROM TRAVEL_NOTE_REPORT WHERE POST_ID=? AND USER_ID=?")) { s.setLong(1,post);s.setLong(2,user);try(var r=s.executeQuery()) { if(r.next())return false; } }
            try(var s=c.prepareStatement("INSERT INTO TRAVEL_NOTE_REPORT(POST_ID,USER_ID,REASON_CODE,DETAIL,CREATED_AT) VALUES(?,?,?,?,?)")) {
                s.setLong(1,post);s.setLong(2,user);s.setString(3,reason);s.setString(4,detail);s.setObject(5,now());s.executeUpdate();
            }return true;
        });
    }
    public Map<String,Object> reports(long user,String status,int requestedPage) throws SQLException {
        if(requestedPage<1||requestedPage>100000)throw new ApiException(400,"페이지 번호를 확인해 주세요.");
        if(!Set.of("OPEN","RESOLVED","DISMISSED","ALL").contains(status))throw new ApiException(400,"신고 처리 상태를 확인해 주세요.");
        return transaction(c->{actor(c,user,true);String filter=status.equals("ALL")?"":" WHERE r.STATUS=?";long total;
            try(var s=c.prepareStatement("SELECT COUNT(*) FROM TRAVEL_NOTE_REPORT r"+filter)) {
                if(!status.equals("ALL"))s.setString(1,status);try(var r=s.executeQuery()) { r.next();total=r.getLong(1); }
            }
            int pages=(int)((total+9)/10),page=Math.min(requestedPage,Math.max(1,pages));var items=new ArrayList<Map<String,Object>>();
            String sql="SELECT r.*,n.TITLE,n.IS_HIDDEN,u.NICKNAME FROM TRAVEL_NOTE_REPORT r JOIN TRAVEL_NOTE n ON n.POST_ID=r.POST_ID JOIN APP_USER u ON u.USER_ID=r.USER_ID"+filter+" ORDER BY r.CREATED_AT DESC,r.REPORT_ID DESC LIMIT 10 OFFSET ?";
            try(var s=c.prepareStatement(sql)) {
                int i=1;if(!status.equals("ALL"))s.setString(i++,status);s.setInt(i,(page-1)*10);
                try(var r=s.executeQuery()) { while(r.next()) {
                    var item=new LinkedHashMap<String,Object>();item.put("reportId",r.getLong("REPORT_ID"));item.put("postId",r.getLong("POST_ID"));item.put("title",r.getString("TITLE"));item.put("nickname",r.getString("NICKNAME"));
                    item.put("reason",TravelNoteService.REPORT_REASONS.get(r.getString("REASON_CODE")));item.put("detail",r.getString("DETAIL"));item.put("status",r.getString("STATUS"));item.put("hidden",r.getBoolean("IS_HIDDEN"));
                    item.put("handlerNote",r.getString("HANDLER_NOTE"));item.put("createdAt",r.getTimestamp("CREATED_AT").toLocalDateTime().format(DISPLAY_TIME));
                    var handled=r.getTimestamp("HANDLED_AT");item.put("handledAt",handled==null?"":handled.toLocalDateTime().format(DISPLAY_TIME));items.add(item);
                } }
            }
            return Map.of("items",items,"total",total,"page",page,"pages",pages);
        });
    }
    public void moderate(long user,long post,String operation,Long report,String status,String note) throws SQLException {
        transaction(c->{actor(c,user,true);lockedPost(c,post,true);
            if(operation.equals("REPORT_STATUS"))try(var s=c.prepareStatement("UPDATE TRAVEL_NOTE_REPORT SET STATUS=?,HANDLED_BY=?,HANDLER_NOTE=?,HANDLED_AT=? WHERE REPORT_ID=? AND POST_ID=?")) {
                s.setString(1,status);s.setLong(2,user);s.setString(3,note);s.setObject(4,now());s.setLong(5,report);s.setLong(6,post);
                if(s.executeUpdate()!=1)throw new ApiException(404,"신고를 찾을 수 없어요.");
            } else try(var s=c.prepareStatement("UPDATE TRAVEL_NOTE SET IS_HIDDEN=?,MODERATED_BY=?,MODERATION_NOTE=?,MODERATED_AT=? WHERE POST_ID=?")) {
                s.setBoolean(1,operation.equals("HIDE"));s.setLong(2,user);s.setString(3,note);s.setObject(4,now());s.setLong(5,post);s.executeUpdate();
            }return null;
        });
    }
}
