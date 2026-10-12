package com.gogo.controller;

import com.gogo.config.Json;
import com.gogo.config.ServerErrorLog;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;

/** Container errors and directly viewable error pages share the same rendering path. */
@WebServlet("/errors/*")
public class ErrorServlet extends HttpServlet {
    @Override
    protected void service(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        if (request.getDispatcherType() == DispatcherType.ERROR) {
            // An error can originate from POST, PUT, etc.; do not reject the error dispatch itself.
            Object value = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
            // Jetty can reject protected paths before populating the Servlet error attributes.
            int status = value instanceof Integer number ? number : response.getStatus();
            if (status < 400 || status > 599) status = 500;
            // An uncaught exception reached the container: this is the definitive 500 for the developer page.
            if (request.getAttribute(RequestDispatcher.ERROR_EXCEPTION) instanceof Throwable error)
                ServerErrorLog.record(request, status, (String) request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI), error);
            render(request, response, status);
        } else {
            super.service(request, response);
        }
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        String path = request.getPathInfo();
        int status = path != null && path.matches("/[45][0-9]{2}") ? Integer.parseInt(path.substring(1)) : 404;
        render(request, response, status);
    }

    private void render(HttpServletRequest request, HttpServletResponse response, int status) throws ServletException, IOException {
        Copy copy = copyFor(status);
        response.setStatus(status);
        response.setCharacterEncoding("UTF-8");
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("X-Robots-Tag", "noindex, nofollow");

        String originalUri = (String) request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI);
        String apiRoot = request.getContextPath() + "/api";
        if (originalUri != null && (originalUri.equals(apiRoot) || originalUri.startsWith(apiRoot + "/"))) {
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write(Json.GSON.toJson(Map.of("message", copy.description(), "code", "HTTP_" + status)));
            return;
        }

        // Only curated text reaches the view: never expose exception messages, URLs or request parameters.
        response.setContentType("text/html;charset=UTF-8");
        request.setAttribute("errorStatus", status);
        request.setAttribute("errorLabel", copy.label());
        request.setAttribute("errorTitle", copy.title());
        request.setAttribute("errorSubtitle", copy.subtitle());
        request.setAttribute("errorDescription", copy.description());
        request.setAttribute("errorHint", copy.hint());
        request.setAttribute("errorStamp", copy.stamp());
        request.setAttribute("errorIcon", copy.icon());
        request.getRequestDispatcher("/WEB-INF/views/error.jsp").forward(request, response);
    }

    private record Copy(String label, String title, String subtitle, String description, String hint, String stamp, String icon) {}

    private static Copy copyFor(int status) {
        return switch (status) {
            case 400, 413, 415, 422 -> new Copy("BAD REQUEST", "여행 가방을", "다시 확인해 볼까요?",
                    "보내주신 정보를 처리할 수 없어요. 입력한 내용과 첨부한 파일을 확인한 뒤 다시 시도해 주세요.",
                    "입력 내용을 확인하고 다시 출발해 주세요.", "다시 확인해요", "ticket");
            case 401 -> new Copy("UNAUTHORIZED", "우리, 먼저", "인사하고 떠나요.",
                    "로그인이 필요한 페이지예요. 시작 화면에서 로그인한 뒤 다시 방문해 주세요.",
                    "로그인하면 나만의 여행을 보관할 수 있어요.", "로그인이 필요해요", "lock");
            case 403 -> new Copy("FORBIDDEN", "이 길은 잠시", "들어갈 수 없어요.",
                    "이 페이지에 접근할 권한이 없거나 요청을 확인할 수 없어요. 시작 화면에서 다시 이용해 주세요.",
                    "누구나 즐길 수 있는 여행 찾기는 열려 있어요.", "다른 길로 가요", "lock");
            case 404, 410 -> new Copy("NOT FOUND", "길을 조금", "벗어났나 봐요.",
                    "찾으시는 페이지가 사라졌거나 주소가 바뀌었어요. 괜찮아요, 새로운 여행은 여기서 시작하면 되니까요.",
                    "주소를 직접 입력했다면 한 번 더 확인해 주세요.", "잠깐, 길을 잃었어요", "compass");
            case 405 -> new Copy("METHOD NOT ALLOWED", "이 길로는", "출발할 수 없어요.",
                    "이 페이지에서는 요청하신 작업을 진행할 수 없어요. 시작 화면에서 원하는 메뉴를 다시 선택해 주세요.",
                    "아래 버튼으로 안전하게 돌아갈 수 있어요.", "출발점을 바꿔요", "sign");
            case 408, 504 -> new Copy("REQUEST TIMEOUT", "기다림이 조금", "길어졌네요.",
                    "응답을 기다리는 시간이 초과됐어요. 잠시 후 시작 화면에서 다시 이용해 주세요.",
                    "저장 중이었다면 보관함에서 먼저 확인해 주세요.", "한 템포 쉬어가요", "clock");
            case 409 -> new Copy("CONFLICT", "여행 정보가", "조금 달라졌어요.",
                    "이전 화면의 정보와 현재 상태가 맞지 않아요. 시작 화면에서 최신 내용을 확인하고 다시 시도해 주세요.",
                    "게임 결과가 만료됐다면 새 게임을 시작해 주세요.", "새롭게 출발해요", "ticket");
            case 429 -> new Copy("TOO MANY REQUESTS", "우리 잠깐", "쉬었다 갈까요?",
                    "짧은 시간에 요청이 많이 도착했어요. 잠시 기다린 뒤 다시 이용해 주세요.",
                    "잠깐 쉬어간 뒤 한 번만 다시 시도해 주세요.", "쉼표가 필요해요", "clock");
            case 503 -> new Copy("SERVICE UNAVAILABLE", "다음 여행을 위해", "잠시 쉬어가요.",
                    "지금은 서비스에 연결하기 어려워요. 잠시 후 다시 방문해 주시면 여행을 이어갈 수 있어요.",
                    "저장 중이었다면 연결 후 보관함을 확인해 주세요.", "잠시 정차 중", "pause");
            case 500, 502 -> new Copy("SERVER ERROR", "여행길에 잠깐", "문제가 생겼어요.",
                    "요청을 처리하는 중 문제가 발생했어요. 잠시 후 시작 화면에서 다시 시도해 주세요.",
                    "저장 중이었다면 다시 저장하기 전에 보관함을 확인해 주세요.", "잠깐 정비 중", "repair");
            default -> new Copy(status >= 500 ? "SERVER ERROR" : "REQUEST ERROR", "여기서 잠깐", "멈춰야 할 것 같아요.",
                    "요청을 정상적으로 처리하지 못했어요. 시작 화면으로 돌아가 여행을 다시 이어가 주세요.",
                    "같은 문제가 계속되면 잠시 후 다시 이용해 주세요.", "다시 출발해요", "sign");
        };
    }
}
