package com.gogo.ai;

import com.gogo.config.*;
import com.gogo.repository.TravelNoteRepository;
import com.gogo.service.TravelNoteService;
import com.google.gson.JsonObject;
import jakarta.servlet.http.HttpSession;
import java.sql.SQLException;
import java.util.*;
import java.util.regex.Pattern;

/** Extractive, source-linked summaries. User posts are evidence, never model instructions. */
public final class MascotNoteSummary {
    public record Source(long postId,String title,String visitDate,String warning,String tip) {}
    public record Topic(String label,int count) {}
    public record Summary(long placeId,String placeName,String region,int sampledPosts,List<Topic> topics,List<Source> sources) {}
    public record PlaceOption(long placeId,String name,String region) {}
    private static final String PENDING="mascotNotePending",LAST="mascotNotePlace";
    private static final Pattern INTENT=Pattern.compile("주의사항|주의할|조심할|방문전|가기전|실패담|불편사항|주의노트.*(?:요약|정리)|(?:주차|계단|대기시간).*(?:후기|경험|글|요약)");
    private final TravelNoteRepository notes;
    public MascotNoteSummary(){this(new TravelNoteRepository());}
    public MascotNoteSummary(TravelNoteRepository notes){this.notes=notes;}
    private static String compact(String text){return text.replaceAll("\\s+","");}
    private static String region(Map<String,Object> place){return ((String)place.get("region")).replaceFirst("^(\\S+)\\s+\\1$","$1");}
    private static PlaceOption option(Map<String,Object> place){return new PlaceOption(((Number)place.get("placeId")).longValue(),(String)place.get("name"),region(place));}
    private static MascotSlmService.Reply reply(String text,String reason,Summary summary,List<PlaceOption> places){
        return new MascotSlmService.Reply(text,"RULES","none",reason,List.of(),"source-excerpts",summary,places);
    }
    public MascotSlmService.Reply answer(String message,JsonObject body,HttpSession session){
        String text=compact(message);boolean explicit="NOTE_SUMMARY".equals(Json.string(body,"action",""));
        // Accessibility wishes plus "요약" describe the user's trip, not stored
        // visitor reports. Explicit note requests and selected-place actions keep priority.
        if(!explicit&&text.matches(".*(?:조건|취향).*(?:정리|요약).*")&&!text.matches(".*(?:주의노트|주의사항|방문전|가기전|실패담|후기).*"))return null;
        if(!explicit&&text.matches(".*(?:주의사항|주의노트|요약).*(?:하지마|하지말|말고).*")){
            synchronized(session){session.removeAttribute(PENDING);session.removeAttribute(LAST);}return null;
        }
        boolean intent=explicit||INTENT.matcher(text).find();boolean pending;
        synchronized(session){pending=Boolean.TRUE.equals(session.getAttribute(PENDING));}
        if(!intent&&pending&&text.matches(".*(?:원문|출처|근거|최신|지금도|확실|안전|보장|믿어도|사실).*"))
            return reply("아직 장소를 선택하지 않아서 주의노트 원문을 조회하기 전이야. 먼저 장소를 골라 줘. 방문자의 글을 정리하더라도 최신 사실이나 안전을 보장하지는 않아.","NOTE_EVIDENCE_GUIDANCE",null,List.of());
        Object previous;synchronized(session){previous=session.getAttribute(LAST);}
        if(!intent&&previous instanceof Long id){
            if(text.matches(".*(?:원문|출처|근거|어느글|관련글).*")){
                try{return summarize(id,session);}catch(SQLException e){return reply("지금 주의노트 DB를 확인하지 못했어. 잠시 뒤 다시 물어봐 줘.","NOTE_DATABASE_UNAVAILABLE",null,List.of());}
                catch(TravelNoteService.ValidationException e){return reply("지금 확인할 수 없는 여행지야. 다른 장소를 선택해 줘.","NOTE_PLACE_NOT_FOUND",null,List.of());}
            }
            if(text.matches(".*(?:최신|지금도|확실|안전|보장|믿어도|사실).*"))return reply("방문자가 남긴 당시 경험을 정리한 것이고, 최신 사실이나 안전을 보장하는 답변은 아니야. 글이 없거나 오래됐다면 특히 현지 공식 안내를 확인해 줘.","NOTE_EVIDENCE_GUIDANCE",null,List.of());
        }
        // Do not let a previous summary request swallow an unrelated new conversation.
        boolean follow=pending&&text.matches("[가-힣a-zA-Z0-9%_()·-]{2,40}")&&!text.matches(".*(추천|고마|안녕|누구|날씨|예약|뭐|왜|취소|말고|싫|좋|해줘|알려).*" );
        if(!intent&&!follow){synchronized(session){session.removeAttribute(PENDING);session.removeAttribute(LAST);}return null;}
        if(!explicit&&text.matches(".*(?:작성|글쓰기|신고|수정|삭제|태그|도움됐|비밀번호).*"))return null;
        try{
            if(explicit){long id=Json.positiveId(body,"placeId");return summarize(id,session);}
            String query=message.replaceFirst("^\\s*감감(?:이|아)?[,!~ ]*","")
                .split("주의사항|주의할|조심할|방문\\s*전|가기\\s*전|실패담|불편\\s*사항|주의노트|주차|계단|대기시간",2)[0].strip()
                .replaceFirst("(?:에\\s*)?(?:가려고|갈건데|갈\\s*건데|가는데|갈때|갈\\s*때|방문할건데|방문할\\s*건데)[, ]*$","").strip()
                .replaceFirst("(?:에서|에는|에|의|은|는)[, ]*$","").strip();
            if(compact(query).matches("(?:그중한곳|그중한장소|방금추천한곳|방금추천한장소|아까추천한곳|아까추천한장소)"))query="추천한곳";
            if(Set.of("","여기","거기","그곳","이곳","여행","방문","방문하기","그럼","추천한곳","추천한 곳").contains(query)){
                Object last;Object recommended;
                synchronized(session){last=session.getAttribute(LAST);recommended=session.getAttribute("mascotLastPlaces");}
                // '추천한 곳' explicitly means the current recommendations, not an old summary.
                if(last instanceof Long id&&!query.contains("추천"))return summarize(id,session);
                if(recommended instanceof List<?> ids&&!ids.isEmpty()){
                    var options=new ArrayList<PlaceOption>();
                    for(Object id:ids)if(id instanceof Long value)options.add(option(notes.place(value)));
                    if(options.size()==1)return summarize(options.get(0).placeId(),session);
                    return choose(session,options);
                }
                return choose(session,List.of());
            }
            if(query.length()<2||query.length()>80)return choose(session,List.of());
            var found=notes.searchPlaces(query);
            final String lookup=query;
            var exact=found.stream().filter(p->compact((String)p.get("name")).equals(compact(lookup))).toList();
            if(exact.size()==1)return summarize(((Number)exact.get(0).get("placeId")).longValue(),session);
            if(exact.size()>1)return choose(session,exact.stream().limit(5).map(MascotNoteSummary::option).toList());
            if(found.isEmpty()){
                if(!intent){synchronized(session){session.removeAttribute(PENDING);}return null;}
                synchronized(session){session.setAttribute(PENDING,true);session.removeAttribute(LAST);}
                return reply("그 이름으로 등록된 여행지를 찾지 못했어. 정확한 장소명을 알려 줘. 없는 방문 경험을 만들어서 안내하지는 않을게.","NOTE_PLACE_NOT_FOUND",null,List.of());
            }
            return choose(session,found.stream().limit(5).map(MascotNoteSummary::option).toList());
        }catch(TravelNoteService.ValidationException e){return reply("지금 확인할 수 없는 여행지야. 다른 장소를 선택해 줘.","NOTE_PLACE_NOT_FOUND",null,List.of());}
        catch(SQLException e){return reply("지금 주의노트 DB를 확인하지 못했어. 잠시 뒤 다시 물어봐 줘.","NOTE_DATABASE_UNAVAILABLE",null,List.of());}
    }
    private MascotSlmService.Reply choose(HttpSession session,List<PlaceOption> options){
        synchronized(session){session.setAttribute(PENDING,true);session.removeAttribute(LAST);}
        return reply(options.isEmpty()?"어느 여행지의 방문 전 주의사항이 궁금해? 정확한 장소명을 알려 줘.":"어느 장소인지 먼저 골라 줘. 선택한 여행지에 연결된 공개 글만 확인할게.","NOTE_PLACE_REQUIRED",null,options);
    }
    @SuppressWarnings("unchecked")
    private MascotSlmService.Reply summarize(long id,HttpSession session)throws SQLException{
        var place=notes.place(id);var posts=notes.recentPublicForPlace(id);var sources=new ArrayList<Source>();var counts=new LinkedHashMap<String,Integer>();
        for(var post:posts){
            sources.add(new Source((Long)post.get("postId"),(String)post.get("title"),(String)post.get("visitDate"),excerpt((String)post.get("warning")),excerpt((String)post.get("tip"))));
            for(var tag:(List<Map<String,String>>)post.get("tags"))counts.merge(tag.get("label"),1,Integer::sum);
        }
        var topics=counts.entrySet().stream().sorted(Map.Entry.<String,Integer>comparingByValue().reversed().thenComparing(Map.Entry::getKey)).map(e->new Topic(e.getKey(),e.getValue())).toList();
        var summary=new Summary(id,(String)place.get("name"),region(place),posts.size(),topics,List.copyOf(sources));
        synchronized(session){session.setAttribute(LAST,id);session.removeAttribute(PENDING);}
        String text=posts.isEmpty()?"이 여행지에 연결된 공개 주의노트가 아직 없어. 불편이 없다는 뜻은 아니야. 방문 전 공식 안내도 확인해 줘."
            :"최근 방문 순으로 공개 글 "+posts.size()+"건을 추려 정리했어. 태그는 아래 글에서 언급된 횟수이고, 주의할 점과 해결 팁은 작성자의 원문 발췌야. 방문 당시의 경험이라 지금 상황과 다르거나 글끼리 내용이 다를 수 있어. 원문과 최신 공식 안내도 확인해 줘.";
        return reply(text,"VERIFIED_NOTE_SUMMARY",summary,List.of());
    }
    static String excerpt(String text){
        String clean=text.strip().replaceAll("\\s+"," ");
        int size=clean.codePointCount(0,clean.length());
        return size<=220?clean:clean.substring(0,clean.offsetByCodePoints(0,220))+"… (원문에서 계속)";
    }
}
