package com.gogo.controller;
import com.gogo.config.Database;
import com.gogo.repository.ReviewRepository;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.sql.SQLException;
@WebServlet("/review-photos/*")
public class ReviewPhotoServlet extends HttpServlet {
    @Override protected void doGet(HttpServletRequest req,HttpServletResponse resp)throws IOException{
        resp.setHeader("Cache-Control","no-store");resp.setHeader("X-Content-Type-Options","nosniff");
        long id;try{String path=req.getPathInfo();if(path==null||!path.matches("/[0-9]{1,18}"))throw new NumberFormatException();id=Long.parseLong(path.substring(1));if(id<1)throw new NumberFormatException();}catch(NumberFormatException e){resp.sendError(404);return;}
        try{Database.initialize();byte[] photo=new ReviewRepository().photo(id);if(photo==null){resp.sendError(404);return;}resp.setContentType("image/jpeg");resp.setContentLength(photo.length);resp.getOutputStream().write(photo);}catch(SQLException e){resp.sendError(503);}
    }
}
