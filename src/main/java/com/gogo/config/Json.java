package com.gogo.config;

import com.google.gson.*;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;

public final class Json {
    public static final Gson GSON = new GsonBuilder().serializeNulls().create();
    public static JsonObject body(HttpServletRequest request) throws IOException {
        if (request.getContentType() == null || !request.getContentType().toLowerCase(java.util.Locale.ROOT).startsWith("application/json"))
            throw new ApiException(415, "JSON 형식으로 요청해 주세요.");
        StringBuilder data = new StringBuilder();
        char[] chunk = new char[2048];
        for (int count; (count = request.getReader().read(chunk)) != -1;) {
            data.append(chunk, 0, count);
            if (data.length() > 32768) throw new ApiException(413, "요청이 너무 큽니다.");
        }
        try { return JsonParser.parseString(data.toString()).getAsJsonObject(); }
        catch (RuntimeException e) { throw new ApiException(400, "요청 형식을 확인해 주세요."); }
    }
    public static String string(JsonObject value, String key, String fallback) {
        if (!value.has(key) || value.get(key).isJsonNull()) return fallback;
        if (!value.get(key).isJsonPrimitive() || !value.get(key).getAsJsonPrimitive().isString()) throw new ApiException(400, "문자열 필드를 확인해 주세요: " + key);
        String result = value.get(key).getAsString();
        if (result.length() > 256) throw new ApiException(400, "입력값이 너무 깁니다.");
        return result;
    }
    public static JsonObject object(JsonObject value, String key) {
        if (!value.has(key) || value.get(key).isJsonNull()) return new JsonObject();
        if (!value.get(key).isJsonObject()) throw new ApiException(400, "객체 필드를 확인해 주세요: " + key);
        return value.getAsJsonObject(key);
    }
    public static long positiveId(JsonObject value, String key) {
        try {
            var number = value.get(key);
            if (number == null || !number.isJsonPrimitive() || !number.getAsJsonPrimitive().isNumber()) throw new IllegalArgumentException();
            long result = number.getAsBigDecimal().longValueExact();
            if (result < 1) throw new IllegalArgumentException();
            return result;
        } catch (RuntimeException e) { throw new ApiException(400, "올바른 지역 또는 항목을 선택해 주세요."); }
    }
    private Json() { }
}
