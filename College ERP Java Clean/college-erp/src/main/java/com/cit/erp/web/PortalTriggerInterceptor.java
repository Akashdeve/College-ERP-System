package com.cit.erp.web;

import com.cit.erp.core.ErpCore;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Arrays;
import java.util.List;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * After a successful save of anything the student portal shows, schedules a portal sync
 * (several quick saves become one sync).
 */
public class PortalTriggerInterceptor implements HandlerInterceptor {
    private static final List<String> SYNCED = Arrays.asList(
            "/api/students", "/api/staff", "/api/attendance", "/api/timetable",
            "/api/exams", "/api/dues", "/api/settings");

    private final ErpCore core;

    public PortalTriggerInterceptor(ErpCore core) {
        this.core = core;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        if (ex != null || request.getMethod().equals("GET") || response.getStatus() >= 400) return;
        String path = request.getRequestURI();
        for (String prefix : SYNCED) {
            if (path.equals(prefix) || path.startsWith(prefix + "/")) {
                core.portal.scheduleSync();
                return;
            }
        }
    }
}
