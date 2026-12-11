package com.cit.erp.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class StudentService {
    private static final String INSERT = "INSERT INTO students ("
            + "batch_id, study_year_id, section_id, register_no, student_name, phone, email, dob,"
            + " gender, address, parent_name, parent_phone, admission_no, blood_group, status, custom_fields_json,"
            + " created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";

    private static final String UPDATE = "UPDATE students SET batch_id = ?, study_year_id = ?, section_id = ?,"
            + " register_no = ?, student_name = ?, phone = ?, email = ?, dob = ?, gender = ?, address = ?,"
            + " parent_name = ?, parent_phone = ?, admission_no = ?, blood_group = ?, status = ?,"
            + " custom_fields_json = ?, updated_at = ? WHERE id = ?";

    private final Db db;

    public StudentService(Db db) {
        this.db = db;
    }

    public List<Map<String, Object>> list(Map<String, ?> filters) {
        List<String> where = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        if (V.truthy(V.get(filters, "batch_id"))) { where.add("st.batch_id = ?"); params.add(V.n(filters.get("batch_id"))); }
        if (V.truthy(V.get(filters, "study_year_id"))) { where.add("st.study_year_id = ?"); params.add(V.n(filters.get("study_year_id"))); }
        if (V.truthy(V.get(filters, "section_id"))) { where.add("st.section_id = ?"); params.add(V.n(filters.get("section_id"))); }
        if (V.truthy(V.get(filters, "search"))) {
            where.add("(st.student_name LIKE ? OR st.register_no LIKE ?)");
            String term = "%" + V.text(filters.get("search")).trim() + "%";
            params.add(term);
            params.add(term);
        }

        List<Map<String, Object>> rows = db.query(
                "SELECT st.*, b.name AS batch_name, y.year_name, s.section_name"
                        + " FROM students st"
                        + " JOIN batches b ON b.id = st.batch_id"
                        + " JOIN study_years y ON y.id = st.study_year_id"
                        + " JOIN sections s ON s.id = st.section_id"
                        + (where.isEmpty() ? "" : " WHERE " + String.join(" AND ", where))
                        + " ORDER BY st.register_no COLLATE NOCASE ASC", params.toArray());

        for (Map<String, Object> row : rows) {
            row.remove("pin_hash"); // the login PIN hash never leaves the server
            row.put("custom_fields", Json.parseOr((String) row.get("custom_fields_json"), new ArrayList<>()));
        }
        return rows;
    }

    public Map<String, Object> add(Map<String, Object> payload) {
        String registerNo = V.trim(V.get(payload, "register_no"));
        String studentName = V.trim(V.get(payload, "student_name"));

        if (!V.truthy(V.get(payload, "batch_id")) || !V.truthy(V.get(payload, "study_year_id"))
                || !V.truthy(V.get(payload, "section_id"))) {
            throw new ErpException("Batch, year, and section are required");
        }
        if (registerNo.isEmpty()) throw new ErpException("Register number is required");
        if (studentName.isEmpty()) throw new ErpException("Student name is required");

        String stamp = V.now();
        long id = db.insert(INSERT,
                V.n(payload.get("batch_id")), V.n(payload.get("study_year_id")), V.n(payload.get("section_id")),
                registerNo, studentName,
                V.trim(payload.get("phone")), V.trim(payload.get("email")), V.trim(payload.get("dob")),
                V.trim(payload.get("gender")), V.trim(payload.get("address")),
                V.trim(payload.get("parent_name")), V.trim(payload.get("parent_phone")),
                V.trim(payload.get("admission_no")), V.trim(payload.get("blood_group")),
                V.s(payload.get("status"), "Active").trim(),
                customFieldsJson(payload), stamp, stamp);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("id", id);
        return result;
    }

    public Map<String, Object> update(Map<String, Object> payload) {
        if (!V.truthy(V.get(payload, "id"))) throw new ErpException("Student id is required");
        String registerNo = V.trim(payload.get("register_no"));
        String studentName = V.trim(payload.get("student_name"));
        if (registerNo.isEmpty()) throw new ErpException("Register number is required");
        if (studentName.isEmpty()) throw new ErpException("Student name is required");

        db.exec(UPDATE,
                V.n(payload.get("batch_id")), V.n(payload.get("study_year_id")), V.n(payload.get("section_id")),
                registerNo, studentName,
                V.trim(payload.get("phone")), V.trim(payload.get("email")), V.trim(payload.get("dob")),
                V.trim(payload.get("gender")), V.trim(payload.get("address")),
                V.trim(payload.get("parent_name")), V.trim(payload.get("parent_phone")),
                V.trim(payload.get("admission_no")), V.trim(payload.get("blood_group")),
                V.s(payload.get("status"), "Active").trim(),
                customFieldsJson(payload), V.now(), V.n(payload.get("id")));
        return ok();
    }

    public Map<String, Object> delete(Object id) {
        db.exec("DELETE FROM students WHERE id = ?", V.n(id));
        return ok();
    }

    /**
     * Excel import. One transaction for the whole file. Rows are matched to existing students by
     * register number (updated in place); anything new is inserted. Every row goes into the
     * batch/year/section chosen on screen before the import.
     */
    public Map<String, Object> bulkImport(Map<String, Object> payload) {
        long batchId = V.l(V.get(payload, "batch_id"));
        long studyYearId = V.l(V.get(payload, "study_year_id"));
        long sectionId = V.l(V.get(payload, "section_id"));
        List<Object> rows = V.list(V.get(payload, "rows"));

        if (batchId == 0 || studyYearId == 0 || sectionId == 0) {
            throw new ErpException("Select batch, year, and section before importing");
        }
        if (rows.isEmpty()) throw new ErpException("No rows found in the selected file");

        return db.tx(() -> {
            String stamp = V.now();
            int inserted = 0, updated = 0, skipped = 0;

            for (Object item : rows) {
                Map<String, Object> raw = V.map(item);
                String registerNo = V.trim(raw.get("register_no"));
                String studentName = V.trim(raw.get("student_name"));
                if (registerNo.isEmpty() || studentName.isEmpty()) {
                    skipped++;
                    continue;
                }

                String status = V.s(raw.get("status"), "Active").trim();
                if (status.isEmpty()) status = "Active";
                Object[] fields = {
                        V.trim(raw.get("phone")), V.trim(raw.get("email")), V.trim(raw.get("dob")),
                        V.trim(raw.get("gender")), V.trim(raw.get("address")),
                        V.trim(raw.get("parent_name")), V.trim(raw.get("parent_phone")),
                        V.trim(raw.get("admission_no")), V.trim(raw.get("blood_group")), status
                };

                Map<String, Object> existing = db.one("SELECT id FROM students WHERE register_no = ?", registerNo);
                if (existing != null) {
                    Object[] args = concat(new Object[] {batchId, studyYearId, sectionId, registerNo, studentName},
                            fields, new Object[] {"[]", stamp, existing.get("id")});
                    db.exec(UPDATE, args);
                    updated++;
                } else {
                    Object[] args = concat(new Object[] {batchId, studyYearId, sectionId, registerNo, studentName},
                            fields, new Object[] {"[]", stamp, stamp});
                    db.exec(INSERT, args);
                    inserted++;
                }
            }

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("success", true);
            result.put("inserted", inserted);
            result.put("updated", updated);
            result.put("skipped", skipped);
            result.put("total", rows.size());
            return result;
        });
    }

    private static String customFieldsJson(Map<String, Object> payload) {
        Object fields = payload.get("custom_fields");
        return Json.stringify(fields instanceof List ? fields : new ArrayList<>());
    }

    private static Object[] concat(Object[]... parts) {
        List<Object> all = new ArrayList<>();
        for (Object[] part : parts) for (Object o : part) all.add(o);
        return all.toArray();
    }

    static Map<String, Object> ok() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        return result;
    }
}
