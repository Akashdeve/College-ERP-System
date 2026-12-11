package com.cit.erp.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.nio.charset.StandardCharsets;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Every API call needs a signed-in session, except signing in itself and reading the
 * public settings (college name and logo) that the login screen shows.
 */
public class AuthInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        String path = request.getRequestURI();
        String method = request.getMethod();
        if (method.equals("OPTIONS")) return true;
        if (method.equals("POST") && path.equals("/api/auth/login")) return true;
        if (method.equals("GET") && path.equals("/api/settings")) return true;

        HttpSession session = request.getSession(false);
        if (SessionUser.get(session) != null) return true;

        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json;charset=UTF-8");
        response.getOutputStream().write("{\"success\":false,\"error\":\"Please sign in again.\"}".getBytes(StandardCharsets.UTF_8));
        return false;
    }
}
