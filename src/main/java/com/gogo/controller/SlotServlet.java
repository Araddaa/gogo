package com.gogo.controller;

import com.gogo.config.Json;
import com.gogo.service.SlotMachine;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.UUID;

/** 여행 슬롯 페이지. 릴을 돌리는 요청은 /api/slot 이다. */
@WebServlet("/slot")
public class SlotServlet extends HttpServlet {
    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        HttpSession session = req.getSession();
        if (session.getAttribute("csrfToken") == null) session.setAttribute("csrfToken", UUID.randomUUID().toString());
        req.setAttribute("csrf", session.getAttribute("csrfToken"));
        req.setAttribute("catalogJson", Json.GSON.toJson(SlotMachine.catalog()).replace("<", "\\u003c"));
        resp.setHeader("Cache-Control", "no-store");
        req.getRequestDispatcher("/WEB-INF/views/slot.jsp").forward(req, resp);
    }
}
