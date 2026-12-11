package com.cit.erp.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Pending dues. "Create due" gives a due title to every student currently in the chosen class.
 * It is safe to run again: re-creating the same title only adds students who had no row yet,
 * for example new admissions.
 */
public final class DueService {
    private final Db db;

    public DueService(Db db) {
        this.db = db;
    }

    /** Due titles already created for a class, for the "Load due title" list. */
    public List<String> titles(Map<String, ?> filters) {
        long batchId = V.l(V.get(filters, "batch_id"));
        long studyYearId = V.l(V.get(filters, "study_year_id"));
        long sectionId = V.l(V.get(filters, "section_id"));
        if (batchId == 0 || studyYearId == 0 || sectionId == 0) return new ArrayList<>();

        return db.query("SELECT DISTINCT due_title FROM due_records"
                        + " WHERE batch_id = ? AND study_year_id = ? AND section_id = ? AND TRIM(due_title) <> ''"
                        + " ORDER BY due_title COLLATE NOCASE ASC", batchId, studyYearId, sectionId)
                .stream().map(r -> (String) r.get("due_title")).collect(Collectors.toList());
    }

    public List<Map<String, Object>> records(Map<String, ?> filters) {
        Object batch = V.truthy(V.get(filters, "batch_id")) ? V.n(filters.get("batch_id")) : null;
        Object year = V.truthy(V.get(filters, "study_year_id")) ? V.n(filters.get("study_year_id")) : null;
        Object section = V.truthy(V.get(filters, "section_id")) ? V.n(filters.get("section_id")) : null;
        String dueTitle = V.truthy(V.get(filters, "due_title")) ? V.text(filters.get("due_title")).trim() : null;

        if (dueTitle != null && !dueTitle.isEmpty() && batch != null && year != null && section != null) {
            // Whole class list for one due title (the Pending Dues page).
            return db.query("SELECT st.id AS id, st.id AS student_id, dr.id AS due_entry_id, st.register_no,"
                            + " st.student_name, dr.amount AS amount, ? AS due_title,"
                            + " CASE WHEN dr.status = 'Paid' THEN 1 ELSE 0 END AS is_paid,"
                            + " COALESCE(dr.paid_date, '') AS paid_date"
                            + " FROM students st"
                            + " LEFT JOIN due_records dr ON dr.student_id = st.id AND dr.due_title = ?"
                            + " WHERE st.batch_id = ? AND st.study_year_id = ? AND st.section_id = ?"
                            + " ORDER BY st.register_no COLLATE NOCASE ASC",
                    dueTitle, dueTitle, batch, year, section);
        }

        // Generic filtered list (the dashboard's pending-dues widget).
        List<String> where = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        if (batch != null) { where.add("dr.batch_id = ?"); params.add(batch); }
        if (year != null) { where.add("dr.study_year_id = ?"); params.add(year); }
        if (section != null) { where.add("dr.section_id = ?"); params.add(section); }
        if (V.truthy(V.get(filters, "status"))) { where.add("dr.status = ?"); params.add(V.text(filters.get("status"))); }

        return db.query("SELECT dr.*, st.register_no, st.student_name FROM due_records dr"
                + " JOIN students st ON st.id = dr.student_id"
                + (where.isEmpty() ? "" : " WHERE " + String.join(" AND ", where))
                + " ORDER BY CASE dr.status WHEN 'Pending' THEN 0 ELSE 1 END, st.register_no COLLATE NOCASE ASC",
                params.toArray());
    }

    public Map<String, Object> create(Map<String, Object> payload) {
        long batchId = V.l(V.get(payload, "batch_id"));
        long studyYearId = V.l(V.get(payload, "study_year_id"));
        long sectionId = V.l(V.get(payload, "section_id"));
        String dueTitle = V.trim(V.get(payload, "due_title"));
        double amount = V.truthy(V.get(payload, "amount")) ? V.num(payload.get("amount")) : 0;
        String dueDate = V.trim(V.get(payload, "due_date"));
        String description = V.trim(V.get(payload, "description"));

        if (batchId == 0 || studyYearId == 0 || sectionId == 0) throw new ErpException("Class selection is required");
        if (dueTitle.isEmpty()) throw new ErpException("Due title is required");
        if (Double.isNaN(amount) || amount <= 0) throw new ErpException("A valid amount is required");

        return db.tx(() -> {
            List<Map<String, Object>> students = db.query(
                    "SELECT id FROM students WHERE batch_id = ? AND study_year_id = ? AND section_id = ?",
                    batchId, studyYearId, sectionId);
            if (students.isEmpty()) throw new ErpException("No students found in the selected class");

            String stamp = V.now();
            for (Map<String, Object> student : students) {
                db.exec("INSERT OR IGNORE INTO due_records (batch_id, study_year_id, section_id, student_id,"
                                + " due_title, amount, status, due_date, description, paid_date, created_at, updated_at)"
                                + " VALUES (?, ?, ?, ?, ?, ?, 'Pending', ?, ?, '', ?, ?)",
                        batchId, studyYearId, sectionId, student.get("id"), dueTitle, amount, dueDate, description,
                        stamp, stamp);
            }

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("success", true);
            result.put("student_count", students.size());
            return result;
        });
    }

    public Map<String, Object> updateStatus(Map<String, Object> payload) {
        List<Object> rows = V.list(V.get(payload, "entries"));
        return db.tx(() -> {
            String stamp = V.now();
            for (Object item : rows) {
                Map<String, Object> row = V.map(item);
                if (!V.truthy(row.get("due_entry_id"))) continue;
                boolean paid = V.truthy(row.get("is_paid"));
                String paidDate = paid ? V.s(row.get("paid_date"), stamp.substring(0, 10)) : "";
                db.exec("UPDATE due_records SET status = ?, paid_date = ?, updated_at = ? WHERE id = ?",
                        paid ? "Paid" : "Pending", paidDate, stamp, V.n(row.get("due_entry_id")));
            }
            return StudentService.ok();
        });
    }

    /** Removes a whole due list (every student's entry) for one class and due title. */
    public Map<String, Object> deleteList(Map<String, Object> payload) {
        long batchId = V.l(V.get(payload, "batch_id"));
        long studyYearId = V.l(V.get(payload, "study_year_id"));
        long sectionId = V.l(V.get(payload, "section_id"));
        String dueTitle = V.trim(V.get(payload, "due_title"));

        if (batchId == 0 || studyYearId == 0 || sectionId == 0) throw new ErpException("Choose a class first");
        if (dueTitle.isEmpty()) throw new ErpException("Choose a due list to delete");

        int deleted = db.exec("DELETE FROM due_records WHERE batch_id = ? AND study_year_id = ? AND section_id = ?"
                + " AND due_title = ?", batchId, studyYearId, sectionId, dueTitle);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("deleted", deleted);
        return result;
    }
}
