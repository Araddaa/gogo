package com.gogo.model;
import java.util.List;
/** contentTypeId: 한국관광공사 콘텐츠 유형(12 관광지, 14 문화시설, 28 레포츠, 38 쇼핑, 39 음식점). 다른 출처는 null. */
public record Place(long placeId, long regionId, String regionName, String provinceCode, String provinceName,
                    String name, String address, double latitude, double longitude,
                    String sourceCode, String externalId, String tagMappingVersion, List<String> themes, String contentTypeId,
                    String imageUrl, String imageCopyrightCode) {
    /** 음식점·카페 (관광공사 음식점 유형). 추천 목록이 식당으로만 채워지지 않게 따로 센다. */
    public boolean eatery() { return "39".equals(contentTypeId); }
}
