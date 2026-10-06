package com.gogo.controller;
import com.gogo.config.*;
import com.gogo.repository.TravelRepository;
import com.gogo.service.RoutePlaceService;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.sql.SQLException;
import java.util.Map;
@WebServlet("/api/place-search")
public class PlaceSearchServlet extends HttpServlet{
    @Override protected void doGet(HttpServletRequest req,HttpServletResponse resp)throws IOException{
        String query=req.getParameter("q");
        // Fail invalid queries without loading the remote catalog.
        RoutePlaceService.search(java.util.List.of(),query);
        try{Database.initialize();var items=RoutePlaceService.search(new TravelRepository().places(),query).stream().map(RoutePlaceService::candidate).toList();resp.getWriter().write(Json.GSON.toJson(Map.of("items",items,"limit",20)));}catch(SQLException e){ApiFilter.databaseError(resp,e);}
    }
}
