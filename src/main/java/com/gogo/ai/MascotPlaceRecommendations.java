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
    record Prepared(List<Place> candidates,JsonArray input,MascotSlmService.Reply problem){}
    private final Catalog catalog;
    MascotPlaceRecommendations(){this(new TravelRepository()::places);}
    MascotPlaceRecommendations(Catalog catalog){this.catalog=catalog;}
    private static final Pattern DISTRICT=Pattern.compile("(?:^|\\s)([가-힣]{2,12}[시군구])(?=\\s|$)");
    private static final Pattern UNSUPPORTED_CLAIM=Pattern.compile("대표적인|대표적|맛있|맛을|맛있는|다양한\\s*(메뉴|음식)|인기\\s*(많|있|높|좋)|유명|저렴|조용한|조용해");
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
    Prepared prepare(JsonObject plan,HttpSession session)throws Exception{
        if(!text(plan,"action",12).equals("RECOMMEND"))throw new IllegalArgumentException();
        String area=text(plan,"region",40),theme=text(plan,"theme",10),kind=text(plan,"kind",12),query=text(plan,"query",50);
        if(!theme.isEmpty()&&!TravelRules.THEMES.contains(theme)||!Set.of("PLACE","RESTAURANT","CAFE").contains(kind))throw new IllegalArgumentException();
        if(kind.equals("RESTAURANT")&&!theme.equals("FOOD")||kind.equals("CAFE")&&!theme.equals("CAFE"))throw new IllegalArgumentException();
        Set<String> excludedThemes=list(plan,"excludedThemes",new HashSet<>(TravelRules.THEMES)),excludedAreas=list(plan,"excludedRegions",null);
        JsonObject condition;Map<String,Integer> preference=new HashMap<>();Set<Long> current=new HashSet<>();
        synchronized(session){
            Object stored=session.getAttribute("tripCondition");condition=stored instanceof JsonObject value?value.deepCopy():new JsonObject();
            Object weights=session.getAttribute("sessionPreference");if(weights instanceof Map<?,?> map)for(String key:TravelRules.THEMES)if(map.get(key) instanceof Number n)preference.put(key,n.intValue());
            Object previous=session.getAttribute("lastRecommendation");if(previous instanceof RecommendationService.Result result)result.candidates().forEach(p->current.add(p.placeId()));
        }
        List<Place> all=catalog.places();Map<String,Set<Long>> aliases=new HashMap<>();
        for(Place place:all){
            for(String name:List.of(place.regionName(),place.provinceName())){
                aliases.computeIfAbsent(normalize(name),k->new HashSet<>()).add(place.placeId());
                if(name.matches(".*[시군구]$")&&name.length()>2)aliases.computeIfAbsent(name.substring(0,name.length()-1),k->new HashSet<>()).add(place.placeId());
            }
            if(place.address()!=null){var districts=DISTRICT.matcher(place.address());while(districts.find()){
                String district=districts.group(1);aliases.computeIfAbsent(district,k->new HashSet<>()).add(place.placeId());aliases.computeIfAbsent(district.substring(0,district.length()-1),k->new HashSet<>()).add(place.placeId());
            }}
        }
        var fullNames=Map.of("경기","경기","강원","강원","충청북","충북","충청남","충남","전라북","전북","전라남","전남","경상북","경북","경상남","경남");
        for(var alias:fullNames.entrySet()){
            Set<Long> ids=aliases.get(alias.getValue());if(ids!=null)aliases.computeIfAbsent(alias.getKey(),k->new HashSet<>()).addAll(ids);
            else if(aliases.containsKey(alias.getKey()))aliases.computeIfAbsent(alias.getValue(),k->new HashSet<>()).addAll(aliases.get(alias.getKey()));
        }
        Set<Long> scope=area.isEmpty()?null:region(area,aliases),excludedPlaces=new HashSet<>(),excludedRegions=new HashSet<>();Set<String> excludedProvinces=new HashSet<>();
        if(scope!=null&&scope.isEmpty())return problem("그 지역을 DB에서 확인하지 못했어. 시·도나 시·군·구 이름을 다시 알려줘.","PLACE_REGION_CLARIFICATION");
        for(String excluded:excludedAreas)excludedPlaces.addAll(region(excluded,aliases));
        if(condition.has("excludedRegionIds"))for(JsonElement value:condition.getAsJsonArray("excludedRegionIds"))excludedRegions.add(value.getAsLong());
        if(condition.has("excludedProvinceCodes"))for(JsonElement value:condition.getAsJsonArray("excludedProvinceCodes"))excludedProvinces.add(value.getAsString());
        String selectedProvince=Json.string(condition,"provinceCode",""),selectedTheme=Json.string(condition,"theme","");
        var terms=Arrays.stream(query.split("[\\s,·]+" )).filter(s->!s.isBlank()).toList();
        List<Place> eligible=all.stream().filter(p->!excludedRegions.contains(p.regionId())&&!excludedPlaces.contains(p.placeId())&&!excludedProvinces.contains(p.provinceCode()))
            .filter(p->scope==null||scope.contains(p.placeId())).filter(p->selectedProvince.isEmpty()||selectedProvince.equals(p.provinceCode()))
            .filter(p->selectedTheme.isEmpty()||p.themes().contains(selectedTheme)).filter(p->theme.isEmpty()||p.themes().contains(theme))
            .filter(p->p.themes().stream().noneMatch(excludedThemes::contains)).filter(p->kind.equals("PLACE")||p.eatery()).toList();
        if(eligible.isEmpty())return problem("지금 조건에 맞는 장소를 DB에서 찾지 못했어. 요청한 지역이나 테마를 바꿀지 알려줘.","NO_MATCHING_PLACES");
        List<Place> ranked=new ArrayList<>(eligible);
        // Semantic search terms improve retrieval rank; they do not invent unavailable DB attributes.
        ranked.sort(Comparator.<Place>comparingInt(p->terms.stream().anyMatch(term->p.name().contains(term)||Objects.toString(p.address(),"").contains(term))?0:1)
            .thenComparingInt(p->current.contains(p.placeId())?0:1)
            .thenComparingInt(p->kind.equals("PLACE")&&p.eatery()?1:0)
            .thenComparing(Comparator.comparingDouble((Place p)->TravelRules.preferenceScore(p.themes(),preference)).reversed()).thenComparingLong(Place::placeId));
        List<Place> shortlist=new ArrayList<>();Set<String> seen=new HashSet<>();
        for(Place place:ranked){if(seen.add(place.provinceCode()+"/"+place.name()))shortlist.add(place);if(shortlist.size()==8)break;}
        JsonArray candidates=new JsonArray();
        for(Place place:shortlist){
            var row=new JsonObject();row.addProperty("id",place.placeId());row.addProperty("name",place.name());row.addProperty("location",place.provinceName()+" "+place.regionName());
            String address=Objects.toString(place.address(),"");row.addProperty("address",address.substring(0,Math.min(90,address.length())));
            row.add("themes",Json.GSON.toJsonTree(place.themes().stream().map(TravelRules.LABELS::get).toList()));row.addProperty("restaurant",place.eatery());candidates.add(row);
        }
        return new Prepared(List.copyOf(shortlist),candidates,null);
    }
    MascotSlmService.Reply complete(Prepared prepared,JsonObject output,String version){
        if(!text(output,"generationMode",20).equals("MODEL")||!text(output,"modelVersion",100).equals(version))throw new IllegalArgumentException();
        String reply=text(output,"reply",160);if(reply.isBlank())throw new IllegalArgumentException();
        JsonElement rows=output.get("selections");if(rows==null||!rows.isJsonArray()||rows.getAsJsonArray().isEmpty()||rows.getAsJsonArray().size()>3)throw new IllegalArgumentException();
        Set<Long> selected=new HashSet<>();List<MascotSlmService.PlaceSuggestion> suggestions=new ArrayList<>();
        for(JsonElement element:rows.getAsJsonArray()){
            if(!element.isJsonObject())throw new IllegalArgumentException();var row=element.getAsJsonObject();
            var value=row.get("id");if(value==null||!value.isJsonPrimitive()||!value.getAsJsonPrimitive().isNumber())throw new IllegalArgumentException();long id=value.getAsBigDecimal().longValueExact();
            if(!selected.add(id))throw new IllegalArgumentException();Place place=prepared.candidates().stream().filter(p->p.placeId()==id).findFirst().orElseThrow(IllegalArgumentException::new);
            String reason=text(row,"reason",100);if(reason.isBlank()||MascotSlmService.unverifiedFact(reason)||reason.matches("(?s).*[0-9]+원.*")||UNSUPPORTED_CLAIM.matcher(reason).find())throw new IllegalArgumentException();
            suggestions.add(new MascotSlmService.PlaceSuggestion(id,place.name(),place.provinceName(),place.regionName(),place.themes(),reason));
        }
        if(MascotSlmService.unverifiedFact(reply)||reply.matches("(?s).*[0-9]+원.*")||UNSUPPORTED_CLAIM.matcher(reply).find())throw new IllegalArgumentException();
        return new MascotSlmService.Reply(reply,"MODEL",version,null,List.copyOf(suggestions));
    }
    private static Prepared problem(String message,String reason){return new Prepared(List.of(),new JsonArray(),new MascotSlmService.Reply(message,"RULES","none",reason));}
}
