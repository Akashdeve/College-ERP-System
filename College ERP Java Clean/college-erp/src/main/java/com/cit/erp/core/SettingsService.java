package com.cit.erp.core;

import java.util.LinkedHashMap;
import java.util.Map;

public final class SettingsService {
    private final Db db;

    public SettingsService(Db db) {
        this.db = db;
    }

    public Map<String, Object> get() {
        Map<String, Object> row = db.one("SELECT * FROM settings WHERE id = 1");
        Map<String, Object> out = new LinkedHashMap<>(row);
        out.put("working_days", Json.parseOr((String) row.get("working_days_json"), Defaults.WORKING_DAYS));
        out.put("attendance_statuses", Json.parseOr((String) row.get("attendance_statuses_json"), Defaults.ATTENDANCE_STATUSES));
        out.put("exam_types", Json.parseOr((String) row.get("exam_types_json"), Defaults.EXAM_TYPES));
        out.put("marks_config", Defaults.marksConfig());
        return out;
    }

    /** Keeps only the domain part, for example "citchennai.net" from "@CITChennai.net". */
    static String normalizeDomain(Object value) {
        String s = V.s(value).trim().toLowerCase()
                .replaceAll("^.*@", "")
                .replaceAll("[^a-z0-9.-]", "");
        return s.length() > 120 ? s.substring(0, 120) : s;
    }

    public Map<String, Object> save(Map<String, Object> payload) {
        Map<String, Object> current = get();

        Object collegeName = V.coalesce(payload, "college_name", current.get("college_name"));
        Object departmentName = V.coalesce(payload, "department_name", current.get("department_name"));
        Object departmentCode = V.coalesce(payload, "department_code", current.get("department_code"));
        long periods = V.l(V.coalesce(payload, "periods_per_day", current.get("periods_per_day")));
        if (periods == 0) periods = 8;
        Object workingDays = V.coalesce(payload, "working_days", current.get("working_days"));
        Object statuses = V.coalesce(payload, "attendance_statuses", current.get("attendance_statuses"));
        Object examTypes = V.coalesce(payload, "exam_types", current.get("exam_types"));
        String domain = normalizeDomain(V.coalesce(payload, "student_email_domain", current.get("student_email_domain")));
        Object logo = V.coalesce(payload, "logo_data_url", V.coalesce(current, "logo_data_url", ""));
        Object background = V.coalesce(payload, "background_data_url", V.coalesce(current, "background_data_url", ""));

        db.exec("UPDATE settings SET college_name = ?, department_name = ?, department_code = ?,"
                        + " periods_per_day = ?, working_days_json = ?, attendance_statuses_json = ?, exam_types_json = ?,"
                        + " student_email_domain = ?, logo_data_url = ?, background_data_url = ?, updated_at = ?"
                        + " WHERE id = 1",
                collegeName, departmentName, departmentCode, periods,
                Json.stringify(workingDays), Json.stringify(statuses), Json.stringify(examTypes),
                domain, logo, background, V.now());

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("data", get());
        return result;
    }
}
