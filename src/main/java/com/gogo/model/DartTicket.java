package com.gogo.model;

import java.io.Serializable;
import java.util.Locale;

/** 다트 한 발의 결과. 꽂힌 곳이 여행 가능한 시·군·구면 고를 수 있는 여행 티켓이 된다. JSP에서 EL로 읽는다. */
public final class DartTicket implements Serializable {
    private static final long serialVersionUID = 1L;
    private final int number;
    private final boolean hit;
    private final String code, label, provinceCode, provinceName, reason, message;
    private final double x, y, latitude, longitude;

    public DartTicket(int number, boolean hit, String code, String label, String provinceCode, String provinceName,
                      String reason, String message, double x, double y, double latitude, double longitude) {
        this.number = number; this.hit = hit; this.code = code; this.label = label; this.provinceCode = provinceCode; this.provinceName = provinceName;
        this.reason = reason; this.message = message; this.x = x; this.y = y; this.latitude = latitude; this.longitude = longitude;
    }

    public int getNumber() { return number; }
    public boolean isHit() { return hit; }
    public String getCode() { return code; }
    public String getLabel() { return label; }
    public String getProvinceCode() { return provinceCode; }
    public String getProvinceName() { return provinceName; }
    /** 빗나간 이유 한 단어 (바다, 휴전선 너머, 국경 너머, 조건 밖). 맞았으면 null. */
    public String getReason() { return reason; }
    public String getMessage() { return message; }
    public double getX() { return x; }
    public double getY() { return y; }
    public double getLatitude() { return latitude; }
    public double getLongitude() { return longitude; }
    public String getCoordinates() { return String.format(Locale.ROOT, "%.4f°N %.4f°E", latitude, longitude); }
    public String getMapUrl() {
        return String.format(Locale.ROOT, "https://map.kakao.com/link/map/%s,%.6f,%.6f",
            java.net.URLEncoder.encode(label == null ? "다트 지점" : label, java.nio.charset.StandardCharsets.UTF_8).replace("+", "%20"), latitude, longitude);
    }
}
