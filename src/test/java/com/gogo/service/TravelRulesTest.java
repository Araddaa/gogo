package com.gogo.service;

import com.gogo.config.ApiException;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class TravelRulesTest {
    @Test void mapsAllSixteenTypesAndEightCardsToTwoBalancedThemes(){
        assertEquals(16,TravelRules.MBTI.size());assertEquals(8,TravelRules.TAROT.size());
        for(var map:List.of(TravelRules.MBTI,TravelRules.TAROT)){
            var counts=new HashMap<String,Integer>();
            map.values().forEach(pair->{assertEquals(2,new HashSet<>(pair).size());pair.forEach(t->{assertTrue(TravelRules.THEMES.contains(t));counts.merge(t,1,Integer::sum);});});
            assertEquals(8,counts.size());assertTrue(counts.values().stream().allMatch(n->n==map.size()/4));
        }
    }
    @Test void scoresAllAnswerCombinationsOnServer(){
        Set<String> types=new HashSet<>();
        for(int mask=0;mask<4096;mask++){
            List<String> answers=new ArrayList<>();for(int i=0;i<12;i++)answers.add((mask&(1<<i))==0?"A":"B");
            String type=TravelRules.mbti(answers);assertTrue(TravelRules.MBTI.containsKey(type));types.add(type);
        }
        assertEquals(16,types.size());
        assertEquals("ESTJ",TravelRules.mbti(Collections.nCopies(12,"A")));
        assertEquals("INFP",TravelRules.mbti(Collections.nCopies(12,"B")));
        assertThrows(ApiException.class,()->TravelRules.mbti(Collections.nCopies(11,"A")));
        assertThrows(ApiException.class,()->TravelRules.mbti(Collections.nCopies(12,"C")));
    }
    @Test void sampledTwelveQuestionsScoreEachAxisIndependently(){
        assertEquals("ESTJ", TravelRules.mbti(Collections.nCopies(12, "A")));
        assertEquals("INFP", TravelRules.mbti(Collections.nCopies(12, "B")));
        String[] axes = {"EI", "SN", "TF", "JP"};
        for (int axis = 0; axis < 4; axis++) {
            for (int mask = 0; mask < 8; mask++) {
                List<String> answers = new ArrayList<>(Collections.nCopies(12, "A"));
                for (int offset = 0; offset < 3; offset++) answers.set(axis * 3 + offset, (mask & (1 << offset)) == 0 ? "B" : "A");
                StringBuilder expected = new StringBuilder("ESTJ");
                expected.setCharAt(axis, axes[axis].charAt(Integer.bitCount(mask) >= 2 ? 0 : 1));
                assertEquals(expected.toString(), TravelRules.mbti(answers));
            }
        }
        for (int size : List.of(0, 11, 13, 16, 19, 20, 21, 24)) assertThrows(ApiException.class, () -> TravelRules.mbti(Collections.nCopies(size, "A")));
        assertThrows(ApiException.class, () -> TravelRules.mbti(Collections.nCopies(12, "C")));
        assertThrows(ApiException.class, () -> TravelRules.mbti(Collections.nCopies(12, null)));
        assertThrows(ApiException.class, () -> TravelRules.mbti(null));
    }
    @Test void scoreRulesHandleMissingPreferenceAndHalfUpRounding(){
        assertEquals(.5,TravelRules.preferenceScore(List.of("SEA","RELAX"),Map.of("SEA",2)));
        assertEquals(50,TravelRules.score(.5,.5,true));
        assertEquals(35,TravelRules.score(.5,0.0,true));
        assertEquals(100,TravelRules.score(1,null,true));
        assertEquals(36,TravelRules.score(.355,null,true));
        assertNull(TravelRules.score(0,1.0,false));assertNull(TravelRules.score(0,null,false));
    }
    @Test void rejectsInvalidPreferenceTypesAndRanges(){
        for(String json:List.of("{\"SEA\":3}","{\"SEA\":-1}","{\"SEA\":1.2}","{\"SEA\":\"2\"}","{\"unknown\":2}"))assertThrows(ApiException.class,()->TravelRules.preferences(JsonParser.parseString(json).getAsJsonObject()));
    }
    @Test void distanceIsZeroForSamePlaceAndSymmetric(){
        assertEquals(0,TravelRules.distanceKm(35.1,129.1,35.1,129.1));
        double distance=TravelRules.distanceKm(35.15318,129.11887,35.158474,129.15987);
        assertTrue(distance>3&&distance<4);
        assertEquals(distance,TravelRules.distanceKm(35.158474,129.15987,35.15318,129.11887),.00001);
    }
    @Test void passwordHashesUseUniqueSaltsAndRejectWrongPassword(){
        String password="integration-password-long";String one=Passwords.hash(password),two=Passwords.hash(password);
        assertNotEquals(one,two);assertFalse(one.contains(password));assertTrue(Passwords.verify(password,one));assertFalse(Passwords.verify("incorrect-password",one));assertFalse(Passwords.verify(password,"invalid-hash"));
    }
}
