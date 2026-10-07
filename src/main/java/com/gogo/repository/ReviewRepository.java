package com.gogo.repository;

import com.gogo.config.*;
import com.gogo.service.ReviewService;
import java.sql.*;
import java.util.*;

public final class ReviewRepository {
    private final TravelNoteRepository.Connections connections;
    public ReviewRepository(){this(Database::open);}
    public ReviewRepository(TravelNoteRepository.Connections connections){this.connections=connections;}
    public record Summary(long count,java.math.BigDecimal average,boolean reviewedByMe){}
    /** One aggregate query for all visible archive cards, not one query per card. */
    public Map<Long,Summary> summaries(Collection<Long> placeIds,long userId)throws SQLException{
        var ids=placeIds.stream().distinct().toList();var result=new HashMap<Long,Summary>();
        if(ids.isEmpty())return result;
        if(ids.size()>200)throw new IllegalArgumentException("Too many archive places");
        String placeholders=String.join(",",Collections.nCopies(ids.size(),"?"));
        try(var c=connections.open();var s=c.prepareStatement("SELECT r.PLACE_ID,COUNT(*),ROUND(AVG(r.RATING),1),MAX(CASE WHEN r.USER_ID=? THEN 1 ELSE 0 END) FROM PLACE_REVIEW r JOIN APP_USER u ON u.USER_ID=r.USER_ID WHERE u.IS_ACTIVE=1 AND r.PLACE_ID IN ("+placeholders+") GROUP BY r.PLACE_ID")){
            s.setLong(1,userId);for(int i=0;i<ids.size();i++)s.setLong(i+2,ids.get(i));
            try(var r=s.executeQuery()){while(r.next())result.put(r.getLong(1),new Summary(r.getLong(2),r.getBigDecimal(3),r.getBoolean(4)));}
        }
        return result;
    }
    private static final String VISIBLE=" FROM PLACE_REVIEW r JOIN APP_USER u ON u.USER_ID=r.USER_ID WHERE r.PLACE_ID=? AND u.IS_ACTIVE=1";
    private static void place(Connection c,long id)throws SQLException{
        try(var s=c.prepareStatement("SELECT PLACE_ID FROM TOURISM_PLACE WHERE PLACE_ID=? AND IS_ACTIVE=1")){s.setLong(1,id);try(var r=s.executeQuery()){if(!r.next())throw new ApiException(404,"여행지를 찾을 수 없어요.");}}
    }
    private static void activeUser(Connection c,long id)throws SQLException{
        try(var s=c.prepareStatement("SELECT IS_ACTIVE FROM APP_USER WHERE USER_ID=? FOR UPDATE")){s.setLong(1,id);try(var r=s.executeQuery()){if(!r.next()||!r.getBoolean(1))throw new ApiException(401,"로그인이 필요해요.");}}
    }
    private static Map<String,Object> row(ResultSet r,Long user)throws SQLException{
        var out=new LinkedHashMap<String,Object>();out.put("reviewId",r.getLong("REVIEW_ID"));out.put("nickname",r.getString("NICKNAME"));out.put("rating",r.getInt("RATING"));out.put("title",r.getString("TITLE"));out.put("content",r.getString("CONTENT"));out.put("updatedAt",r.getTimestamp("UPDATED_AT").toLocalDateTime().toString());out.put("mine",user!=null&&r.getLong("USER_ID")==user);return out;
    }
    private static void photos(Connection c,Map<String,Object> review)throws SQLException{
        var ids=new ArrayList<Long>();try(var s=c.prepareStatement("SELECT PHOTO_ID FROM PLACE_REVIEW_PHOTO WHERE REVIEW_ID=? ORDER BY PHOTO_ID")){s.setLong(1,(Long)review.get("reviewId"));try(var r=s.executeQuery()){while(r.next())ids.add(r.getLong(1));}}review.put("photoIds",ids);
    }
    public byte[] photo(long id)throws SQLException{
        try(var c=connections.open();var s=c.prepareStatement("SELECT p.IMAGE_DATA FROM PLACE_REVIEW_PHOTO p JOIN PLACE_REVIEW r ON r.REVIEW_ID=p.REVIEW_ID JOIN APP_USER u ON u.USER_ID=r.USER_ID JOIN TOURISM_PLACE t ON t.PLACE_ID=r.PLACE_ID WHERE p.PHOTO_ID=? AND u.IS_ACTIVE=1 AND t.IS_ACTIVE=1")){s.setLong(1,id);try(var r=s.executeQuery()){return r.next()?r.getBytes(1):null;}}
    }
    public Map<String,Object> list(long placeId,Long user,String sort,int page)throws SQLException{
        return list(placeId,user,sort,page,false);
    }
    private static void tip(Connection c,Map<String,Object> review)throws SQLException{
        long id=(Long)review.get("reviewId");Map<String,Object> tip=null;
        try(var s=c.prepareStatement("SELECT VISIT_DATE,TIP_CONTENT FROM PLACE_REVIEW_TIP WHERE REVIEW_ID=?")){s.setLong(1,id);try(var r=s.executeQuery()){if(r.next()){tip=new LinkedHashMap<>();tip.put("content",r.getString(2));tip.put("visitDate",r.getDate(1)==null?null:r.getDate(1).toString());}}}
        if(tip!=null){var tags=new ArrayList<String>();try(var s=c.prepareStatement("SELECT TAG_CODE FROM PLACE_REVIEW_TIP_TAG WHERE REVIEW_ID=? ORDER BY TAG_CODE")){s.setLong(1,id);try(var r=s.executeQuery()){while(r.next())tags.add(r.getString(1));}}tip.put("tags",tags);}
        review.put("tip",tip);
    }
    public Map<String,Object> list(long placeId,Long user,String sort,int page,boolean tipsOnly)throws SQLException{
        String order=ReviewService.order(sort);
        String visible=VISIBLE+(tipsOnly?" AND EXISTS(SELECT 1 FROM PLACE_REVIEW_TIP t WHERE t.REVIEW_ID=r.REVIEW_ID)":"");
        try(var c=connections.open()){
            place(c,placeId);long count;Object average;
            try(var s=c.prepareStatement("SELECT COUNT(*),ROUND(AVG(r.RATING),1)"+visible)){s.setLong(1,placeId);try(var r=s.executeQuery()){r.next();count=r.getLong(1);average=r.getObject(2);}}
            var items=new ArrayList<Map<String,Object>>();
            try(var s=c.prepareStatement("SELECT r.*,u.NICKNAME"+visible+" ORDER BY "+order+" LIMIT 6 OFFSET ?")){s.setLong(1,placeId);s.setInt(2,page*5);try(var r=s.executeQuery()){while(r.next())items.add(row(r,user));}}
            boolean more=items.size()>5;if(more)items.remove(5);
            for(var item:items){photos(c,item);tip(c,item);}
            Map<String,Object> mine=null;
            if(user!=null)try(var s=c.prepareStatement("SELECT r.*,u.NICKNAME"+VISIBLE+" AND r.USER_ID=?")){s.setLong(1,placeId);s.setLong(2,user);try(var r=s.executeQuery()){if(r.next())mine=row(r,user);}}
            if(mine!=null){photos(c,mine);tip(c,mine);}
            var out=new LinkedHashMap<String,Object>();out.put("count",count);out.put("average",average);out.put("items",items);out.put("mine",mine);out.put("hasMore",more);out.put("page",page);out.put("pageSize",5);out.put("totalPages",(count+4)/5);out.put("tipTags",com.gogo.service.ReviewService.TIP_TAGS);out.put("legacyTips",new TravelTipRepository(connections).legacyAtPlace(placeId));return out;
        }
    }
    public void save(long user,ReviewService.Draft draft)throws SQLException{
        save(user,draft,null,List.of());
    }
    public void save(long user,ReviewService.Draft draft,List<Long> keep,List<byte[]> uploads)throws SQLException{
        if(keep!=null&&(new HashSet<>(keep).size()!=keep.size()||keep.size()+uploads.size()>3))throw new ApiException(400,"사진은 최대 3장까지 첨부할 수 있어요.");
        try(var c=connections.open()){c.setAutoCommit(false);try{
            activeUser(c,user);place(c,draft.placeId());
            try(var s=c.prepareStatement("INSERT INTO PLACE_REVIEW(PLACE_ID,USER_ID,RATING,TITLE,CONTENT) VALUES(?,?,?,?,?) ON DUPLICATE KEY UPDATE RATING=VALUES(RATING),TITLE=VALUES(TITLE),CONTENT=VALUES(CONTENT),UPDATED_AT=CURRENT_TIMESTAMP")){s.setLong(1,draft.placeId());s.setLong(2,user);s.setInt(3,draft.rating());s.setString(4,draft.title());s.setString(5,draft.content());s.executeUpdate();}
            if(keep!=null){
                long reviewId;try(var s=c.prepareStatement("SELECT REVIEW_ID FROM PLACE_REVIEW WHERE PLACE_ID=? AND USER_ID=? FOR UPDATE")){s.setLong(1,draft.placeId());s.setLong(2,user);try(var r=s.executeQuery()){r.next();reviewId=r.getLong(1);}}
                var existing=new HashSet<Long>();try(var s=c.prepareStatement("SELECT PHOTO_ID FROM PLACE_REVIEW_PHOTO WHERE REVIEW_ID=?")){s.setLong(1,reviewId);try(var r=s.executeQuery()){while(r.next())existing.add(r.getLong(1));}}
                if(!existing.containsAll(keep))throw new ApiException(400,"본인 후기의 사진만 유지할 수 있어요.");
                try(var s=c.prepareStatement("DELETE FROM PLACE_REVIEW_PHOTO WHERE PHOTO_ID=? AND REVIEW_ID=?")){for(long photo:existing)if(!keep.contains(photo)){s.setLong(1,photo);s.setLong(2,reviewId);s.addBatch();}s.executeBatch();}
                try(var s=c.prepareStatement("INSERT INTO PLACE_REVIEW_PHOTO(REVIEW_ID,IMAGE_DATA) VALUES(?,?)")){for(byte[] image:uploads){s.setLong(1,reviewId);s.setBytes(2,image);s.addBatch();}s.executeBatch();}
            }
            if(draft.tipProvided()){
                long reviewId;try(var s=c.prepareStatement("SELECT REVIEW_ID FROM PLACE_REVIEW WHERE PLACE_ID=? AND USER_ID=? FOR UPDATE")){s.setLong(1,draft.placeId());s.setLong(2,user);try(var r=s.executeQuery()){r.next();reviewId=r.getLong(1);}}
                try(var s=c.prepareStatement("DELETE FROM PLACE_REVIEW_TIP WHERE REVIEW_ID=?")){s.setLong(1,reviewId);s.executeUpdate();}
                if(draft.tip()!=null){try(var s=c.prepareStatement("INSERT INTO PLACE_REVIEW_TIP(REVIEW_ID,VISIT_DATE,TIP_CONTENT) VALUES(?,?,?)")){s.setLong(1,reviewId);s.setObject(2,draft.tip().visitDate());s.setString(3,draft.tip().content());s.executeUpdate();}
                    try(var s=c.prepareStatement("INSERT INTO PLACE_REVIEW_TIP_TAG(REVIEW_ID,TAG_CODE) VALUES(?,?)")){for(String tag:draft.tip().tags()){s.setLong(1,reviewId);s.setString(2,tag);s.addBatch();}s.executeBatch();}
                }
            }
            c.commit();
        }catch(SQLException|RuntimeException e){c.rollback();throw e;}}
    }
    public void delete(long user,long placeId,long reviewId)throws SQLException{
        try(var c=connections.open()){c.setAutoCommit(false);try{
            activeUser(c,user);
            try(var s=c.prepareStatement("DELETE FROM PLACE_REVIEW WHERE REVIEW_ID=? AND PLACE_ID=? AND USER_ID=?")){s.setLong(1,reviewId);s.setLong(2,placeId);s.setLong(3,user);if(s.executeUpdate()!=1)throw new ApiException(404,"본인 후기를 찾을 수 없어요.");}c.commit();
        }catch(SQLException|RuntimeException e){c.rollback();throw e;}}
    }
    public void report(long user,long placeId,long reviewId,String reason)throws SQLException{
        try(var c=connections.open()){c.setAutoCommit(false);try{
            activeUser(c,user);
            try(var s=c.prepareStatement("SELECT r.USER_ID"+VISIBLE+" AND r.REVIEW_ID=? FOR UPDATE")){s.setLong(1,placeId);s.setLong(2,reviewId);try(var r=s.executeQuery()){if(!r.next())throw new ApiException(404,"후기를 찾을 수 없어요.");if(r.getLong(1)==user)throw new ApiException(400,"본인 후기는 신고할 수 없어요.");}}
            try(var s=c.prepareStatement("INSERT INTO PLACE_REVIEW_REPORT(REVIEW_ID,USER_ID,REASON) VALUES(?,?,?) ON DUPLICATE KEY UPDATE REASON=VALUES(REASON)")){s.setLong(1,reviewId);s.setLong(2,user);s.setString(3,reason);s.executeUpdate();}c.commit();
        }catch(SQLException|RuntimeException e){c.rollback();throw e;}}
    }
}
