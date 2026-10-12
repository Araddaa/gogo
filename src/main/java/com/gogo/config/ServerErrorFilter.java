package com.gogo.config;

import jakarta.servlet.*;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;

/**
 * Records requests that finish with a 5xx status in {@link ServerErrorLog}.
 * An exception passing through is not recorded here: another filter may still turn it into a normal response
 * (ApiFilter maps ApiException to 401/403/…). A real uncaught exception is recorded by ErrorServlet.
 */
@WebFilter("/*")
public class ServerErrorFilter implements Filter {
    @Override public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain) throws IOException, ServletException {
        chain.doFilter(request, response);
        if (!(request instanceof HttpServletRequest req) || !(response instanceof HttpServletResponse resp)) return;
        // Opening /errors/500 directly only previews the error page; it is not a server fault.
        if (resp.getStatus() >= 500 && !req.getRequestURI().startsWith(req.getContextPath() + "/errors/"))
            ServerErrorLog.record(req, resp.getStatus(), req.getRequestURI(), null);
    }
}
