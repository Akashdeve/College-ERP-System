package com.cit.erp.core;

import java.util.List;
import java.util.Map;

public final class AttendanceService {
    private final Db db;
    private final AuditService audit;

    public AttendanceService(Db db, AuditService audit) {
        this.db = db;
        this.audit = audit;
    }

    /**
     * Always returns the whole class list, with "Present" for students who have no attendance row
     * yet for that date. That is what lets a teacher open a brand-new date and start marking.
     */
    public List<Map<String, Object>> list(Map<String, ?> filters) {
        long batchId = V.l(V.get(filters, "batch_id"));
        long studyYearId = V.l(V.get(filters, "study_year_id"));
        long sectionId = V.l(V.get(filters, "section_id"));
        String date = V.trim(V.get(filters, "attendance_date"));

        if (batchId == 0 || studyYearId == 0 || sectionId == 0 || date.isEmpty()) {
            throw new ErpException("Batch, year, section, and date are required");
        }

        return db.query("SELECT st.id AS id, st.register_no, st.student_name,"
                        + " COALESCE(ar.status, ?) AS status, COALESCE(ar.reason, '') AS reason"
                        + " FROM students st"
                        + " LEFT JOIN attendance_records ar ON ar.student_id = st.id AND ar.attendance_date = ?"
                        + " WHERE st.batch_id = ? AND st.study_year_id = ? AND st.section_id = ?"
                        + " ORDER BY st.register_no COLLATE NOCASE ASC",
                Defaults.DEFAULT_ATTENDANCE_STATUS, date, batchId, studyYearId, sectionId);
    }

    public Map<String, Object> save(Map<String, Object> payload, Actor actor) {
        String date = V.trim(V.get(payload, "attendance_date"));
        long batchId = V.l(V.get(payload, "batch_id"));
        long studyYearId = V.l(V.get(payload, "study_year_id"));
        long sectionId = V.l(V.get(payload, "section_id"));
        List<Object> rows = V.list(V.get(payload, "entries"));

        if (date.isEmpty()) throw new ErpException("Attendance date is required");
        if (batchId == 0 || studyYearId == 0 || sectionId == 0) throw new ErpException("Class selection is required");

        return db.tx(() -> {
            String stamp = V.now();
            for (Object item : rows) {
                Map<String, Object> row = V.map(item);
                String status = V.s(row.get("status"), Defaults.DEFAULT_ATTENDANCE_STATUS);
                Object studentId = V.n(row.get("student_id"));

                Map<String, Object> previous = db.one(
                        "SELECT status FROM attendance_records WHERE attendance_date = ? AND student_id = ?", date, studentId);
                if (previous == null || !status.equals(previous.get("status"))) {
                    Map<String, Object> student = db.one("SELECT register_no FROM students WHERE id = ?", studentId);
                    String register = student != null && student.get("register_no") != null
                            ? (String) student.get("register_no")
                            : "student " + V.text(row.get("student_id"));
                    audit.log(actor, "attendance.change", date,
                            register + ": " + (previous == null ? "-" : previous.get("status")) + " → " + status);
                }

                db.exec("INSERT INTO attendance_records (attendance_date, batch_id, study_year_id, section_id,"
                                + " student_id, status, reason, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)"
                                + " ON CONFLICT(attendance_date, student_id) DO UPDATE SET"
                                + " status = excluded.status, reason = excluded.reason, updated_at = excluded.updated_at",
                        date, batchId, studyYearId, sectionId, studentId, status, V.s(row.get("reason")), stamp, stamp);
            }
            return StudentService.ok();
        });
    }
}
