package com.gogo.service;

import static org.junit.jupiter.api.Assertions.*;

import com.gogo.model.TarotCard;
import com.gogo.model.TarotReading;
import java.util.*;
import org.junit.jupiter.api.Test;

class TarotGameTest {
    @Test void deckIsTheReal78CardTarot() {
        List<TarotCard> all = TarotDeck.all();
        assertEquals(78, all.size());
        assertEquals(22, all.stream().filter(TarotCard::isMajor).count());
        for (String suit : List.of("WANDS", "CUPS", "SWORDS", "PENTACLES")) assertEquals(14, all.stream().filter(c -> suit.equals(c.getSuit())).count());
        assertEquals(78, all.stream().map(TarotCard::getId).distinct().count());
        assertEquals("바보", TarotDeck.byId("M00").orElseThrow().getName());
        assertEquals("힘", TarotDeck.byId("M08").orElseThrow().getName()); // 라이더–웨이트: 8 힘, 11 정의
        assertEquals("정의", TarotDeck.byId("M11").orElseThrow().getName());
        assertEquals("Three of Cups", TarotDeck.byId("C03").orElseThrow().getEnglish());
        assertEquals("queen", TarotDeck.byId("P13").orElseThrow().getCourt());
        for (TarotCard c : all) {
            for (String t : c.getThemesUp()) assertTrue(TravelRules.THEMES.contains(t), c.getId() + " " + t);
            for (String t : c.getThemesDown()) assertTrue(TravelRules.THEMES.contains(t), c.getId() + " " + t);
            if (!c.isMajor() && c.getCourt().isEmpty()) assertEquals(c.getNumber(), c.getNumber() == 1 ? 1 : c.getPips().size(), c.getId());
        }
    }

    @Test void shuffleAndCutKeepEveryCardExactlyOnce() {
        Random random = new Random(7);
        TarotReading reading = TarotGame.newReading(random);
        assertThrows(IllegalStateException.class, () -> TarotGame.split(reading, random), "섞기 전에는 뗄 수 없다");
        for (int i = 0; i < 5; i++) TarotGame.shuffle(reading, random);
        assertTrue(isPermutation(reading.order()));
        long turned = 0; for (boolean t : reading.turned()) if (t) turned++;
        assertTrue(turned > 0 && turned < 78, "섞는 동안 일부만 거꾸로 선다: " + turned);

        TarotGame.split(reading, random);
        List<Integer> piles = reading.getPiles();
        assertEquals(78, piles.stream().mapToInt(Integer::intValue).sum());
        assertTrue(piles.stream().allMatch(n -> n >= 14));
        int[] before = reading.order().clone();
        TarotGame.cut(reading, 2);
        int third = piles.get(0) + piles.get(1);
        assertEquals(before[third], reading.order()[0], "고른 더미가 맨 위로");
        assertEquals(before[0], reading.order()[piles.get(2)], "첫 더미가 그다음");
        assertTrue(isPermutation(reading.order()));
        assertEquals(TarotReading.Stage.SPREAD, reading.getStage());
        assertThrows(IllegalStateException.class, () -> TarotGame.shuffle(reading, random), "펼친 뒤에는 섞지 않는다");
    }

    @Test void cardsStayHiddenUntilFlippedInOrder() {
        Random random = new Random(11);
        TarotReading reading = ready(random);
        TarotGame.draw(reading, 5);
        assertThrows(IllegalArgumentException.class, () -> TarotGame.draw(reading, 5), "같은 자리는 두 번 못 뽑는다");
        assertThrows(IllegalArgumentException.class, () -> TarotGame.draw(reading, 78));
        TarotGame.draw(reading, 40);
        TarotGame.draw(reading, 77);
        assertEquals(TarotReading.Stage.REVEAL, reading.getStage());
        for (TarotReading.Slot slot : reading.getSlots()) { assertTrue(slot.isFilled()); assertNull(slot.getCard(), "뒤집기 전에는 카드 정보가 없다"); assertEquals("", slot.getKeyword()); }
        assertThrows(IllegalArgumentException.class, () -> TarotGame.flip(reading, 2), "첫 칸부터");
        TarotCard first = TarotGame.flip(reading, 0);
        assertEquals(reading.order()[5], first.getIndex(), "5번 자리의 카드가 첫 칸에 놓인다");
        assertNotNull(reading.getSlots().get(0).getCard());
        assertNull(reading.getSlots().get(1).getCard());
        TarotGame.flip(reading, 1);
        TarotGame.flip(reading, 2);
        assertTrue(reading.isComplete());
        assertEquals(reading.order()[77], reading.getSlots().get(2).getCard().getIndex());
    }

    @Test void reversalsFollowTheDeckAndCanBeTurnedOff() {
        Random random = new Random(3);
        TarotReading withReversals = ready(random);
        int position = -1;
        for (int i = 0; i < 78; i++) if (withReversals.turned()[withReversals.order()[i]]) { position = i; break; }
        assertTrue(position >= 0);
        TarotGame.draw(withReversals, position);
        TarotGame.draw(withReversals, position == 0 ? 1 : 0);
        TarotGame.draw(withReversals, position == 77 ? 76 : 77);
        TarotGame.flip(withReversals, 0);
        assertTrue(withReversals.getSlots().get(0).isReversed(), "거꾸로 섞여 들어간 카드는 역방향");
        assertEquals(withReversals.getSlots().get(0).getCard().getReversed(), withReversals.getSlots().get(0).getKeyword());

        TarotReading upright = TarotGame.newReading(random);
        TarotGame.reversals(upright, false);
        for (int i = 0; i < 6; i++) TarotGame.shuffle(upright, random);
        TarotGame.split(upright, random); TarotGame.cut(upright, 0);
        for (int p = 0; p < 3; p++) TarotGame.draw(upright, p * 20);
        for (int s = 0; s < 3; s++) TarotGame.flip(upright, s);
        assertTrue(upright.getSlots().stream().noneMatch(TarotReading.Slot::isReversed));
        assertFalse(TarotGame.insights(upright).stream().anyMatch(line -> line.contains("역방향")));
    }

    @Test void themesWeighTheLastCardMostAndBuildRecommendationBody() {
        Random random = new Random(5);
        TarotReading reading = ready(random);
        for (int p = 0; p < 3; p++) TarotGame.draw(reading, 10 + p);
        for (int s = 0; s < 3; s++) TarotGame.flip(reading, s);
        List<String> themes = TarotGame.themes(reading);
        assertFalse(themes.isEmpty());
        assertTrue(themes.size() <= 3);
        var last = reading.getSlots().get(2);
        List<String> lastThemes = last.isReversed() ? last.getCard().getThemesDown() : last.getCard().getThemesUp();
        // 앞의 두 칸 무게를 다 합쳐도 4라서, 마지막 칸(무게 2)의 첫 테마는 늘 두 번째 안에 든다.
        int rank = themes.indexOf(lastThemes.get(0));
        assertTrue(rank == 0 || rank == 1, "마지막 칸의 첫 테마가 앞쪽: " + themes);
        var body = TarotGame.recommendationBody(reading, null);
        assertEquals("TAROT", body.get("gameType").getAsString());
        assertEquals(reading.getId(), body.getAsJsonObject("gamePayload").get("readingId").getAsString());
        assertEquals(3, TarotGame.spread(reading).size());
        assertEquals(3, TarotGame.cardNames(reading).split(" · ").length);
    }

    private static TarotReading ready(Random random) {
        TarotReading reading = TarotGame.newReading(random);
        for (int i = 0; i < 4; i++) TarotGame.shuffle(reading, random);
        TarotGame.split(reading, random);
        TarotGame.cut(reading, 1);
        return reading;
    }

    private static boolean isPermutation(int[] order) {
        boolean[] seen = new boolean[order.length];
        for (int v : order) { if (v < 0 || v >= order.length || seen[v]) return false; seen[v] = true; }
        return true;
    }
}
