package com.cit.erp.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Activity log: who changed what, with the old value and the new value. */
public final class AuditService {
    private final Db db;

    public AuditService(Db db) {
        this.db = db;
    }

    public void log(Actor actor, String action, String subject, String detail) {
        db.exec("INSERT INTO audit_log (at, actor_id, actor_name, actor_role, action, subject, detail)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?)",
                V.now(),
                actor == null ? "" : V.s(actor.identifier()),
                actor == null ? "" : V.s(actor.name()),
                actor == null ? "" : V.s(actor.role()),
                action,
                V.s(subject),
                V.s(detail));
    }

    public List<Map<String, Object>> list(Map<String, ?> filters) {
        List<String> where = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        if (V.truthy(V.get(filters, "actor_id"))) {
            where.add("actor_id = ?");
            params.add(V.text(filters.get("actor_id")));
        }
        if (V.truthy(V.get(filters, "action"))) {
            where.add("action LIKE ?");
            params.add(V.text(filters.get("action")).trim() + "%");
        }
        if (V.truthy(V.get(filters, "search"))) {
            where.add("(subject LIKE ? OR detail LIKE ? OR actor_name LIKE ?)");
            String term = "%" + V.text(filters.get("search")).trim() + "%";
            params.add(term);
            params.add(term);
            params.add(term);
        }
        long requested = V.l(V.get(filters, "limit"));
        long limit = Math.min(Math.max(requested == 0 ? 200 : requested, 1), 1000);
        return db.query("SELECT id, at, actor_id, actor_name, actor_role, action, subject, detail FROM audit_log "
                + (where.isEmpty() ? "" : "WHERE " + String.join(" AND ", where))
                + " ORDER BY id DESC LIMIT " + limit, params.toArray());
    }
}
