package com.gogo.model;

import java.util.List;

/**
 * 타로 카드 한 장의 정의 (78장 중 하나). JSP가 EL로 읽도록 getter를 둔다.
 * 각 카드의 전용 일러스트는 카드 ID와 같은 파일 이름으로 제공한다.
 */
public final class TarotCard {
    /** 마이너 카드 그림의 수트 기호 한 개 위치 (카드 그림 영역 96×136 기준). */
    public static final class Pip {
        private final double x, y, size;
        public Pip(double x, double y, double size) { this.x = x; this.y = y; this.size = size; }
        public double getX() { return x; }
        public double getY() { return y; }
        public double getSize() { return size; }
    }

    private final int index;
    private final String id, arcana, suit, suitName, numeral, name, english;
    private final int number;
    private final String upright, reversed, travelUp, travelDown;
    private final List<String> themesUp, themesDown;
    private final String court;
    private final List<Pip> pips;

    public TarotCard(int index, String id, String arcana, String suit, String suitName, int number, String numeral, String name, String english,
                     String upright, String reversed, String travelUp, String travelDown, List<String> themesUp, List<String> themesDown,
                     String court, List<Pip> pips) {
        this.index = index; this.id = id; this.arcana = arcana; this.suit = suit; this.suitName = suitName; this.number = number;
        this.numeral = numeral; this.name = name; this.english = english; this.upright = upright; this.reversed = reversed;
        this.travelUp = travelUp; this.travelDown = travelDown; this.themesUp = List.copyOf(themesUp); this.themesDown = List.copyOf(themesDown);
        this.court = court; this.pips = List.copyOf(pips);
    }

    public int getIndex() { return index; }
    /** M00~M21, W01~W14(완드), C(컵), S(소드), P(펜타클). */
    public String getId() { return id; }
    /** MAJOR 또는 MINOR. */
    public String getArcana() { return arcana; }
    public boolean isMajor() { return "MAJOR".equals(arcana); }
    /** WANDS, CUPS, SWORDS, PENTACLES. 메이저는 빈 문자열. */
    public String getSuit() { return suit; }
    public String getSuitName() { return suitName; }
    /** 메이저 0~21, 마이너 1(에이스)~14(왕). */
    public int getNumber() { return number; }
    /** 카드 위쪽에 적는 번호: 0, I, II … / ACE, II … / PAGE, KNIGHT, QUEEN, KING. */
    public String getNumeral() { return numeral; }
    public String getName() { return name; }
    public String getEnglish() { return english; }
    /** 컨텍스트 경로를 제외한 카드 전용 일러스트 경로. */
    public String getImagePath() { return "/assets/images/tarot/" + id + ".jpg"; }
    /** 정방향 키워드. */
    public String getUpright() { return upright; }
    /** 역방향 키워드. */
    public String getReversed() { return reversed; }
    public String getTravelUp() { return travelUp; }
    public String getTravelDown() { return travelDown; }
    public List<String> getThemesUp() { return themesUp; }
    public List<String> getThemesDown() { return themesDown; }
    /** 궁정 카드면 page/knight/queen/king, 아니면 빈 문자열. */
    public String getCourt() { return court; }
    public boolean isAce() { return !isMajor() && number == 1; }
    public List<Pip> getPips() { return pips; }
}
