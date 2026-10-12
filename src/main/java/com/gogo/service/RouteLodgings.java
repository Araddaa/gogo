package com.gogo.service;

import com.gogo.config.ApiException;
import com.google.gson.JsonObject;
import jakarta.servlet.http.HttpSession;
import java.util.*;

/**
 * 여행 루트에서 고른 숙소를 세션에 둔다 (출발지 routeOrigin과 같은 방식, DB에 저장하지 않는다).
 * 화면은 숙소 번호(contentId)만 보내고, 이름·좌표는 서버가 관광공사에서 받아 보여준 목록(offers)에서만 가져온다.
 *   routeLodgingOffers : contentId → 숙소 (최근에 보여준 것)
 *   routeLodgings      : {"1": {contentId, name, address, tel, lat, lng}, ...}  1 = 1일차 밤
 */
public final class RouteLodgings {
    public static final String CHOSEN = "routeLodgings", OFFERS = "routeLodgingOffers";
    private static final int MAX_NIGHT = 3, MAX_OFFERS = 300;

    /** 화면에 보여준 숙소를 기억해 둔다. 고를 때는 이 목록에 있는 숙소만 받는다. */
    @SuppressWarnings("unchecked")
    public static void remember(HttpSession session, List<LodgingService.Lodging> shown) {
        synchronized (session) {
            Map<String, LodgingService.Lodging> offers = session.getAttribute(OFFERS) instanceof LinkedHashMap<?, ?> m
                ? (LinkedHashMap<String, LodgingService.Lodging>) m : new LinkedHashMap<>();
            for (var l : shown) { offers.remove(l.contentId()); offers.put(l.contentId(), l); }
            for (var it = offers.keySet().iterator(); offers.size() > MAX_OFFERS && it.hasNext(); ) { it.next(); it.remove(); }
            session.setAttribute(OFFERS, offers);
        }
    }

    public static void choose(HttpSession session, String nightText, String contentId) {
        int night = night(nightText);
        synchronized (session) {
            LodgingService.Lodging l = session.getAttribute(OFFERS) instanceof Map<?, ?> offers && offers.get(contentId) instanceof LodgingService.Lodging found ? found : null;
            if (l == null) throw new ApiException(400, "숙소 목록이 만료됐어요. 숙소를 다시 찾아서 골라주세요.");
            JsonObject chosen = chosen(session);
            chosen = chosen == null ? new JsonObject() : chosen.deepCopy();
            JsonObject o = new JsonObject();
            o.addProperty("contentId", l.contentId()); o.addProperty("name", l.name()); o.addProperty("address", l.address());
            o.addProperty("tel", l.tel()); o.addProperty("lat", l.lat()); o.addProperty("lng", l.lng());
            chosen.add(String.valueOf(night), o);
            session.setAttribute(CHOSEN, chosen);
        }
    }

    public static void clear(HttpSession session, String nightText) {
        int night = night(nightText);
        synchronized (session) {
            JsonObject chosen = chosen(session);
            if (chosen == null) return;
            chosen = chosen.deepCopy();
            chosen.remove(String.valueOf(night));
            if (chosen.size() == 0) session.removeAttribute(CHOSEN); else session.setAttribute(CHOSEN, chosen);
        }
    }

    public static JsonObject chosen(HttpSession session) {
        return session.getAttribute(CHOSEN) instanceof JsonObject o ? o : null;
    }

    /** Resolve shared-room selections from server-issued offers, not client coordinates. */
    public static JsonObject offered(HttpSession session, String contentId) {
        synchronized (session) {
            if (!(session.getAttribute(OFFERS) instanceof Map<?, ?> offers)
                || !(offers.get(contentId) instanceof LodgingService.Lodging l))
                throw new ApiException(400, "숙소 목록이 만료됐어요. 다시 검색해주세요.");
            var o = new JsonObject();
            o.addProperty("contentId", l.contentId()); o.addProperty("name", l.name());
            o.addProperty("address", l.address()); o.addProperty("tel", l.tel());
            o.addProperty("latitude", l.lat()); o.addProperty("longitude", l.lng());
            if (l.imageUrl() != null) o.addProperty("imageUrl", l.imageUrl());
            return o;
        }
    }

    private static int night(String text) {
        try {
            int n = Integer.parseInt(Objects.toString(text, ""));
            if (n >= 1 && n <= MAX_NIGHT) return n;
        } catch (NumberFormatException ignored) { }
        throw new ApiException(400, "몇 번째 밤의 숙소인지 확인해주세요.");
    }

    private RouteLodgings() { }
}
