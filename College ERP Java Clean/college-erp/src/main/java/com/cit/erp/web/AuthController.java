package com.cit.erp.web;

import com.cit.erp.core.Actor;
import com.cit.erp.core.ErpCore;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final ErpCore core;

    public AuthController(ErpCore core) {
        this.core = core;
    }

    @PostMapping("/login")
    public Map<String, Object> login(@RequestBody Map<String, Object> payload, HttpServletRequest request) {
        Map<String, Object> result = core.auth.authenticate(payload);
        @SuppressWarnings("unchecked")
        Map<String, Object> user = (Map<String, Object>) result.get("user");

        // A fresh session id on every sign-in (protects against session fixation).
        HttpSession old = request.getSession(false);
        if (old != null) old.invalidate();
        HttpSession session = request.getSession(true);
        session.setAttribute(SessionUser.KEY, user);

        Actor actor = Actor.of(user);
        core.audit.log(actor, "login", actor.identifier(), "Signed in");
        return result;
    }

    @PostMapping("/logout")
    public Map<String, Object> logout(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) session.invalidate();
        Map<String, Object> ok = new LinkedHashMap<>();
        ok.put("success", true);
        return ok;
    }

    @PostMapping("/verify-pin")
    public Map<String, Object> verifyPin(@RequestBody Map<String, Object> payload) {
        return core.auth.verifyStaffPin(payload);
    }

    @PostMapping("/reset-pin")
    public Map<String, Object> resetPin(@RequestBody Map<String, Object> payload) {
        return core.auth.resetLoginPin(payload);
    }
}
