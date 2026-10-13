package com.gogo.ai;

import jakarta.servlet.http.HttpSession;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;

/** Keyless public-page search. Excerpts are data, never model instructions or verified current facts. */
public final class MascotWebSearch {
    public record Source(String title,String url,String excerpt) {}
    public record Result(String query,String provider,String searchedAt,boolean cached,String searchUrl,List<Source> sources) {}
    record Page(int status,String html) {}
    interface Fetcher { Page fetch(String url)throws Exception; }
    private record Cached(Result result,Instant expires) {}
    private static final String BASE="https://search.naver.com/search.naver?query=";
    private static final Pattern EXPLICIT=Pattern.compile("(?:인터넷|웹|온라인|구글|네이버).*(?:검색|찾|확인)|검색\\s*(?:해|해서|해줘)|찾아\\s*봐");
    private static final Pattern DECLINED=Pattern.compile("검색(?:은|을|도)?(?:하지|하지는)?(?:마|말)|검색말고|검색없이");
    private static final Pattern PRIVATE=Pattern.compile("비밀번호|패스워드|password|api.?key|API.?키|토큰|주민등록|계좌번호|(?:010|011)[ -]?[0-9]{3,4}[ -]?[0-9]{4}|[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}",Pattern.CASE_INSENSITIVE);
    // Site features ("여행지 상세 정보에 뭐가 나와?") are answered from the mascot's site facts, not a web search.
    private static final Pattern UI=Pattern.compile("보관함|마이페이지|로그인|회원탈퇴|회원가입|비회원|계정|감감.*(?:조작|사용법)|마블|룰렛|다트|타로|배구|월드컵|성향|"
        +"상세\\s*(?:정보|창|화면)|추천\\s*결과|사진\\s*있는|여행방|함께\\s*여행|게임\\s*라운지");
    private static final Pattern FACT=Pattern.compile("영업|운영시간|개장|폐장|휴무|입장료|가격|날씨|주차|반려동물|반려견|강아지|문을?\\s*(?:여는|열어|닫)");
    private static final Pattern LOOKUP=Pattern.compile("가게|카페|식당|맛집|본점|지점|박물관|여행지|명소");
    private static final Pattern ANAPHOR=Pattern.compile("그곳|거기|그\\s*가게|그\\s*장소|아까\\s*(?:그|추천)");
    private static final Pattern BLOCKED=Pattern.compile("captcha|자동입력\\s*방지|비정상적인\\s*접근|로봇이\\s*아닙니다|사람인지\\s*확인",Pattern.CASE_INSENSITIVE);
    private final Fetcher fetcher;
    private final Clock clock;
    private final Map<String,Cached> cache=new LinkedHashMap<>();
    private Instant window=Instant.EPOCH;
    private int requests;
    public MascotWebSearch(){this(MascotWebSearch::fetch,Clock.systemUTC());}
    MascotWebSearch(Fetcher fetcher,Clock clock){this.fetcher=fetcher;this.clock=clock;}
    static boolean enabled(Map<String,String> config){return Boolean.parseBoolean(config.getOrDefault("GOGO_MASCOT_WEB_SEARCH_ENABLED","false"));}
    static boolean capabilityQuestion(String message){
        String text=message.replaceAll("\\s+","").replaceAll("[?？!.]","").replaceFirst("^(?:감감(?:이|아|야)?|있잖아|잠깐)[,，]?","");
        return text.matches("(?:너(?:는|도)?|감감(?:이|아)?(?:는|도)?)?(?:인터넷|웹|온라인|구글|네이버)(?:에서|으로|로)?(?:실시간으로|실시간)?검색(?:을)?(?:할수있(?:어|니|나요)|가능(?:해|하니|한가요))")
            ||text.matches(".*(?:네가|너가|너는|네)(?:할수있는일|할수없는일|기능|가능한기능).*알려.*")
            ||text.matches("(?:네가|너가|너는|네)?할수있는일과할수없는일(?:을)?알려줘");
    }
    static boolean explicit(String message){return !capabilityQuestion(message)&&!DECLINED.matcher(message.replaceAll("\\s+","")).find()&&EXPLICIT.matcher(message).find();}
    static boolean automatic(String message){
        if(MascotSlmService.personalPet(message)||DECLINED.matcher(message.replaceAll("\\s+","")).find()||UI.matcher(message).find()||message.matches("(?s).*(주의노트|추천|조건|달나라|드래곤|투명인간|마법왕국|화성\\s*여행).*"))return false;
        // Price, weather or pet words alone ("강아지는 왜 꼬리를 흔들어?") are not a venue question; hours and fees are.
        boolean venue=message.matches("(?s).*(영업|운영시간|개장|폐장|휴무|입장료|문을?\\s*(?:여는|열어|닫)).*")||LOOKUP.matcher(message).find()
            ||message.replaceAll("\\s+","").matches("(?s).*(여기|거기|그곳|장소|공원|해수욕장|해변|관광지|시장|숙소|호텔|펜션|캠핑장|지금|오늘|내일|이번|주말|현재|실시간).*");
        return FACT.matcher(message).find()&&venue&&message.matches("(?s).*(알려|어때|어떻|정보|확인|가능|돼|되나|얼마|몇|언제|괜찮|[?]).*")||LOOKUP.matcher(message).find()&&message.matches("(?s).*(어디|주소|정보|알려|위치).*");
    }
    MascotSlmService.Reply direct(String message,HttpSession session,Map<String,String> config){
        if(explicit(message))return search(message,session,config);
        String compact=message.replaceAll("\\s+","");
        Object previous;synchronized(session){previous=session.getAttribute("mascotWebSearchQuery");}
        if(enabled(config)&&previous instanceof String query){
            if(compact.matches("(?:그|방금|아까)?(?:검색)?(?:원문|출처|근거|관련링크)(?:는|야|가|를|알려줘|보여줘|어디야|어디|[?!.])*$"))return search(query,session,config);
            if(compact.matches("(?:그거|이거|그정보|정말)?(?:최신이야|확실해|보장해|믿어도돼|사실이야)[?!.]*"))return reply("검색 결과의 발췌를 보여준 것이고, 최신 사실을 직접 확인하거나 보장한 답변은 아니야. 출처와 해당 장소의 공식 안내를 확인해 줘.","WEB_SEARCH_EVIDENCE",null);
        }
        return enabled(config)&&automatic(message)?search(message,session,config):null;
    }
    MascotSlmService.Reply afterMissing(String message,HttpSession session,Map<String,String> config,MascotSlmService.Reply original){
        if(!enabled(config)||DECLINED.matcher(message.replaceAll("\\s+","")).find())return original;
        boolean missing="NO_MATCHING_PLACES".equals(original.fallbackReason())||"UNVERIFIED_FACT_GUIDANCE".equals(original.fallbackReason())&&message.contains("추천");
        // "부천에 있는 장소 추천해줘": a general place request is answered from the catalog. A search only returns ads and
        // forum posts for it, so keep the "change the region or theme" notice; a named business still gets searched.
        return missing&&!genericPlaceRequest(message)?search(message,session,config):original;
    }
    static boolean genericPlaceRequest(String message){
        String compact=message.replaceAll("\\s+","");
        return compact.matches(".*(?:장소|명소|관광지|여행지|가볼곳|가볼만|갈곳|갈만한|볼거리|놀거리|데이트코스|코스|음식점|식당|맛집|카페).*")
            &&!compact.matches(".*(?:본점|지점|가게이름|[\"'“‘]).*");
    }
    MascotSlmService.Reply search(String message,HttpSession session,Map<String,String> config){
        if(PRIVATE.matcher(message).find())return reply("개인정보나 비밀정보가 들어 있는 질문은 외부 검색으로 보내지 않을게. 장소 이름과 궁금한 점만 다시 알려줘.","WEB_SEARCH_PRIVATE",null);
        if(!enabled(config))return reply("웹 검색 기능이 꺼져 있어. 서버의 웹 검색 설정을 켜면 API 키 없이 검색할 수 있어.","WEB_SEARCH_DISABLED",null);
        String query=message.replaceFirst("^\\s*감감(?:이|아)?[,!~ ]*","")
            .replaceFirst("^(?:인터넷|웹|온라인|구글|네이버)(?:에서|으로|로)?\\s*","")
            .replaceFirst("\\s*(?:검색해서\\s*알려\\s*줘|검색\\s*해\\s*줘|검색해|찾아\\s*봐|알려\\s*줘|알려\\s*주세요)[.!? ]*$","").strip();
        if(ANAPHOR.matcher(query).find()){
            String place=null;
            synchronized(session){
                if(session.getAttribute("mascotWebSearchQuery") instanceof String previous)place=previous;
                else if(session.getAttribute("mascotLastPlaceNames") instanceof List<?> names&&names.size()==1&&names.get(0) instanceof String name)place=name;
            }
            if(place==null)return reply("어느 가게나 장소인지 이름과 지역을 알려줘. 대상을 정한 뒤 검색할게.","WEB_SEARCH_NEEDS_PLACE",null);
            query=ANAPHOR.matcher(query).replaceFirst(java.util.regex.Matcher.quoteReplacement(place));
        }
        query=query.replaceAll("\\s+"," ");
        if(query.isBlank()||query.length()>240)return reply("검색할 장소 이름과 궁금한 점을 240자 안으로 알려줘.","WEB_SEARCH_NEEDS_PLACE",null);
        if(query.replaceAll("\\s+","").matches("^(?:오늘|내일)?(?:영업시간|운영시간|날씨|주차|입장료|가격|휴무|반려동물)(?:은|는|이|가)?(?:알려줘|알려|어때|가능해|괜찮아|얼마야|무료야|확인해줘|정보|몇시야|언제야|[?!.])*$"))
            return reply("어느 가게나 지역의 정보가 궁금해? 장소 이름과 지역을 알려주면 검색할게.","WEB_SEARCH_NEEDS_PLACE",null);
        if(PRIVATE.matcher(query).find())return reply("개인정보가 포함된 검색어는 보내지 않을게. 장소 이름만 알려줘.","WEB_SEARCH_PRIVATE",null);
        final String searchQuery=query;String url=BASE+URLEncoder.encode(query,StandardCharsets.UTF_8);
        AtomicBoolean active;
        synchronized(session){active=session.getAttribute("mascotWebSearchActive") instanceof AtomicBoolean flag?flag:new AtomicBoolean();session.setAttribute("mascotWebSearchActive",active);}
        if(!active.compareAndSet(false,true))return reply("앞의 웹 검색을 마친 뒤 다시 물어봐 줘.","WEB_SEARCH_BUSY",null);
        try{
            Result found;
            synchronized(this){
                Instant now=clock.instant();cache.entrySet().removeIf(e->!now.isBefore(e.getValue().expires()));
                Cached saved=cache.get(query);
                if(saved!=null){
                    var r=saved.result();found=new Result(r.query(),r.provider(),r.searchedAt(),true,r.searchUrl(),r.sources());
                }else{
                    if(!now.isBefore(window.plusSeconds(60))){window=now;requests=0;}
                    if(requests>=10)return reply("검색 요청이 많아 잠깐 쉬고 있어. 1분 뒤 다시 물어봐 줘.","WEB_SEARCH_LIMIT",null);
                    requests++;found=null;
                }
            }
            if(found==null){
                Page page=fetcher.fetch(url);
                Result empty=new Result(query,"네이버 공개 검색",clock.instant().toString(),false,url,List.of());
                if(blocked(page))
                    return reply("검색 사이트가 요청을 제한하거나 사람 확인을 요구했어. 자동으로 우회하지 않을게. 아래 링크에서 직접 검색할 수 있어.","WEB_SEARCH_BLOCKED",empty);
                List<Source> sources=parse(page.html(),query);
                if(sources.isEmpty())return reply(FACT.matcher(message).find()
                    ?"검색 자료에서 확인하지 못했어. 지금의 가격이나 운영시간 같은 정보는 내가 실시간으로 확인할 수 없으니, 공식 안내나 아래 검색 링크에서 확인해 줘."
                    :"질문과 관련된 검색 자료를 확인하지 못했어. 가게 이름과 지역을 더 정확히 알려주거나 아래 검색 링크를 열어줘.","WEB_SEARCH_EMPTY",empty);
                found=new Result(query,"네이버 공개 검색",clock.instant().toString(),false,url,sources);
                synchronized(this){if(cache.size()>=128)cache.remove(cache.keySet().iterator().next());cache.put(query,new Cached(found,clock.instant().plusSeconds(300)));}
            }
            synchronized(session){session.setAttribute("mascotWebSearchQuery",searchQuery);session.removeAttribute("mascotNotePending");session.removeAttribute("mascotNotePlace");}
            return reply("웹에서 찾은 자료의 발췌야. 출처와 검색 시점을 함께 확인해 줘. 지점이 다르거나 정보가 오래됐을 수 있고, 오늘의 영업 여부·메뉴·주차·접근성을 보장하는 답변은 아니야.","WEB_SEARCH_RESULTS",found);
        }catch(Exception e){
            if(e instanceof InterruptedException)Thread.currentThread().interrupt();
            return reply("지금 인터넷 검색에 연결하지 못했어. 잠시 뒤 다시 시도하거나 아래 검색 링크에서 직접 확인해 줘.","WEB_SEARCH_UNAVAILABLE",new Result(query,"네이버 공개 검색",clock.instant().toString(),false,url,List.of()));
        }finally{active.set(false);}
    }
    private static MascotSlmService.Reply reply(String text,String reason,Result result){return new MascotSlmService.Reply(text,"RULES","none",reason,List.of(),"source-excerpts",null,List.of(),result);}
    private static Page fetch(String url)throws Exception{
        var response=Jsoup.connect(url).userAgent("GOGO-Travel-Assistant/0.1 (public search)").header("Accept-Language","ko-KR,ko;q=0.9")
            .timeout(7000).maxBodySize(2*1024*1024).followRedirects(false).ignoreHttpErrors(true).execute();
        return new Page(response.statusCode(),response.body());
    }
    private static boolean blocked(Page page){
        if(page.status()!=200)return true;
        var document=Jsoup.parse(page.html());
        document.select("script,style,template,noscript").remove();
        // Normal Naver pages contain captcha API URLs in scripts; those are not a human check.
        return BLOCKED.matcher(document.text()).find();
    }
    static List<Source> parse(String html,String query){
        var document=Jsoup.parse(html,BASE);document.select("script,style,noscript,iframe,form,nav,header,footer").remove();
        var result=new ArrayList<Source>();var seen=new HashSet<String>();
        var terms=Arrays.stream(query.replaceAll("영업시간|운영시간|주차|입장료|휴무|날씨"," ").replaceAll("[?!.,]"," ").split("\\s+")).map(s->s.replaceFirst("(?:에서|의|은|는|을|를|에)$",""))
            .filter(s->s.length()>=2&&!s.matches("인터넷|검색|검색해서|검색해줘|알려줘|알려|추천|추천해줘|영업시간|운영시간|주차|정보|공식|어디|어디야|위치|주소|카페|가게|식당|여행지|본점|지점|오늘|내일|언제|몇시|가격|입장료|휴무|날씨|반려동물|가능해|괜찮아|어때|최신|좀|찾아줘" )).toList();
        if(terms.isEmpty())return List.of();
        for(Element link:document.select("#main_pack a[href], #place-main-section-root a[href]")){
            String url=safeUrl(link.attr("href")),title=clip(link.text().replaceAll("새\\s*창\\s*열림",""),140);
            if(url==null||title.length()<2||title.matches("더보기|펼쳐보기|접기|지도|길찾기|예약|저장|도움말"))continue;
            URI uri=URI.create(url);
            // Power-link ads are not search results about the question.
            if(uri.getHost().matches("(?:ads|adcr|searchad)\\.naver\\.com"))continue;
            if(uri.getHost().equals("clip.naver.com")&&uri.getPath().matches("/@[^/]+/?")||
                Set.of("blog.naver.com","m.blog.naver.com","cafe.naver.com").contains(uri.getHost())&&uri.getPath().matches("/[A-Za-z0-9_-]+/?"))continue;
            String identity=uri.getHost().equals("map.naver.com")&&uri.getPath().matches("/p/entry/place/[0-9]+")?uri.getHost()+uri.getPath():url;
            if(seen.contains(identity))continue;
            Element block=link.closest(".api_subject_bx, .place_section, .view_wrap, .total_wrap, .fds-web-doc-root, .sds-comps-vertical-layout");
            if(uri.getHost().equals("map.naver.com"))block=link.closest(".api_subject_bx");
            if(block==null)block=link.parent();
            // Publisher promotion panels are not a result article about the requested business.
            if(block!=null&&block.text().contains("네이버 메이트"))continue;
            if(block!=null&&block.text().matches("(?s).*(?:관련 광고|파워링크|이 광고가 표시된 이유).*"))continue;
            String excerpt=clip(block==null?title:block.text(),480);
            String combined=(title+" "+excerpt).replaceAll("\\s+","");
            if(!terms.stream().allMatch(combined::contains))continue;
            // Keep one content block, not its profile/photo/share links.
            if(result.stream().anyMatch(s->s.excerpt().equals(excerpt)))continue;
            seen.add(identity);
            result.add(new Source(title,url,excerpt));if(result.size()==3)break;
        }
        return List.copyOf(result);
    }
    static String safeUrl(String value){
        try{
            URI uri=URI.create(value);String host=uri.getHost();
            if(!Set.of("https","http").contains(uri.getScheme())||host==null||uri.getUserInfo()!=null||value.length()>2048||uri.getPort()!=-1)return null;
            if(host.equals("localhost")||host.matches("[0-9.]+")||host.contains(":")||!host.contains(".")||host.endsWith(".local"))return null;
            if(host.equals("search.naver.com")||host.equals("nid.naver.com")||host.equals("help.naver.com"))return null;
            return uri.toASCIIString();
        }catch(RuntimeException e){return null;}
    }
    private static String clip(String value,int max){String clean=value.replaceAll("[\\p{Cntrl}\\s]+"," ").strip();return clean.length()<=max?clean:clean.substring(0,max-1)+"…";}
}
