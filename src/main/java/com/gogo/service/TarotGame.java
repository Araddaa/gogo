package com.gogo.service;

import com.gogo.model.TarotCard;
import com.gogo.model.TarotReading;
import com.google.gson.JsonObject;
import java.util.*;

/**
 * 실제 타로 순서대로 한 판을 진행한다: 섞기(여러 번) → 세 더미로 떼기 → 한 더미를 맨 위로 → 78장 부채꼴에서 세 장 → 순서대로 뒤집기.
 * 모든 판정은 서버에서 하고, 브라우저는 뽑은 "자리"만 보낸다. 어떤 카드인지는 뒤집을 때 처음 화면에 나간다.
 */
public final class TarotGame {
    /** 스프레드 칸별 무게: 마지막 칸(만나게 될 곳)이 여행지를 가장 크게 이끈다. */
    static final double[] POSITION_WEIGHT = {1, 1.5, 2};
    static final int THEME_LIMIT = 3;

    private TarotGame() {}

    /** 새 판. 지난 리딩에서 섞여 있던 덱을 방향만 바로 세워 정리한 상태로 시작한다. */
    public static TarotReading newReading(Random random) {
        int[] order = new int[TarotDeck.SIZE];
        for (int i = 0; i < order.length; i++) order[i] = i;
        for (int i = order.length - 1; i > 0; i--) { int j = random.nextInt(i + 1); int t = order[i]; order[i] = order[j]; order[j] = t; }
        return new TarotReading(order);
    }

    /**
     * 한 번 섞기. 실제로 카드를 섞을 때처럼:
     *  1) 덱 일부(20~39장)를 통째로 돌려 놓는다. 그 묶음은 순서가 뒤집히고 카드가 거꾸로 선다(역방향이 생기는 이유).
     *  2) 리플 셔플(반으로 나눠 엇갈려 끼우기)을 세 번 한다. 나누는 위치와 떨어지는 카드는 Gilbert–Shannon–Reeds 모형을 따른다.
     */
    public static void shuffle(TarotReading reading, Random random) {
        if (reading.getStage() != TarotReading.Stage.SHUFFLE && reading.getStage() != TarotReading.Stage.CUTTING)
            throw new IllegalStateException("카드를 펼친 뒤에는 섞을 수 없어요. 새로 시작해 주세요.");
        int[] order = reading.order();
        boolean[] turned = reading.turned();
        int size = 20 + random.nextInt(20), start = random.nextInt(order.length - size + 1);
        for (int i = start; i < start + size; i++) turned[order[i]] = !turned[order[i]];
        for (int a = start, b = start + size - 1; a < b; a++, b--) { int t = order[a]; order[a] = order[b]; order[b] = t; }
        for (int n = 0; n < 3; n++) riffle(order, random);
        reading.shuffled();
    }

    static void riffle(int[] order, Random random) {
        int cut = 0;
        for (int i = 0; i < order.length; i++) if (random.nextBoolean()) cut++;
        int[] left = Arrays.copyOfRange(order, 0, cut), right = Arrays.copyOfRange(order, cut, order.length);
        int l = 0, r = 0;
        for (int i = 0; i < order.length; i++) {
            int restL = left.length - l, restR = right.length - r;
            order[i] = random.nextInt(restL + restR) < restL ? left[l++] : right[r++];
        }
    }

    /** 덱을 세 더미로 나눈다 (각 14장 이상). */
    public static void split(TarotReading reading, Random random) {
        if (reading.getStage() != TarotReading.Stage.SHUFFLE) throw new IllegalStateException("지금은 덱을 뗄 수 없어요.");
        if (reading.getShuffles() == 0) throw new IllegalStateException("먼저 카드를 한 번 이상 섞어 주세요.");
        int a = 20 + random.nextInt(13), b = 20 + random.nextInt(13);
        reading.split(new int[]{a, b, TarotDeck.SIZE - a - b});
    }

    /** 고른 더미(0~2)를 맨 위로 올리고 나머지를 원래 순서대로 아래에 쌓는다. */
    public static void cut(TarotReading reading, int pile) {
        if (reading.getStage() != TarotReading.Stage.CUTTING) throw new IllegalStateException("먼저 덱을 세 더미로 나눠 주세요.");
        if (pile < 0 || pile > 2) throw new IllegalArgumentException("세 더미 중 하나를 골라 주세요.");
        List<Integer> sizes = reading.getPiles();
        int[] order = reading.order(), copy = order.clone(), starts = {0, sizes.get(0), sizes.get(0) + sizes.get(1)};
        int at = 0;
        for (int p : new int[]{pile, pile == 0 ? 1 : 0, pile == 2 ? 1 : 2}) {
            System.arraycopy(copy, starts[p], order, at, sizes.get(p));
            at += sizes.get(p);
        }
        reading.cutDone();
    }

    /** 부채꼴의 한 자리(0~77)를 뽑아 다음 빈 칸에 엎어 둔다. */
    public static int draw(TarotReading reading, int position) {
        if (reading.getStage() != TarotReading.Stage.SPREAD) throw new IllegalStateException("지금은 카드를 뽑을 수 없어요.");
        if (position < 0 || position >= TarotDeck.SIZE) throw new IllegalArgumentException("펼쳐진 카드 중에서 골라 주세요.");
        if (reading.isTaken(position)) throw new IllegalArgumentException("이미 뽑은 카드예요. 다른 카드를 골라 주세요.");
        int slot = reading.getDrawnCount();
        reading.place(slot, position);
        return slot;
    }

    /** 칸(0~2)을 뒤집는다. 실제 리딩처럼 첫 칸부터 순서대로. */
    public static TarotCard flip(TarotReading reading, int slot) {
        if (reading.getStage() != TarotReading.Stage.REVEAL) throw new IllegalStateException("세 장을 모두 뽑은 뒤 뒤집을 수 있어요.");
        if (slot != reading.getNextFlip() - 1) throw new IllegalArgumentException(reading.getNextFlip() + "번 카드부터 순서대로 뒤집어 주세요.");
        reading.reveal(slot);
        return TarotDeck.get(reading.revealedCard(slot));
    }

    /** 역방향을 읽을지 (섞기 전·섞는 중에만 바꿀 수 있다). */
    public static void reversals(TarotReading reading, boolean on) {
        if (reading.getStage() != TarotReading.Stage.SHUFFLE) throw new IllegalStateException("카드를 떼기 전에만 바꿀 수 있어요.");
        reading.setReversals(on);
    }

    /** 세 장이 가리키는 여행 테마 (무게 순, 최대 3개). */
    public static List<String> themes(TarotReading reading) {
        Map<String, Double> weight = new LinkedHashMap<>();
        for (int i = 0; i < TarotReading.SPREAD; i++) {
            int index = reading.revealedCard(i);
            if (index < 0) continue;
            TarotCard card = TarotDeck.get(index);
            List<String> themes = reading.revealedReversed(i) ? card.getThemesDown() : card.getThemesUp();
            for (int t = 0; t < themes.size(); t++) weight.merge(themes.get(t), POSITION_WEIGHT[i] * (t == 0 ? 1 : .6), Double::sum);
        }
        return weight.entrySet().stream().sorted(Map.Entry.<String, Double>comparingByValue().reversed())
            .limit(THEME_LIMIT).map(Map.Entry::getKey).toList();
    }

    /** 리딩 전체를 보는 전통적인 읽기: 메이저 카드 수, 많이 나온 수트(원소), 역방향 수. */
    public static List<String> insights(TarotReading reading) {
        int majors = 0, reversed = 0;
        Map<String, Integer> suits = new LinkedHashMap<>();
        for (int i = 0; i < TarotReading.SPREAD; i++) {
            int index = reading.revealedCard(i);
            if (index < 0) continue;
            TarotCard card = TarotDeck.get(index);
            if (card.isMajor()) majors++; else suits.merge(card.getSuit(), 1, Integer::sum);
            if (reading.revealedReversed(i)) reversed++;
        }
        List<String> out = new ArrayList<>();
        out.add(switch (majors) {
            case 0 -> "메이저 아르카나가 없어요. 부담 없이 가볍게 즐기는 여행이에요.";
            case 1 -> "메이저 아르카나 1장. 이번 여행에 기억에 남을 장면이 하나 숨어 있어요.";
            case 2 -> "메이저 아르카나 2장. 오래 이야기하게 될 의미 있는 여행이에요.";
            default -> "메이저 아르카나 3장! 인생 여행이 될 만큼 큰 흐름이 모였어요.";
        });
        suits.entrySet().stream().filter(e -> e.getValue() >= 2).findFirst().ifPresent(e -> {
            String element = TarotDeck.element(e.getKey());
            String name = TarotDeck.all().stream().filter(c -> e.getKey().equals(c.getSuit())).findFirst().map(TarotCard::getSuitName).orElse("");
            out.add(name + " " + e.getValue() + "장 · " + element + "의 기운이 강해요. " + switch (e.getKey()) {
                case "WANDS" -> "몸을 움직일수록 즐거워지는 여행이에요.";
                case "CUPS" -> "물가와 좋은 사람이 마음을 채워줘요.";
                case "SWORDS" -> "보고 배우며 생각이 맑아지는 여행이에요.";
                default -> "맛있는 음식과 자연이 여행의 중심이에요.";
            });
        });
        if (reading.isReversals()) out.add(reversed == 0 ? "세 장 모두 정방향. 흐름이 막힘없이 열려 있어요."
            : "역방향 " + reversed + "장. 서두르지 말고 쉬어가는 틈을 두면 더 좋은 여행이 돼요.");
        return out;
    }

    /** 추천 결과의 gameSummary에 넣을 스프레드 요약. */
    public static List<Map<String, Object>> spread(TarotReading reading) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (TarotReading.Slot slot : reading.getSlots()) {
            if (slot.getCard() == null) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("position", slot.getTitle());
            m.put("cardId", slot.getCard().getId());
            m.put("name", slot.getCard().getName());
            m.put("reversed", slot.isReversed());
            m.put("keyword", slot.getKeyword());
            out.add(m);
        }
        return out;
    }

    /** "바보 · 컵 3(역) · 별" */
    public static String cardNames(TarotReading reading) {
        List<String> names = new ArrayList<>();
        for (TarotReading.Slot slot : reading.getSlots()) if (slot.getCard() != null) names.add(slot.getCard().getName() + (slot.isReversed() ? "(역)" : ""));
        return String.join(" · ", names);
    }

    /** 다 읽은 리딩을 기존 추천 API와 같은 요청 본문으로 바꾼다. 카드는 서버 세션에서 다시 확인한다. */
    public static JsonObject recommendationBody(TarotReading reading, JsonObject condition) {
        JsonObject payload = new JsonObject();
        payload.addProperty("readingId", reading.getId());
        JsonObject body = new JsonObject();
        body.addProperty("gameType", "TAROT");
        body.add("gamePayload", payload);
        body.add("tripCondition", condition == null ? new JsonObject() : condition.deepCopy());
        return body;
    }
}
