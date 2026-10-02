package com.gogo.service;

import com.gogo.config.ApiException;
import com.gogo.config.Json;
import com.google.gson.JsonObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class TravelRules {
    private static final Map<String, Set<String>> CONDITION_CODES = Map.of(
        "periodCode", Set.of("DAY_TRIP", "ONE_NIGHT", "TWO_NIGHTS", "LONG_TRIP"),
        "companionCode", Set.of("SOLO", "COUPLE", "FRIENDS", "FAMILY", "PET"),
        "budgetCode", Set.of("UNDER_100K", "UNDER_200K", "UNDER_400K", "OVER_400K"),
        "travelStyleCode", Set.of("BUSY", "BALANCED", "RELAXED"),
        "transportCode", Set.of("PUBLIC", "CAR", "RENTAL", "ANY")
    );
    public static JsonObject tripCondition(JsonObject input) {
        JsonObject condition = input.deepCopy();
        for (String key : condition.keySet()) {
            if (key.equals("excludedRegionIds")) {
                var ids = condition.get(key);
                if (!ids.isJsonArray() || ids.getAsJsonArray().size() > 512)
                    throw new ApiException(400, "제외 지역을 확인해 주세요.");
                for (var value : ids.getAsJsonArray()) {
                    var id = new JsonObject(); id.add("id", value); Json.positiveId(id, "id");
                }
            }
            else if (key.equals("provinceCode")) {
                String value=Json.string(condition,key,"");
                if (!value.isEmpty() && !NationalAreas.contains(value)) throw new ApiException(400,"여행 지역을 확인해 주세요.");
            } else if (key.equals("excludedProvinceCodes")) {
                var values=condition.get(key);
                if (!values.isJsonArray() || values.getAsJsonArray().size()>NationalAreas.ALL.size()) throw new ApiException(400,"제외 지역을 확인해 주세요.");
                for (var value:values.getAsJsonArray()) if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString() || !NationalAreas.contains(value.getAsString())) throw new ApiException(400,"제외 지역을 확인해 주세요.");
            } else if (key.equals("theme")) {
                String value = Json.string(condition, key, "");
                if (!value.isEmpty() && !THEMES.contains(value))
                    throw new ApiException(400, "여행 테마를 확인해 주세요.");
            } else if (CONDITION_CODES.containsKey(key)) {
                if (!CONDITION_CODES.get(key).contains(Json.string(condition, key, "")))
                    throw new ApiException(400, "여행 조건을 확인해 주세요.");
            } else throw new ApiException(400, "알 수 없는 여행 조건입니다.");
        }
        return condition;
    }
    public static final List<String> THEMES = List.of("NATURE", "CITY", "SEA", "FOOD", "CAFE", "CULTURE", "ACTIVITY", "RELAX");
    public static final Map<String,String> LABELS = Map.of("NATURE","자연","CITY","도시","SEA","바다","FOOD","음식","CAFE","카페","CULTURE","문화","ACTIVITY","활동","RELAX","휴식");
    public static final Map<String,List<String>> TAROT = mapping("tarot-theme-map.csv");
    public static final Map<String,List<String>> MBTI = mapping("mbti-theme-map.csv");
    public static final Map<String,String> CARDS = Map.of("WIND_PATH","바람의 길","BLUE_REST","푸른 쉼","CITY_AFTERNOON","도시의 오후","MARKET_STORY","시장의 이야기","BRIGHT_STEPS","빛나는 발걸음","WARM_TABLE","따뜻한 식탁","GREEN_CUP","초록 한 잔","OLD_SEA","오래된 바다");
    public static Map<String,Integer> preferences(JsonObject input) {
        Map<String,Integer> out = new LinkedHashMap<>();
        for (String key : input.keySet()) if (!THEMES.contains(key.toUpperCase(Locale.ROOT))) throw new ApiException(400,"알 수 없는 취향입니다.");
        for (String key : THEMES) {
            var value = input.has(key.toLowerCase(Locale.ROOT)) ? input.get(key.toLowerCase(Locale.ROOT)) : input.get(key);
            int number = 0;
            if (value != null) try {
                if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) throw new IllegalArgumentException();
                number = value.getAsBigDecimal().intValueExact();
                if (number < 0 || number > 2) throw new IllegalArgumentException();
            } catch (RuntimeException e) { throw new ApiException(400,"취향 강도는 0~2의 정수여야 합니다."); }
            out.put(key, number);
        }
        return out;
    }
    public static String mbti(List<String> answers) {
        // Client draws three questions per axis from the twenty-question pool.
        if (answers == null || answers.size()!=12 || answers.stream().anyMatch(a->!"A".equals(a)&&!"B".equals(a))) throw new ApiException(400,"12개 질문에 모두 답해 주세요.");
        int questionsPerAxis = answers.size() / 4;
        String[] axes={"EI","SN","TF","JP"}; StringBuilder result=new StringBuilder();
        for(int axis=0;axis<4;axis++){int a=0;for(int j=0;j<questionsPerAxis;j++) if(answers.get(axis*questionsPerAxis+j).equals("A")) a++; result.append(axes[axis].charAt(a>questionsPerAxis/2?0:1));}
        return result.toString();
    }
    public static double preferenceScore(List<String> themes, Map<String,Integer> preference) {
        return themes.stream().mapToInt(t->preference.getOrDefault(t,0)).sum()/(2.0*themes.size());
    }
    public static Integer score(double p, Double g, boolean hasPreference) {
        if (!hasPreference) return null;
        return java.math.BigDecimal.valueOf(g==null?100*p:70*p+30*g).setScale(0,java.math.RoundingMode.HALF_UP).intValue();
    }
    public static double distanceKm(double lat1,double lng1,double lat2,double lng2){
        double dlat=Math.toRadians(lat2-lat1),dlng=Math.toRadians(lng2-lng1);
        double a=Math.pow(Math.sin(dlat/2),2)+Math.cos(Math.toRadians(lat1))*Math.cos(Math.toRadians(lat2))*Math.pow(Math.sin(dlng/2),2);
        return 6371*2*Math.atan2(Math.sqrt(a),Math.sqrt(Math.max(0,1-a)));
    }
    private static Map<String,List<String>> mapping(String name){
        var input=TravelRules.class.getResourceAsStream("/mapping/"+name);
        if(input==null)throw new IllegalStateException("Missing game mapping");
        try(var r=new BufferedReader(new InputStreamReader(input,StandardCharsets.UTF_8))){
            Map<String,List<String>> map=new LinkedHashMap<>(); r.readLine();
            for(String line;(line=r.readLine())!=null;) {if(line.isBlank())continue;var row=line.split(",");map.put(row[0],List.of(row[1],row[2]));}
            return Collections.unmodifiableMap(map);
        }catch(IOException e){throw new IllegalStateException(e);}
    }
    private TravelRules(){}
}
