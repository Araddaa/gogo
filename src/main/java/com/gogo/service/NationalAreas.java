package com.gogo.service;

import com.gogo.config.Json;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Stable travel-area identifiers. Labels are travel regions, not a live administrative registry. */
public final class NationalAreas {
    public record Area(String code, String name, double mapX, double mapY) {}
    public static final List<Area> ALL;
    static {
        var stream = NationalAreas.class.getResourceAsStream("/mapping/provinces.json");
        if (stream == null) throw new IllegalStateException("Missing national travel areas");
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            ALL = List.of(Json.GSON.fromJson(reader, Area[].class));
        } catch (java.io.IOException e) { throw new ExceptionInInitializerError(e); }
    }
    public static String normalize(String code) {
        return switch (code) { case "42" -> "51"; case "45" -> "52"; default -> code; };
    }
    public static boolean contains(String code) { return ALL.stream().anyMatch(a -> a.code().equals(code)); }
    public static String name(String code) { return ALL.stream().filter(a -> a.code().equals(normalize(code))).findFirst().orElseThrow().name(); }
    public static boolean validCoordinates(double latitude, double longitude) {
        return Double.isFinite(latitude) && Double.isFinite(longitude)
            && latitude >= 33 && latitude <= 38.7 && longitude >= 124.5 && longitude <= 132;
    }
    private NationalAreas() {}
}