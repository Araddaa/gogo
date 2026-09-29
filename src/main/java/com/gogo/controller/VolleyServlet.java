package com.gogo.controller;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;

/**
 * 숨은 게임 "감귤 배구" (피카츄 배구 오마주). 메뉴에는 없고 이스터 에그(easter.js)로만 들어온다.
 * 경기는 브라우저 캔버스에서 돌고, 이 서블릿은 JSP 화면만 내준다.
 */
@WebServlet("/volley")
public class VolleyServlet extends HttpServlet {
    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        response.setHeader("X-Robots-Tag", "noindex");
        request.getRequestDispatcher("/WEB-INF/views/volley.jsp").forward(request, response);
    }
}
