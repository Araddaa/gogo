package com.gogo.ai;

import com.gogo.config.Json;
import com.gogo.model.Place;
import com.gogo.repository.TravelRepository;
import com.gogo.service.*;
import com.google.gson.*;
import jakarta.servlet.http.HttpSession;
import java.util.*;
import java.util.regex.Pattern;

/** Retrieves eligible DB candidates from SLM conditions; final choices and reasons come from the SLM. */
final class MascotPlaceRecommendations {
    interface Catalog { List<Place> places() throws Exception; }
    /** want: the verified conditions in Korean for the model; label/theme: the same request for server-written text;
     *  excludedLabels/areaNames: what a reason may not mention (excluded themes, other places' 시·군·구). */
    record Prepared(List<Place> candidates,JsonArray input,MascotSlmService.Reply problem,String want,String label,String theme,Set<String> excludedLabels,Set<String> areaNames,int maxSelections){}
    private final Catalog catalog;
    MascotPlaceRecommendations(){this(new TravelRepository()::places);}
    MascotPlaceRecommendations(Catalog catalog){this.catalog=catalog;}
    private static final Pattern DISTRICT=Pattern.compile("(?:^|\\s)([가-힣]{2,12}[시군구])(?=\\s|$)");
    private static final Pattern UNSUPPORTED_CLAIM=Pattern.compile("대표적인|대표적|맛있|맛을|맛있는|맛집|다양한\\s*(메뉴|음식)|인기\\s*(많|있|높|좋)|유명|저렴|조용한|조용해");
    private static String normalize(String name){return name.replaceAll("\\s+","").replaceFirst("(?:특별자치도|특별자치시|특별시|광역시|도)$","");}
    private static String text(JsonObject body,String key,int max){
        var value=body.get(key);if(value==null||!value.isJsonPrimitive()||!value.getAsJsonPrimitive().isString()||value.getAsString().length()>max)throw new IllegalArgumentException("Invalid SLM condition");
        String result=value.getAsString().strip();if(result.contains("<think>")||result.chars().anyMatch(c->c<32&&c!='\n'&&c!='\t')||result.toLowerCase(Locale.ROOT).matches("(?s).*(비밀번호|패스워드|password).*"))throw new IllegalArgumentException();return result;
    }
    private static Set<String> list(JsonObject body,String key,Set<String> allowed){
        var value=body.get(key);if(value==null||!value.isJsonArray()||value.getAsJsonArray().size()>17)throw new IllegalArgumentException();
        Set<String> out=new HashSet<>();
        for(JsonElement item:value.getAsJsonArray()){
            if(!item.isJsonPrimitive()||!item.getAsJsonPrimitive().isString()||item.getAsString().length()>40||item.getAsString().isBlank())throw new IllegalArgumentException();
            String s=item.getAsString();if(allowed!=null&&!allowed.contains(s))throw new IllegalArgumentException();out.add(s);
        }return out;
    }
    private static Set<Long> region(String name,Map<String,Set<Long>> aliases){
        String key=normalize(name);if(aliases.containsKey(key))return aliases.get(key);
        Set<Long> match=null;
        for(String part:aliases.keySet().stream().filter(s->s.length()>=2&&key.contains(s)).sorted(Comparator.comparingInt(String::length).reversed()).toList()){
            if(match==null)match=new HashSet<>(aliases.get(part));else match.retainAll(aliases.get(part));
        }
        return match==null?Set.of():match;
    }
    Prepared prepare(JsonObject plan,HttpSession session)throws Exception{return prepare(plan,session,"");}
    Prepared prepare(JsonObject plan,HttpSession session,String message)throws Exception{
        if(!text(plan,"action",12).equals("RECOMMEND"))throw new IllegalArgumentException();
        String area=text(plan,"region",40),theme=text(plan,"theme",10),kind=text(plan,"kind",12),query=text(plan,"query",50);
        // A copied sentence is not a menu or place name.
        if(query.length()>20||query.matches("(?s).*(추천|알려|해줘|[.?!]).*"))query="";
        if(!theme.isEmpty()&&!TravelRules.THEMES.contains(theme)||!Set.of("PLACE","RESTAURANT","CAFE").contains(kind))throw new IllegalArgumentException();
        if(kind.equals("RESTAURANT")&&!theme.equals("FOOD")||kind.equals("CAFE")&&!theme.equals("CAFE"))throw new IllegalArgumentException();
        Set<String> excludedThemes=list(plan,"excludedThemes",new HashSet<>(TravelRules.THEMES)),excludedAreas=list(plan,"excludedRegions",null);
        JsonObject condition;Map<String,Integer> preference=new HashMap<>();Set<Long> current=new HashSet<>();
        synchronized(session){
            Object stored=session.getAttribute("tripCondition");condition=stored instanceof JsonObject value?value.deepCopy():new JsonObject();
            Object weights=session.getAttribute("sessionPreference");if(weights instanceof Map<?,?> map)for(String key:TravelRules.THEMES)if(map.get(key) instanceof Number n)preference.put(key,n.intValue());
            Object previous=session.getAttribute("lastRecommendation");if(previous instanceof RecommendationService.Result result)result.candidates().forEach(p->current.add(p.placeId()));
        }
        List<Place> all=catalog.places();Index index=index(all);Map<String,Set<Long>> aliases=index.aliases();Set<String> areaNames=index.areaNames();
        Set<Long> scope=area.isEmpty()?null:region(area,aliases),excludedPlaces=new HashSet<>(),excludedRegions=new HashSet<>();Set<String> excludedProvinces=new HashSet<>();
        if(scope!=null&&scope.isEmpty())return problem("그 지역을 국내 여행지 DB에서 확인하지 못했어. 나는 국내 시·도와 시·군·구의 여행지만 추천할 수 있어. 국내 지역 이름을 다시 알려줘.","PLACE_REGION_CLARIFICATION");
        // The model drops names it cannot place ("감감시"); a named 시·군 that is not in the DB must not become a nationwide search.
        if(area.isEmpty()){
            var named=UNKNOWN_AREA.matcher(message);
            while(named.find()){
                String name=named.group(1);
                if(!COMMON_WORDS.contains(name)&&!name.matches("(?:한|두|세|네|다섯|여섯|일곱|여덟|아홉|열|열한|열두)시")&&region(name,aliases).isEmpty())
                    return problem("‘"+name+"’"+particle(name,"은","는")+" 국내 여행지 DB에서 확인하지 못했어. 나는 국내 시·도와 시·군·구의 여행지만 추천할 수 있으니 지역 이름을 다시 알려줘.","PLACE_REGION_CLARIFICATION");
            }
        }
        for(String excluded:excludedAreas)excludedPlaces.addAll(region(excluded,aliases));
        if(condition.has("excludedRegionIds"))for(JsonElement value:condition.getAsJsonArray("excludedRegionIds"))excludedRegions.add(value.getAsLong());
        if(condition.has("excludedProvinceCodes"))for(JsonElement value:condition.getAsJsonArray("excludedProvinceCodes"))excludedProvinces.add(value.getAsString());
        String selectedProvince=Json.string(condition,"provinceCode",""),selectedTheme=Json.string(condition,"theme","");
        boolean more=message.replaceAll("\\s+", "").matches(".*(다른곳|다른장소|새로운|새로|(?:추천한|알려준|나온).*(?:빼|제외|말고)).*");
        // "갈 만한 곳" contains 한곳 but asks for places in general, so 한곳 after 만 is not a count.
        boolean one=message.replaceAll("\\s+", "").matches(".*(중하나|(?<!만)한곳(?:만|을|골라|추천|알려)|하나(?:만|를)|1곳).*");
        boolean two=!one&&message.replaceAll("\\s+", "").matches(".*((?<!만)두곳|2곳|둘만|두개).*");
        // "그중 하나" picks from the previous list; "서울 박물관 한 곳만" is a new search that only limits the count.
        boolean fromLast=(one||two)&&message.replaceAll("\\s+", "").matches(".*(그중|이중|그곳들|거기서|중하나|중에|중한곳|중두곳|(?:아까|방금|앞에서|위에서|추천한|알려준|나온).*(?:하나|한곳|1곳|두곳|2곳|골라)).*");
        Set<Long> seenPlaces=new HashSet<>(),lastPlaces=new HashSet<>();
        synchronized(session){
            if(session.getAttribute("mascotSeenPlaces") instanceof List<?> values)for(Object id:values)if(id instanceof Long value)seenPlaces.add(value);
            if(session.getAttribute("mascotLastPlaces") instanceof List<?> values)for(Object id:values)if(id instanceof Long value)lastPlaces.add(value);
        }
        // A model may drop an unfamiliar menu entirely. Do not silently turn that request
        // into generic restaurants: only explicit general food requests may have no query.
        String foodRequest=message.replace(area,"").replaceFirst("^\\s*(?:에서|에|로|으로)\\s*","");
        boolean generalFood=foodRequest.matches("(?s).*(?:^|\\s)(?:음식점|식당|맛집|레스토랑|먹을\\s*곳|뭐\\s*먹으러)(?:\\s|[을를만좀추알찾골로은는갈]|$).*")
            // "전주에서 뭐 먹지?", "뭘 먹을까": 특정 메뉴가 아니라 먹을 곳 전반을 묻는 말이다.
            ||foodRequest.matches("(?s).*(?:뭐|뭘|무엇을)\\s*(?:먹지|먹을까|먹으면|먹어야).*");
        if(kind.equals("RESTAURANT")&&query.isEmpty()&&!message.isBlank()&&!more&&!one&&!generalFood)
            return problem("요청한 음식의 판매 여부를 확인할 메뉴 정보가 없어. 일반 음식점으로 바꾸어 추천하지 않고, 확인할 수 없다고 안내할게.","UNVERIFIED_FACT_GUIDANCE");
        if(!query.isEmpty()&&(kind.equals("RESTAURANT")||Set.of("초밥","비빔밥","국밥","막국수","삼겹살","파스타","피자","해산물","회").contains(query)))
            return problem("장소 DB에는 메뉴 판매 여부를 확인할 정보가 없어. "+query+"을 파는 식당으로 단정해 추천할 수는 없어. 일반 음식점으로 찾아볼까?","UNVERIFIED_FACT_GUIDANCE");
        var terms=Arrays.stream(query.split("[\\s,·]+" )).filter(s->!s.isBlank()).toList();
        List<Place> eligible=all.stream().filter(p->!excludedRegions.contains(p.regionId())&&!excludedPlaces.contains(p.placeId())&&!excludedProvinces.contains(p.provinceCode()))
            .filter(p->scope==null||scope.contains(p.placeId())).filter(p->selectedProvince.isEmpty()||selectedProvince.equals(p.provinceCode()))
            .filter(p->selectedTheme.isEmpty()||p.themes().contains(selectedTheme)).filter(p->theme.isEmpty()||p.themes().contains(theme))
            .filter(p->!more||!seenPlaces.contains(p.placeId())).filter(p->!fromLast||lastPlaces.isEmpty()||lastPlaces.contains(p.placeId()))
            .filter(p->terms.isEmpty()||terms.stream().allMatch(term->p.name().contains(term)))
            .filter(p->p.themes().stream().noneMatch(excludedThemes::contains)).filter(p->kind.equals("PLACE")||p.eatery()).toList();
        if(eligible.isEmpty())return problem("지금 조건에 맞는 장소를 DB에서 찾지 못했어. 요청한 지역이나 테마를 바꿀지 알려줘.","NO_MATCHING_PLACES");
        List<Place> ranked=new ArrayList<>(eligible);
        // Specific place types/names must match the catalog name; broad themes cannot prove them.
        ranked.sort(Comparator.<Place>comparingInt(p->terms.stream().anyMatch(term->p.name().contains(term)||Objects.toString(p.address(),"").contains(term))?0:1)
            .thenComparingInt(p->current.contains(p.placeId())?0:1)
            .thenComparingInt(p->kind.equals("PLACE")&&p.eatery()?1:0)
            .thenComparing(Comparator.comparingDouble((Place p)->TravelRules.preferenceScore(p.themes(),preference)).reversed()).thenComparingLong(Place::placeId));
        // Let the SLM compare regions when no single province is fixed, instead of inheriting DB ID order.
        Map<String,Deque<Place>> provinces=new LinkedHashMap<>();Set<String> seen=new HashSet<>();
        for(Place place:ranked)if(seen.add(place.provinceCode()+"/"+place.name()))provinces.computeIfAbsent(place.provinceCode(),key->new ArrayDeque<>()).add(place);
        List<Place> shortlist=new ArrayList<>();boolean available=true;
        while(shortlist.size()<8&&available){
            available=false;
            for(Deque<Place> group:provinces.values())if(!group.isEmpty()){
                shortlist.add(group.removeFirst());available=true;if(shortlist.size()==8)break;
            }
        }
        // Compact rows keep the selection prompt short: the district stands in for the street address, which the
        // model only ever restated ("…아중로 219에 있는 …") and which matching the request never needs.
        JsonArray candidates=new JsonArray();
        for(Place place:shortlist){
            var row=new JsonObject();row.addProperty("id",place.placeId());row.addProperty("name",place.name());row.addProperty("area",area(place));
            row.add("themes",Json.GSON.toJsonTree(place.themes().stream().map(TravelRules.LABELS::get).toList()));row.addProperty("restaurant",place.eatery());candidates.add(row);
        }
        // Exclusions are already applied to the candidates; naming them in want only made the model repeat them.
        // A detail such as 박물관 is matched against the place name, so say so plainly.
        String label=query.isEmpty()?label(area,theme,kind):(area.isEmpty()?"":area+"에서 ")+"이름에 ‘"+query+"’"+particle(query,"이","가")+" 들어간 곳",want=label;
        Set<String> excludedLabels=new HashSet<>();excludedThemes.forEach(code->excludedLabels.add(TravelRules.LABELS.get(code)));
        return new Prepared(List.copyOf(shortlist),candidates,null,want,label,theme,Set.copyOf(excludedLabels),areaNames,one?1:two?2:3);
    }
    /**
     * "불국사는 어디에 있어?"의 이름과 같은 DB 여행지 (최대 3곳). 이름이 같은 곳이 먼저이고, 없으면
     * "[백년가게] 월성 매운탕"·"경주 불국사"처럼 앞에 꾸밈말이나 지역명만 붙은 이름을 찾는다.
     */
    /** 위치 질문의 찾은 여행지. guessed=true면 이름이 정확히 맞지 않아 오타로 보고 비슷한 이름을 고른 것이다. */
    record Lookup(List<Place> places,boolean guessed,String area){}
    Lookup locate(String name)throws Exception{
        // 순서: 같은 이름 → 별칭 → 지역 이름 → 앞말·접미어만 다른 이름 → 오타
        // "강릉"은 "아르떼뮤지엄 강릉"보다 지역으로, "제주도"는 오타로 보고 "제부도"를 고르지 않는다.
        var found=named(name,false);
        if(!found.isEmpty())return new Lookup(found,false,null);
        String area=area(name);
        if(area!=null)return new Lookup(List.of(),false,area);
        found=named(name,true);
        if(!found.isEmpty())return new Lookup(found,false,null);
        return new Lookup(similar(name),true,null);
    }
    /** 지역(시·도, 시·군·구) 이름이면 주소 앞부분("제주특별자치도", "부산광역시 해운대구"), 아니면 null. */
    String area(String name)throws Exception{
        List<Place> all=catalog.places();Index index=index(all);
        String key=normalize(name);
        Set<Long> ids=index.aliases().get(key);
        if(ids==null&&key.matches(".+[시군구]$")&&key.length()>2)ids=index.aliases().get(key.substring(0,key.length()-1));
        if(ids==null||ids.isEmpty())return null;
        for(Place p:all){
            if(!ids.contains(p.placeId())||p.address()==null||p.address().isBlank())continue;
            String[] parts=p.address().strip().split("\\s+");
            boolean province=normalize(p.provinceName()).equals(key)||normalize(parts[0]).equals(key);
            return province||parts.length<2?parts[0]:parts[0]+" "+parts[1];
        }
        return null;
    }

    /**
     * 오타로 보고 비슷한 이름을 찾는다 ("불극사" → "경주 불국사 [유네스코 세계유산]", "남선타워" → 별칭 "남산타워").
     * 글자를 자모로 나눠 비교하고, 3글자 이름은 자모 1개, 4글자 이상은 2개까지 다른 것을 허용한다. 2글자 이하는 너무 넓어 찾지 않는다.
     * 앞에 붙은 지역명을 뺀 이름("경주 불국사" → "불국사")과도 비교하고, 가장 가까운 것들만 최대 3곳 돌려준다.
     */
    List<Place> similar(String name)throws Exception{
        String key=nameKey(name);int syllables=key.length();
        if(syllables<3)return List.of();
        int limit=syllables==3?1:2;String target=jamo(key);
        // 별칭의 오타: "남선타워" → "남산타워" → "남산서울타워"
        String bestAlias=null;int aliasDistance=limit+1;
        for(String alias:ALIASES.keySet()){
            if(Math.abs(alias.length()-syllables)>1)continue;
            int d=distance(target,jamo(alias),limit);
            if(d<aliasDistance){aliasDistance=d;bestAlias=alias;}
        }
        List<Place> all=catalog.places();
        if(bestAlias!=null){
            Set<String> targets=ALIASES.get(bestAlias);
            var aliased=all.stream().filter(p->targets.contains(p.name())).limit(3).toList();
            if(!aliased.isEmpty())return aliased;
        }
        int best=limit+1;List<Place> closest=new ArrayList<>();
        for(Place p:all){
            int d=limit+1;
            for(String form:forms(p.name())){
                if(Math.abs(form.length()-syllables)>1)continue;
                d=Math.min(d,distance(target,jamo(form),limit));
            }
            if(d<best){best=d;closest.clear();}
            if(d==best&&d<=limit)closest.add(p);
        }
        return closest.stream().sorted(Comparator.comparing((Place p)->p.eatery()).thenComparing(p->p.name().contains("(")).thenComparingInt(p->p.name().length()))
            .limit(3).toList();
    }
    /** 비교할 이름 형태: 전체("경주불국사"), 지역명 같은 앞 단어를 뺀 것("불국사"). */
    private static List<String> forms(String name){
        String core=name.replaceAll("\\[[^\\]]*\\]|\\([^)]*\\)","").strip();
        String full=nameKey(core);
        int space=core.indexOf(' ');
        return space>0?List.of(full,nameKey(core.substring(space+1))):List.of(full);
    }
    /** 한글 음절을 초성·중성·종성으로 나눈다. 한 글자 오타가 자모 1개 차이가 되도록. */
    static String jamo(String text){
        StringBuilder out=new StringBuilder(text.length()*3);
        for(char c:text.toCharArray()){
            if(c>='가'&&c<='힣'){int i=c-'가';out.append((char)(0x1100+i/588)).append((char)(0x1161+(i%588)/28));if(i%28!=0)out.append((char)(0x11A7+i%28));}
            else out.append(c);
        }
        return out.toString();
    }
    /** 편집 거리. limit을 넘으면 limit+1을 돌려 일찍 끝낸다. */
    static int distance(String a,String b,int limit){
        if(Math.abs(a.length()-b.length())>limit)return limit+1;
        int[] previous=new int[b.length()+1],current=new int[b.length()+1];
        for(int j=0;j<=b.length();j++)previous[j]=j;
        for(int i=1;i<=a.length();i++){
            current[0]=i;int rowMin=current[0];
            for(int j=1;j<=b.length();j++){
                current[j]=Math.min(Math.min(current[j-1]+1,previous[j]+1),previous[j-1]+(a.charAt(i-1)==b.charAt(j-1)?0:1));
                rowMin=Math.min(rowMin,current[j]);
            }
            if(rowMin>limit)return limit+1;
            int[] swap=previous;previous=current;current=swap;
        }
        return Math.min(previous[b.length()],limit+1);
    }

    List<Place> named(String name)throws Exception{return named(name,true);}
    /** loose=false면 같은 이름과 별칭만, true면 앞말·접미어만 다른 이름까지 찾는다. */
    List<Place> named(String name,boolean loose)throws Exception{
        String key=nameKey(name);if(key.length()<2)return List.of();
        String raw=name.replaceAll("\\s+","").toLowerCase(Locale.ROOT);
        List<Place> all=catalog.places();
        var exact=all.stream().filter(p->p.name().replaceAll("\\s+","").toLowerCase(Locale.ROOT).equals(raw)).limit(3).toList();
        if(!exact.isEmpty())return exact;
        // 별칭: "남산타워" → "남산서울타워" (place-aliases.tsv)
        Set<String> targets=ALIASES.getOrDefault(key,Set.of());
        if(!targets.isEmpty()){
            var aliased=all.stream().filter(p->targets.contains(p.name())).limit(3).toList();
            if(!aliased.isEmpty())return aliased;
        }
        if(!loose)return List.of();
        // "불국사" → "경주 불국사 [유네스코 세계유산]"과 "불국사(서울)"을 함께 보여 준다. "불국사밀면"처럼 뒤에 붙은 다른 이름은 제외.
        // "자갈치" → "자갈치시장", "경포해변" ↔ "경포해수욕장"처럼 흔한 접미어만 다른 이름도 찾는다.
        // 식당보다 관광지를, "(서울)"처럼 구분 표시가 붙은 이름보다 그렇지 않은 이름을 먼저 둔다.
        Set<String> variants=variants(key);
        return all.stream().filter(p->{String n=nameKey(p.name());return variants.stream().anyMatch(v->n.endsWith(v)&&n.length()-v.length()<=6);})
            .sorted(Comparator.comparing((Place p)->p.eatery()).thenComparing(p->p.name().contains("(")).thenComparingInt(p->p.name().length()))
            .limit(3).toList();
    }
    private static final List<String> SUFFIXES=List.of("해수욕장","해변","시장","공원","마을","폭포","관광지","유원지","국립공원","도립공원");
    /** 이름 그대로, 흔한 접미어를 붙인 것, 해수욕장↔해변을 바꾼 것. 두 글자 이름에는 접미어를 붙이지 않는다(너무 넓다). */
    static Set<String> variants(String key){
        Set<String> out=new LinkedHashSet<>();out.add(key);
        for(String[] pair:new String[][]{{"해수욕장","해변"},{"해변","해수욕장"}})
            if(key.endsWith(pair[0])&&key.length()>pair[0].length()+1)out.add(key.substring(0,key.length()-pair[0].length())+pair[1]);
        if(key.length()>=3&&SUFFIXES.stream().noneMatch(key::endsWith))for(String suffix:SUFFIXES)out.add(key+suffix);
        return out;
    }
    /** 별칭(nameKey) → DB 여행지 이름들. */
    static final Map<String,Set<String>> ALIASES=loadAliases();
    private static Map<String,Set<String>> loadAliases(){
        Map<String,Set<String>> out=new HashMap<>();
        try(var in=MascotPlaceRecommendations.class.getResourceAsStream("/place-aliases.tsv")){
            if(in==null)return Map.of();
            for(String line:new String(in.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8).split("\\R")){
                if(line.isBlank()||line.startsWith("#"))continue;
                String[] cols=line.split("\t");
                if(cols.length==2&&!cols[0].isBlank()&&!cols[1].isBlank())out.computeIfAbsent(nameKey(cols[0].strip()),k->new LinkedHashSet<>()).add(cols[1].strip());
            }
        }catch(java.io.IOException e){return Map.of();}
        return Map.copyOf(out);
    }
    static String nameKey(String name){
        return name.replaceAll("\\[[^\\]]*\\]|\\([^)]*\\)","").replaceAll("[\\s·ㆍ\\-]","").toLowerCase(Locale.ROOT);
    }

    /** Region aliases and area names of one catalog snapshot. */
    private record Index(List<Place> places,Map<String,Set<Long>> aliases,Set<String> areaNames){}
    private volatile Index index;
    /** The repository returns the same cached list until it reloads, so the index is rebuilt only for a new snapshot
     *  instead of running the address regex over every place on each question. */
    private Index index(List<Place> all){
        Index cached=index;if(cached!=null&&cached.places()==all)return cached;
        Map<String,Set<Long>> aliases=new HashMap<>();Set<String> areaNames=new HashSet<>();
        for(Place place:all){
            for(String name:List.of(place.regionName(),place.provinceName())){
                aliases.computeIfAbsent(normalize(name),k->new HashSet<>()).add(place.placeId());
                if(name.matches(".*[시군구]$")&&name.length()>2)aliases.computeIfAbsent(name.substring(0,name.length()-1),k->new HashSet<>()).add(place.placeId());
            }
            areaNames.add(place.provinceName());areaNames.add(place.regionName());
            if(place.address()!=null){var districts=DISTRICT.matcher(place.address());while(districts.find()){areaNames.add(districts.group(1));
                String district=districts.group(1);aliases.computeIfAbsent(district,k->new HashSet<>()).add(place.placeId());aliases.computeIfAbsent(district.substring(0,district.length()-1),k->new HashSet<>()).add(place.placeId());
            }}
        }
        var fullNames=Map.of("경기","경기","강원","강원","충청북","충북","충청남","충남","전라북","전북","전라남","전남","경상북","경북","경상남","경남");
        for(var alias:fullNames.entrySet()){
            Set<Long> ids=aliases.get(alias.getValue());if(ids!=null)aliases.computeIfAbsent(alias.getKey(),k->new HashSet<>()).addAll(ids);
            else if(aliases.containsKey(alias.getKey()))aliases.computeIfAbsent(alias.getValue(),k->new HashSet<>()).addAll(aliases.get(alias.getKey()));
        }
        aliases.replaceAll((name,ids)->Set.copyOf(ids));  // shared across requests: read-only
        Index built=new Index(all,Map.copyOf(aliases),Set.copyOf(areaNames));index=built;return built;
    }
    /** Province plus up to two verified 시·군·구 from the address, e.g. "부산 해운대구". */
    static String area(Place place){
        List<String> districts=new ArrayList<>();var matcher=DISTRICT.matcher(Objects.toString(place.address(),""));
        while(matcher.find()&&districts.size()<2){
            String district=matcher.group(1);  // skip the province itself, e.g. "부산광역시"
            if(!districts.contains(district)&&!district.startsWith(place.provinceName())&&!district.matches(".*(광역시|특별시|특별자치시)"))districts.add(district);
        }
        if(districts.isEmpty()&&!place.regionName().equals(place.provinceName()))districts.add(place.regionName());
        return (place.provinceName()+" "+String.join(" ",districts)).strip();
    }
    private static String label(String area,String theme,String kind){
        String region=area.isEmpty()?"":area+" ";
        return switch(kind){
            case "RESTAURANT"->region+"먹을 곳";
            case "CAFE"->region+"카페";
            default->region+(theme.isEmpty()?"가볼 곳":TravelRules.LABELS.get(theme)+" 여행지");
        };
    }
    MascotSlmService.Reply complete(Prepared prepared,JsonObject output,String version){return complete(prepared,output,version,"");}
    MascotSlmService.Reply complete(Prepared prepared,JsonObject output,String version,String message){
        return complete(prepared,output,version,message,null);
    }
    MascotSlmService.Reply complete(Prepared prepared,JsonObject output,String version,String message,JsonObject conversationState){
        if(!text(output,"generationMode",20).equals("MODEL")||!text(output,"modelVersion",100).equals(version))throw new IllegalArgumentException();
        JsonElement rows=output.get("selections");if(rows==null||!rows.isJsonArray()||rows.getAsJsonArray().isEmpty()||rows.getAsJsonArray().size()>3)throw new IllegalArgumentException();
        Set<Long> selected=new HashSet<>();List<MascotSlmService.PlaceSuggestion> suggestions=new ArrayList<>();List<String> notes=new ArrayList<>();
        for(JsonElement element:rows.getAsJsonArray()){
            if(!element.isJsonObject())throw new IllegalArgumentException();var row=element.getAsJsonObject();
            var value=row.get("id");if(value==null||!value.isJsonPrimitive()||!value.getAsJsonPrimitive().isNumber())throw new IllegalArgumentException();long id=value.getAsBigDecimal().longValueExact();
            if(!selected.add(id))throw new IllegalArgumentException();Place place=prepared.candidates().stream().filter(p->p.placeId()==id).findFirst().orElseThrow(IllegalArgumentException::new);
            String reason=text(row,"reason",100);if(reason.isBlank())throw new IllegalArgumentException();
            String source="MODEL";
            // A reason with an unverifiable claim ("유명한", prices), in the user's voice ("…추천해줘"), or naming the wrong
            // place is never shown. Only that reason is replaced, from verified DB fields, so one bad sentence does not
            // discard the model's three choices.
            if(MascotSlmService.unverifiedFact(reason)||reason.matches("(?s).*[0-9]+원.*")||UNSUPPORTED_CLAIM.matcher(reason).find()
                ||ACCESSIBILITY.matcher(reason.replaceAll("\\s+","")).find()
                ||MascotSlmService.recommendationSpeakerIssue(reason,message)||misstates(reason,place,prepared)){reason=checkedReason(place,prepared.theme(),prepared.label());source="CHECKED";}
            suggestions.add(new MascotSlmService.PlaceSuggestion(id,place.name(),place.provinceName(),place.regionName(),place.themes(),reason,source));
        }
        if(suggestions.size()>prepared.maxSelections())suggestions=new ArrayList<>(suggestions.subList(0,prepared.maxSelections()));
        // The introduction states only verified conditions; model introductions repeated the request or the prompt example.
        String reply=prepared.label()+particle(prepared.label(),"으로","로")+" "+COUNT.get(suggestions.size())+" 골라봤어!";
        // Stairs, wheelchairs and strollers are not in the place data: say so instead of implying the picks were checked.
        String accessibility=conversationState==null?"":Json.string(conversationState,"접근성","");
        if(!accessibility.isBlank()||ACCESSIBILITY.matcher(message.replaceAll("\\s+","")).find()){
            reply="계단이나 휠체어·유모차 이동이 가능한지는 장소 DB에 없어서 확인하지 못했어. 접근성을 확인하지 않은 일반 후보로 "+COUNT.get(suggestions.size())+" 골라봤으니, 방문 전 공식 안내로 꼭 확인해 줘.";
            notes.add("accessibility-unverified");
        }else if(INDOOR.matcher(message).find()){
            // Indoor/outdoor is not in the place data either.
            reply="실내인지 야외인지는 장소 DB에 없어서 확인하지 못했어. 확인하지 않은 일반 후보로 "+prepared.label()+particle(prepared.label(),"을","를")+" "+COUNT.get(suggestions.size())+" 골라봤으니, 방문 전 공식 안내로 꼭 확인해 줘.";
            notes.add("indoor-unverified");
        }
        if(conversationState!=null&&!Json.string(conversationState,"반려동물","").isBlank()){
            reply+=" 반려동물 동반 허용 여부는 DB에서 확인하지 못했으니, 방문 전 해당 장소의 공식 안내를 확인해 줘.";
            notes.add("pets-unverified");
        }
        if(suggestions.stream().anyMatch(s->s.reasonSource().equals("CHECKED")))notes.add("checked-reasons");
        return new MascotSlmService.Reply(reply,"MODEL",version,null,List.copyOf(suggestions),notes.isEmpty()?"none":String.join("+",notes));
    }
    private static final Pattern COMPLETE=Pattern.compile("(?:[.!?~]|[야어아해지네요다게래까죠봐와워자걸])$");
    /** A 시·군 name in the request, e.g. "감감시 여행지" or "행복군에서". */
    private static final Pattern UNKNOWN_AREA=Pattern.compile("(?:^|\\s)([가-힣]{1,6}[시군])(?=\\s|에서|에|의|로|으로|$)");
    private static final Set<String> COMMON_WORDS=Set.of("도시","다시","역시","동시","당시","잠시","즉시","항시","수시","임시","감시","전시","시시","해군","육군","공군","장군","아군","대도시","소도시","신도시","표시","무시","제시","명시","지시","게시","개시","암시","교시","평시","몇시","매시");
    private static final Pattern INDOOR=Pattern.compile("실내|비\\s*(?:오는|올\\s*때|와서|가\\s*오)|우천|야외\\s*말고");
    private static final Pattern ACCESSIBILITY=Pattern.compile("계단|휠체어|유모차|무장애|엘리베이터|경사로|거동|다리가불편|걷기(?:가)?(?:힘들|어려)");
    private static final Map<Integer,String> COUNT=Map.of(1,"한 곳",2,"두 곳",3,"세 곳");
    private static String checkedReason(Place place,String theme,String label){
        String topic=theme.isEmpty()?place.themes().stream().map(TravelRules.LABELS::get).filter(Objects::nonNull).findFirst().orElse("여행"):TravelRules.LABELS.get(theme);
        String fact=area(place)+"에 있는 "+topic+" 테마 "+(place.eatery()?"식당":"장소");
        return fact+particle(fact,"이라","라")+" "+label+"에 맞아.";
    }
    /** Korean particle by final consonant: 받침 → first form (ㄹ받침 takes 로 for 으로/로). */
    private static String particle(String word,String withFinal,String withoutFinal){
        char last=word.charAt(word.length()-1);
        if(last<0xAC00||last>0xD7A3)return withoutFinal;
        int jong=(last-0xAC00)%28;
        if(jong==0||withFinal.equals("으로")&&jong==8)return withoutFinal;
        return withFinal;
    }
    /** A reason that names another place's 시·군·구, an excluded theme, or an unfilled template slot. */
    private static boolean misstates(String reason,Place place,Prepared prepared){
        // An unfilled template slot, or a sentence cut off by the length limit.
        // Parentheses mean the candidate line was copied ("경주월드 (경북 경주시) 활동 장소에 딱이야.").
        if(reason.matches("(?s).*[\\[\\]<>()].*")||!COMPLETE.matcher(reason.strip()).find())return true;
        if(prepared.excludedLabels().stream().anyMatch(reason::contains))return true;
        // Another candidate's name inside this reason ("호남각: …태평집 음식…") mixes two places.
        if(prepared.candidates().stream().anyMatch(other->other.placeId()!=place.placeId()&&other.name().length()>=2&&reason.contains(other.name())&&!place.name().contains(other.name())))return true;
        String own=Objects.toString(place.address(),"")+" "+area(place)+" "+place.regionName()+" "+place.provinceName();
        return prepared.areaNames().stream().anyMatch(name->name.length()>=2&&reason.contains(name)&&!own.contains(name));
    }
    private static Prepared problem(String message,String reason){return new Prepared(List.of(),new JsonArray(),new MascotSlmService.Reply(message,"RULES","none",reason),"","","",Set.of(),Set.of(),3);}
}
