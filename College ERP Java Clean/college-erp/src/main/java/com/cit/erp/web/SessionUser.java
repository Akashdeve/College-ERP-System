package com.cit.erp.web;

import com.cit.erp.core.Actor;
import jakarta.servlet.http.HttpSession;
import java.util.Map;

/** The signed-in person, kept in the server-side session after login. */
final class SessionUser {
    static final String KEY = "erpUser";

    private SessionUser() {}

    @SuppressWarnings("unchecked")
    static Map<String, Object> get(HttpSession session) {
        return session == null ? null : (Map<String, Object>) session.getAttribute(KEY);
    }

    static Actor actor(HttpSession session) {
        return Actor.of(get(session));
    }
}
