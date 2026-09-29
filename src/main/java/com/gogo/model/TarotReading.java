package com.gogo.model;

import com.gogo.service.TarotDeck;
import java.io.Serializable;
import java.util.*;

/**
 * 세션에 두는 타로 한 판 (덱 순서와 방향, 떼기, 펼친 부채꼴에서 뽑은 자리, 스프레드 세 칸).
 * 뒤집기 전 카드는 getter가 아무것도 알려주지 않는다. 화면(HTML)에도 뒤집은 카드만 나간다.
 * 규칙은 TarotGame이 바꾸고, JSP는 getter만 읽는다.
 */
public final class TarotReading implements Serializable {
    private static final long serialVersionUID = 1L;
    public static final String SESSION_KEY = "tarotReading";
    public static final int SPREAD = 3;
    private static final String[][] POSITIONS = {
        {"떠나는 마음", "지금 여행이 필요한 이유"},
        {"여행의 모습", "이번 여행이 흘러갈 방향"},
        {"만나게 될 곳", "여행지가 품은 풍경"},
    };

    public enum Stage { SHUFFLE, CUTTING, SPREAD, REVEAL, READ }

    private final String id = UUID.randomUUID().toString();
    /** order[위치] = 카드 번호(TarotDeck 인덱스). 0이 덱 맨 위, 부채꼴 맨 왼쪽. */
    final int[] order;
    /** turned[카드 번호] = 덱 안에서 거꾸로 놓여 있는지. */
    final boolean[] turned = new boolean[TarotDeck.SIZE];
    final boolean[] taken = new boolean[TarotDeck.SIZE];
    final int[] slotPosition = {-1, -1, -1};
    final int[] slotCard = {-1, -1, -1};
    final boolean[] slotTurned = new boolean[SPREAD];
    final boolean[] slotRevealed = new boolean[SPREAD];
    int shuffles;
    boolean reversals = true, cut;
    int[] piles;
    String fresh = "";

    public TarotReading(int[] order) {
        if (order.length != TarotDeck.SIZE) throw new IllegalArgumentException("deck size");
        this.order = order.clone();
    }

    // ---- TarotGame(같은 패키지가 아니므로 공개 메서드)이 쓰는 상태 변경 ----
    public int[] order() { return order; }
    public boolean[] turned() { return turned; }
    public void shuffled() { shuffles++; piles = null; fresh = "shuffle"; }
    public void split(int[] sizes) { piles = sizes.clone(); fresh = "split"; }
    public void cutDone() { cut = true; piles = null; fresh = "cut"; }
    public void setReversals(boolean on) { reversals = on; fresh = ""; }
    public void place(int slot, int position) {
        taken[position] = true; slotPosition[slot] = position; slotCard[slot] = order[position];
        slotTurned[slot] = turned[order[position]]; fresh = "draw-" + slot;
    }
    public void reveal(int slot) { slotRevealed[slot] = true; fresh = "flip-" + slot; }
    public boolean isTaken(int position) { return taken[position]; }
    /** 뒤집은 카드의 번호, 아직이면 -1. */
    public int revealedCard(int slot) { return slotRevealed[slot] ? slotCard[slot] : -1; }
    public boolean revealedReversed(int slot) { return slotRevealed[slot] && reversals && slotTurned[slot]; }

    // ---- JSP ----
    public String getId() { return id; }
    public Stage getStage() {
        if (piles != null) return Stage.CUTTING;
        if (!cut) return Stage.SHUFFLE;
        if (getDrawnCount() < SPREAD) return Stage.SPREAD;
        return getRevealedCount() < SPREAD ? Stage.REVEAL : Stage.READ;
    }
    public int getShuffles() { return shuffles; }
    public boolean isReversals() { return reversals; }
    public List<Integer> getPiles() { return piles == null ? List.of() : Arrays.stream(piles).boxed().toList(); }
    /** 부채꼴 78자리 중 이미 뽑은 자리. */
    public List<Boolean> getTaken() { List<Boolean> out = new ArrayList<>(); for (boolean t : taken) out.add(t); return out; }
    public int getDrawnCount() { int n = 0; for (int p : slotPosition) if (p >= 0) n++; return n; }
    public int getRevealedCount() { int n = 0; for (boolean r : slotRevealed) if (r) n++; return n; }
    /** 다음에 뒤집을 칸 (1부터). 모두 뒤집었으면 0. */
    public int getNextFlip() { for (int i = 0; i < SPREAD; i++) if (slotPosition[i] >= 0 && !slotRevealed[i]) return i + 1; return 0; }
    public boolean isComplete() { return getRevealedCount() == SPREAD; }
    /** 방금 한 동작 (화면 연출용): shuffle, split, cut, draw-0, flip-2 … */
    public String getFresh() { return fresh; }
    public List<Slot> getSlots() { List<Slot> out = new ArrayList<>(); for (int i = 0; i < SPREAD; i++) out.add(new Slot(i)); return out; }

    /** 스프레드 한 칸. 뒤집기 전에는 카드 정보를 돌려주지 않는다. */
    public final class Slot {
        private final int index;
        Slot(int index) { this.index = index; }
        public int getNumber() { return index + 1; }
        public String getTitle() { return POSITIONS[index][0]; }
        public String getQuestion() { return POSITIONS[index][1]; }
        public boolean isFilled() { return slotPosition[index] >= 0; }
        public boolean isRevealed() { return slotRevealed[index]; }
        public boolean isFresh() { return fresh.endsWith("-" + index); }
        public boolean isReversed() { return revealedReversed(index); }
        public TarotCard getCard() { int c = revealedCard(index); return c < 0 ? null : TarotDeck.get(c); }
        public String getKeyword() { TarotCard c = getCard(); return c == null ? "" : isReversed() ? c.getReversed() : c.getUpright(); }
        public String getTravel() { TarotCard c = getCard(); return c == null ? "" : isReversed() ? c.getTravelDown() : c.getTravelUp(); }
    }
}
