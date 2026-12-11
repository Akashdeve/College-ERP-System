package com.cit.erp.core;

import java.util.Map;

/** The signed-in person an action is recorded against in the activity log. */
public record Actor(String identifier, String name, String role) {

    public static Actor of(Map<String, Object> user) {
        if (user == null) return null;
        return new Actor(V.s(user.get("identifier")), V.s(user.get("name")), V.s(user.get("role")));
    }
}
