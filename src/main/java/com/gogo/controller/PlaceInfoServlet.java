package com.gogo.controller;

import com.gogo.config.*;
import com.gogo.repository.PlaceFoodInfoRepository;
import com.gogo.service.PlaceFoodInfoService;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.sql.SQLException;
import java.time.Clock;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;

/** 상세 창의 음식점 메뉴·영업 정보. 관광공사 음식점이 아니거나 정보가 없으면 available=false. */
@WebServlet("/api/place-info")
public class PlaceInfoServlet extends HttpServlet {
    private volatile PlaceFoodInfoService food;

    private PlaceFoodInfoService food() throws IOException {
        if (food == null) synchronized (this) {
            if (food == null) food = new PlaceFoodInfoService(new PlaceFoodInfoRepository(), PlaceFoodInfoService.tourApi(Database.settings().get("TOUR_API_KEY")), Clock.systemUTC());
        }
        return food;
    }

    @Override protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        long placeId;
        try { placeId = Long.parseLong(String.valueOf(req.getParameter("placeId"))); if (placeId < 1) throw new NumberFormatException(); }
        catch (NumberFormatException e) { throw new ApiException(400, "여행지를 확인해주세요."); }
        try {
            Database.initialize();
            var info = food().lookup(placeId).filter(value -> !value.empty());
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("available", info.isPresent());
            info.ifPresent(value -> {
                out.put("firstMenu", value.firstMenu()); out.put("treatMenu", value.treatMenu());
                out.put("openTime", value.openTime()); out.put("restDate", value.restDate());
                out.put("phone", value.phone()); out.put("packing", value.packing());
                out.put("parking", value.parking()); out.put("reservation", value.reservation());
                out.put("checkedOn", value.fetchedAt().atZone(ZoneId.of("Asia/Seoul")).toLocalDate().toString());
            });
            resp.getWriter().write(Json.GSON.toJson(out));
        } catch (SQLException e) { ApiFilter.databaseError(resp, e); }
    }
}
