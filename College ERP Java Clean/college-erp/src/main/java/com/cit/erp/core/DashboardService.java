package com.cit.erp.core;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class DashboardService {
    private final Db db;

    public DashboardService(Db db) {
        this.db = db;
    }

    public Map<String, Object> get(Map<String, ?> filters) {
        String today = LocalDate.now(ZoneOffset.UTC).toString();
        String selectedDate = V.truthy(V.get(filters, "selected_date")) ? V.text(filters.get("selected_date")) : today;

        boolean hasClass = V.truthy(V.get(filters, "batch_id")) && V.truthy(V.get(filters, "study_year_id"))
                && V.truthy(V.get(filters, "section_id"));
        String classWhere = "batch_id = ? AND study_year_id = ? AND section_id = ?";
        List<Object> classParams = new ArrayList<>();
        if (hasClass) {
            classParams.add(V.n(filters.get("batch_id")));
            classParams.add(V.n(filters.get("study_year_id")));
            classParams.add(V.n(filters.get("section_id")));
        }

        long totalStudents = db.count("SELECT COUNT(*) AS total FROM students" + (hasClass ? " WHERE " + classWhere : ""),
                classParams.toArray());

        String dueWhere = "dr.status = 'Pending'" + (hasClass
                ? " AND dr.batch_id = ? AND dr.study_year_id = ? AND dr.section_id = ?" : "");
        List<Map<String, Object>> dueRows = db.query(
                "SELECT dr.id, dr.due_title, dr.amount, dr.status, st.register_no, st.student_name"
                        + " FROM due_records dr JOIN students st ON st.id = dr.student_id"
                        + " WHERE " + dueWhere + " ORDER BY dr.id DESC LIMIT 10", classParams.toArray());

        List<Object> pending = new ArrayList<>();
        for (Map<String, Object> row : dueRows) {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("register_no", row.get("register_no"));
            out.put("student_name", row.get("student_name"));
            out.put("due_title", row.get("due_title"));
            out.put("amount", row.get("amount"));
            pending.add(out);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("today", selectedDate);
        result.put("total_students", totalStudents);
        result.put("present_count", attendanceCount(selectedDate, "Present", hasClass, classWhere, classParams));
        result.put("absent_count", attendanceCount(selectedDate, "Absent", hasClass, classWhere, classParams));
        result.put("on_duty_count", attendanceCount(selectedDate, "On Duty", hasClass, classWhere, classParams));
        result.put("pending_due_rows", pending);
        return result;
    }

    private long attendanceCount(String date, String status, boolean hasClass, String classWhere, List<Object> classParams) {
        List<Object> params = new ArrayList<>();
        params.add(date);
        params.add(status);
        params.addAll(classParams);
        return db.count("SELECT COUNT(*) AS total FROM attendance_records WHERE attendance_date = ? AND status = ?"
                + (hasClass ? " AND " + classWhere : ""), params.toArray());
    }
}
