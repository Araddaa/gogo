package com.gogo.model;

/** 카드 그림 선택은 한 판의 덱·방향·해석과 별도로 세션에 보관한다. */
public enum TarotArtStyle {
    CLASSIC("classic", "클래식", "남색과 금빛의 여행", "/assets/images/tarot"),
    CUTE("cute", "귀여운", "포근한 작은 친구들", "/assets/images/tarot/cute");

    public static final String SESSION_KEY = "tarotArtStyle";
    private final String id, label, description, imageDirectory;

    TarotArtStyle(String id, String label, String description, String imageDirectory) {
        this.id = id;
        this.label = label;
        this.description = description;
        this.imageDirectory = imageDirectory;
    }

    public String getId() { return id; }
    public String getLabel() { return label; }
    public String getDescription() { return description; }
    public String getImageDirectory() { return imageDirectory; }
    /** 고정된 예시 그림으로, 이번 판에 뽑은 카드와 관계없다. */
    public String getPreviewImagePath() { return imageDirectory + "/M00.jpg"; }

    public static TarotArtStyle fromParameter(String id) {
        if ("classic".equals(id)) return CLASSIC;
        if ("cute".equals(id)) return CUTE;
        throw new IllegalArgumentException("카드 그림을 다시 선택해 주세요.");
    }

    public static TarotArtStyle fromSession(Object stored) {
        return stored instanceof TarotArtStyle style ? style : CLASSIC;
    }
}
