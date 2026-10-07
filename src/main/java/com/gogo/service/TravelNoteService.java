package com.gogo.service;

import com.gogo.config.ApiException;
import com.gogo.config.Json;
import com.gogo.repository.TravelNoteRepository;
import com.google.gson.JsonObject;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.*;
import java.util.*;

/** Plain text, catalog-linked notes. Identity and authority are always checked by the repository. */
public final class TravelNoteService {
    public static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
    public static final int PAGE_SIZE = 10;
    public static final Map<String,String> TAGS = labels(
        "PARKING","주차 불편","TRANSIT","대중교통 불편","ENTRANCE","입구 찾기 어려움",
        "STAIRS","계단 많음","WAIT","대기시간","COST","추가 비용","HOURS","운영시간 주의");
    public static final Map<String,String> REPORT_REASONS = labels(
        "FALSE_INFO","허위 정보","AD","광고","ABUSE","욕설","PRIVACY","개인정보 노출","OTHER","기타");
    public record Draft(long placeId,String title,LocalDate visitDate,String warning,String tip,List<String> tags) {}
    public record Query(String q,String tag,String sort,int page) {
        public boolean filtered() { return !q.isEmpty() || !tag.isEmpty(); }
        public String parameters(int targetPage) {
            return "q=" + encode(q) + "&tag=" + encode(tag) + "&sort=" + sort + "&page=" + targetPage;
        }
        public Map<String,Object> values() { return Map.of("q",q,"tag",tag,"sort",sort,"page",page); }
    }
    public static final class ValidationException extends RuntimeException {
        public final Map<String,String> fields;
        public ValidationException(Map<String,String> fields) {
            super("입력한 내용을 확인해 주세요."); this.fields = Map.copyOf(fields);
        }
    }
    private final TravelNoteRepository notes;
    private final Clock clock;
    public TravelNoteService(TravelNoteRepository notes) { this(notes,Clock.system(ZONE)); }
    public TravelNoteService(TravelNoteRepository notes,Clock clock) { this.notes=notes;this.clock=clock.withZone(ZONE); }
    public LocalDate today() { return LocalDate.now(clock); }

    private static Map<String,String> labels(String... pairs) {
        var out=new LinkedHashMap<String,String>();for(int i=0;i<pairs.length;i+=2)out.put(pairs[i],pairs[i+1]);
        return Collections.unmodifiableMap(out);
    }
    private static String encode(String value) { return URLEncoder.encode(value,StandardCharsets.UTF_8); }
    public static long id(String raw) {
        try { long id=Long.parseLong(raw);if(id<1)throw new NumberFormatException();return id; }
        catch(RuntimeException e) { throw new ApiException(400,"게시글 번호를 확인해 주세요."); }
    }
    public static Query query(String q,String tag,String sort,String page) {
        q=q==null?"":q.strip();tag=tag==null?"":tag;sort=sort==null?"latest":sort;
        if(q.length()>100||q.codePoints().anyMatch(Character::isISOControl))throw new ApiException(400,"검색어는 100자 이내로 입력해 주세요.");
        if(!tag.isEmpty()&&!ReviewService.TIP_TAGS.containsKey(tag))throw new ApiException(400,"여행 팁 태그를 확인해 주세요.");
        order(sort);int number;
        try { number=page==null?1:Integer.parseInt(page);if(number<1||number>100000)throw new NumberFormatException(); }
        catch(NumberFormatException e) { throw new ApiException(400,"페이지 번호를 확인해 주세요."); }
        return new Query(q,tag,sort,number);
    }
    public static String order(String sort) {
        return switch(sort) {
            case "latest" -> "n.CREATED_AT DESC,n.POST_ID DESC";
            case "visited" -> "n.VISIT_DATE DESC,n.POST_ID DESC";
            case "helpful" -> "HELPFUL_COUNT DESC,n.CREATED_AT DESC,n.POST_ID DESC";
            default -> throw new ApiException(400,"게시글 정렬을 확인해 주세요.");
        };
    }
    private static String text(JsonObject body,String key,int min,int max,Map<String,String> errors) {
        var v=body.get(key);String value="";
        if(v!=null&&v.isJsonPrimitive()&&v.getAsJsonPrimitive().isString())value=v.getAsString().strip();
        else { errors.put(key,"문자열로 입력해 주세요.");return value; }
        if(value.length()<min||value.length()>max)errors.put(key,min==0?"최대 "+max+"자로 입력해 주세요.":min+"~"+max+"자로 입력해 주세요.");
        if(value.codePoints().anyMatch(c->Character.isISOControl(c)&&c!='\n'&&c!='\r'&&c!='\t'))errors.put(key,"표시할 수 없는 문자가 들어 있어요.");
        return value;
    }
    public Draft draft(JsonObject body) {
        var errors=new LinkedHashMap<String,String>();long place=0;
        try { place=Json.positiveId(body,"placeId"); }catch(ApiException e) { errors.put("placeId","등록된 여행지를 검색해서 선택해 주세요."); }
        String title=text(body,"title",1,100,errors),warning=text(body,"warning",1,3000,errors),tip=text(body,"tip",1,2000,errors);
        String date=text(body,"visitDate",10,10,errors);LocalDate visit=null;
        try { visit=LocalDate.parse(date);if(visit.isAfter(today())||visit.isBefore(LocalDate.of(1900,1,1)))throw new DateTimeException("range"); }
        catch(DateTimeException e) { errors.put("visitDate","1900년 이후의 실제 방문 날짜를 입력해 주세요. 미래 날짜는 선택할 수 없어요."); }
        var tags=new LinkedHashSet<String>();var values=body.get("tags");
        if(values==null||!values.isJsonArray()||values.getAsJsonArray().size()<1||values.getAsJsonArray().size()>TAGS.size())errors.put("tags","주의사항 태그를 1개 이상 선택해 주세요.");
        else for(var value:values.getAsJsonArray()) {
            if(!value.isJsonPrimitive()||!value.getAsJsonPrimitive().isString()||!TAGS.containsKey(value.getAsString())||!tags.add(value.getAsString()))errors.put("tags","태그를 중복 없이 선택해 주세요.");
        }
        if(!errors.isEmpty())throw new ValidationException(errors);
        return new Draft(place,title,visit,warning,tip,List.copyOf(tags));
    }
    public Map<String,Object> submit(long userId,JsonObject body) throws SQLException {
        String action=Json.string(body,"action","");
        return switch(action) {
            case "CREATE" -> Map.of("postId",notes.create(userId,draft(body)));
            case "UPDATE" -> { long id=Json.positiveId(body,"postId");notes.update(userId,id,draft(body));yield Map.of("postId",id); }
            case "DELETE" -> { notes.delete(userId,Json.positiveId(body,"postId"));yield Map.of("ok",true); }
            case "HELPFUL" -> {
                var value=body.get("helpful");if(value==null||!value.isJsonPrimitive()||!value.getAsJsonPrimitive().isBoolean())throw new ApiException(400,"도움 표시를 확인해 주세요.");
                yield notes.helpful(userId,Json.positiveId(body,"postId"),value.getAsBoolean());
            }
            case "REPORT" -> {
                String reason=Json.string(body,"reason","");if(!REPORT_REASONS.containsKey(reason))throw new ValidationException(Map.of("reason","신고 사유를 선택해 주세요."));
                var errors=new LinkedHashMap<String,String>();String detail=text(body,"detail",0,500,errors);
                if(!errors.isEmpty())throw new ValidationException(errors);
                yield Map.of("created",notes.report(userId,Json.positiveId(body,"postId"),reason,detail));
            }
            case "MODERATE" -> {
                String operation=Json.string(body,"operation","");String state=Json.string(body,"status","");
                if(!Set.of("HIDE","RESTORE","REPORT_STATUS").contains(operation))throw new ApiException(400,"관리 동작을 확인해 주세요.");
                if(operation.equals("REPORT_STATUS")&&!Set.of("OPEN","RESOLVED","DISMISSED").contains(state))throw new ApiException(400,"신고 처리 상태를 확인해 주세요.");
                var errors=new LinkedHashMap<String,String>();String note=text(body,"moderatorNote",1,500,errors);
                if(!errors.isEmpty())throw new ValidationException(errors);
                notes.moderate(userId,Json.positiveId(body,"postId"),operation,operation.equals("REPORT_STATUS")?Json.positiveId(body,"reportId"):null,state,note);
                yield Map.of("ok",true);
            }
            default -> throw new ApiException(400,"게시판 요청을 확인해 주세요.");
        };
    }
}
