package com.cit.erp.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public final class StaffService {
    private final Db db;
    private final AuditService audit;

    public StaffService(Db db, AuditService audit) {
        this.db = db;
        this.audit = audit;
    }

    public List<String> subjectsOf(Object staffId) {
        return db.query("SELECT subject_name FROM staff_subjects WHERE staff_id = ?"
                        + " ORDER BY subject_name COLLATE NOCASE", V.n(staffId))
                .stream().map(r -> (String) r.get("subject_name")).collect(Collectors.toList());
    }

    /** Replaces a staff member's subject list with exactly the given subjects. */
    public void setSubjects(Object staffId, List<String> subjects) {
        db.txRun(() -> {
            db.exec("DELETE FROM staff_subjects WHERE staff_id = ?", V.n(staffId));
            for (String name : subjects) {
                db.exec("INSERT OR IGNORE INTO staff_subjects (staff_id, subject_name) VALUES (?, ?)", V.n(staffId), name);
            }
        });
    }

    public List<Map<String, Object>> list(Map<String, ?> filters) {
        List<String> where = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        if (V.truthy(V.get(filters, "batch_id"))) { where.add("sf.assigned_batch_id = ?"); params.add(V.n(filters.get("batch_id"))); }
        if (V.truthy(V.get(filters, "study_year_id"))) { where.add("sf.assigned_year_id = ?"); params.add(V.n(filters.get("study_year_id"))); }
        if (V.truthy(V.get(filters, "section_id"))) { where.add("sf.assigned_section_id = ?"); params.add(V.n(filters.get("section_id"))); }
        if (V.truthy(V.get(filters, "search"))) {
            where.add("(sf.staff_name LIKE ? OR sf.designation LIKE ? OR sf.subject_name LIKE ?)");
            String term = "%" + V.text(filters.get("search")).trim() + "%";
            params.add(term);
            params.add(term);
            params.add(term);
        }

        List<Map<String, Object>> rows = db.query(
                "SELECT sf.*, sf.assigned_batch_id AS batch_id, sf.assigned_year_id AS study_year_id,"
                        + " sf.assigned_section_id AS section_id, b.name AS batch_name, y.year_name, s.section_name"
                        + " FROM staff sf"
                        + " LEFT JOIN batches b ON b.id = sf.assigned_batch_id"
                        + " LEFT JOIN study_years y ON y.id = sf.assigned_year_id"
                        + " LEFT JOIN sections s ON s.id = sf.assigned_section_id"
                        + (where.isEmpty() ? "" : " WHERE " + String.join(" AND ", where))
                        + " ORDER BY sf.id DESC", params.toArray());

        for (Map<String, Object> row : rows) {
            row.remove("pin_hash"); // the login PIN hash never leaves the server
            row.put("subjects", subjectsOf(row.get("id")));
        }
        return rows;
    }

    public Map<String, Object> add(Map<String, Object> payload, Actor actor) {
        String staffName = V.trim(V.get(payload, "staff_name"));
        String designation = V.trim(V.get(payload, "designation"));
        if (staffName.isEmpty()) throw new ErpException("Staff name is required");
        if (designation.isEmpty()) throw new ErpException("Designation is required");

        List<String> subjects = V.splitSubjects(payload.get("subject_name"));
        String stamp = V.now();

        return db.tx(() -> {
            long id = db.insert("INSERT INTO staff (staff_id, staff_name, designation, dob, phone, email,"
                            + " department_name, subject_name, notes, status, assigned_batch_id, assigned_year_id,"
                            + " assigned_section_id, created_at, updated_at)"
                            + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    V.trim(payload.get("staff_id")), staffName, designation, V.trim(payload.get("dob")),
                    V.trim(payload.get("phone")), V.trim(payload.get("email")),
                    V.trim(payload.get("department_name")), String.join(", ", subjects),
                    V.trim(payload.get("notes")), V.s(payload.get("status"), "Active").trim(),
                    optionalId(payload.get("batch_id")), optionalId(payload.get("study_year_id")),
                    optionalId(payload.get("section_id")), stamp, stamp);

            setSubjects(id, subjects);
            audit.log(actor, "staff.add", staffName, "Subjects: " + (subjects.isEmpty() ? "-" : String.join(", ", subjects)));

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("success", true);
            result.put("id", id);
            return result;
        });
    }

    public Map<String, Object> update(Map<String, Object> payload, Actor actor) {
        if (!V.truthy(V.get(payload, "id"))) throw new ErpException("Staff id is required");

        List<String> subjects = V.splitSubjects(payload.get("subject_name"));
        Object id = V.n(payload.get("id"));

        return db.tx(() -> {
            Map<String, Object> existing = db.one("SELECT staff_name FROM staff WHERE id = ?", id);
            String beforeName = existing == null ? null : (String) existing.get("staff_name");
            List<String> beforeSubjects = existing == null ? null : subjectsOf(id);

            db.exec("UPDATE staff SET staff_id = ?, staff_name = ?, designation = ?, dob = ?, phone = ?, email = ?,"
                            + " department_name = ?, subject_name = ?, notes = ?, status = ?, assigned_batch_id = ?,"
                            + " assigned_year_id = ?, assigned_section_id = ?, updated_at = ? WHERE id = ?",
                    V.trim(payload.get("staff_id")), V.trim(payload.get("staff_name")), V.trim(payload.get("designation")),
                    V.trim(payload.get("dob")), V.trim(payload.get("phone")), V.trim(payload.get("email")),
                    V.trim(payload.get("department_name")), String.join(", ", subjects),
                    V.trim(payload.get("notes")), V.s(payload.get("status"), "Active").trim(),
                    optionalId(payload.get("batch_id")), optionalId(payload.get("study_year_id")),
                    optionalId(payload.get("section_id")), V.now(), id);

            if (existing != null && !sortKey(beforeSubjects).equals(sortKey(subjects))) {
                audit.log(actor, "staff.subjects", beforeName,
                        (beforeSubjects.isEmpty() ? "-" : String.join(", ", beforeSubjects)) + " → "
                                + (subjects.isEmpty() ? "-" : String.join(", ", subjects)));
            }
            setSubjects(id, subjects);
            return StudentService.ok();
        });
    }

    public Map<String, Object> delete(Object id, Actor actor) {
        return db.tx(() -> {
            Map<String, Object> existing = db.one("SELECT staff_name FROM staff WHERE id = ?", V.n(id));
            if (existing != null) audit.log(actor, "staff.delete", (String) existing.get("staff_name"), "Removed from Staff Details");
            db.exec("DELETE FROM staff_subjects WHERE staff_id = ?", V.n(id));
            db.exec("DELETE FROM staff WHERE id = ?", V.n(id));
            return StudentService.ok();
        });
    }

    private static Object optionalId(Object v) {
        return V.truthy(v) ? V.n(v) : null;
    }

    private static String sortKey(List<String> list) {
        return list.stream().map(String::toUpperCase).sorted().collect(Collectors.joining("|"));
    }
}
