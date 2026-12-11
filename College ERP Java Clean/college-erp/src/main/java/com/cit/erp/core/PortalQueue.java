package com.cit.erp.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Applies changes that staff made in the staff portal to the ERP database. Each change goes
 * through the same save methods the ERP screens use, so the activity log records it with the
 * staff member as the actor.
 */
public final class PortalQueue {
    private final Db db;
    private final AuditService audit;
    private final StaffService staff;
    private final ExamService exams;
    private final AttendanceService attendance;

    public PortalQueue(Db db, AuditService audit, StaffService staff, ExamService exams, AttendanceService attendance) {
        this.db = db;
        this.audit = audit;
        this.staff = staff;
        this.exams = exams;
        this.attendance = attendance;
    }

    /** Class names come from the portal. A section letter repeats across years, so each is matched inside its parent. */
    private Map<String, Object> classIds(Object batch, Object year, Object section) {
        Map<String, Object> b = db.one("SELECT id FROM batches WHERE name = ?", batch);
        if (b == null) throw new ErpException("Batch \"" + V.text(batch) + "\" is not in the ERP.");
        Map<String, Object> y = db.one("SELECT id FROM study_years WHERE batch_id = ? AND year_name = ?", b.get("id"), year);
        if (y == null) throw new ErpException("Year \"" + V.text(year) + "\" is not in the ERP for " + V.text(batch) + ".");
        Map<String, Object> s = db.one("SELECT id FROM sections WHERE batch_id = ? AND study_year_id = ? AND section_name = ?",
                b.get("id"), y.get("id"), section);
        if (s == null) {
            throw new ErpException("Section \"" + V.text(section) + "\" is not in the ERP for " + V.text(batch) + " " + V.text(year) + ".");
        }
        Map<String, Object> ids = new LinkedHashMap<>();
        ids.put("batch_id", b.get("id"));
        ids.put("study_year_id", y.get("id"));
        ids.put("section_id", s.get("id"));
        return ids;
    }

    /** The student must belong to the class named in the change, not just exist in the ERP. */
    private Object studentId(Object registerNo, Map<String, Object> ids) {
        Map<String, Object> row = db.one("SELECT id FROM students WHERE register_no = ? AND batch_id = ?"
                        + " AND study_year_id = ? AND section_id = ?",
                registerNo, ids.get("batch_id"), ids.get("study_year_id"), ids.get("section_id"));
        if (row == null) throw new ErpException("Student " + V.text(registerNo) + " is not in that class in the ERP.");
        return row.get("id");
    }

    private static Actor actorFor(Map<String, Object> item) {
        Map<String, Object> payload = V.map(item.get("payload"));
        return new Actor(V.text(item.get("staff_id")), V.s(payload.get("staff_name"), V.text(item.get("staff_id"))), "staff");
    }

    private void applyMarks(Map<String, Object> item) {
        Map<String, Object> p = V.map(item.get("payload"));
        Map<String, Object> ids = classIds(p.get("batch"), p.get("year"), p.get("section"));
        List<Object> entries = new ArrayList<>();
        for (Object change : V.list(p.get("changes"))) {
            Map<String, Object> c = V.map(change);
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("student_id", studentId(c.get("register_no"), ids));
            // IA-1 and IA-2 are entered out of 50; IA-3 out of 100. The marks service works out the rest.
            entry.put("IA-3".equals(p.get("exam")) ? "mark_100" : "mark_50", c.get("new"));
            entry.put("grade", "");
            entries.add(entry);
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("exam_type", p.get("exam"));
        payload.putAll(ids);
        payload.put("subject_name", p.get("subject"));
        payload.put("entries", entries);
        exams.save(payload, actorFor(item));
    }

    /** Attendance is one status per student per day, as in the ERP attendance screen. */
    private void applyAttendance(Map<String, Object> item) {
        Map<String, Object> p = V.map(item.get("payload"));
        Map<String, Object> ids = classIds(p.get("batch"), p.get("year"), p.get("section"));
        List<Object> entries = new ArrayList<>();
        for (Object change : V.list(p.get("changes"))) {
            Map<String, Object> c = V.map(change);
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("student_id", studentId(c.get("register_no"), ids));
            entry.put("status", c.get("new"));
            entries.add(entry);
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("attendance_date", p.get("date"));
        payload.putAll(ids);
        payload.put("entries", entries);
        attendance.save(payload, actorFor(item));
    }

    /** A subject the staff member added to their own list (for example NPTEL). Added once, logged. */
    private void applySubjectAdd(Map<String, Object> item) {
        String subject = V.trim(V.map(item.get("payload")).get("subject"));
        if (subject.isEmpty()) throw new ErpException("Subject name is missing.");
        Map<String, Object> row = db.one("SELECT id FROM staff WHERE staff_id = ?", item.get("staff_id"));
        if (row == null) throw new ErpException("Staff " + V.text(item.get("staff_id")) + " is not in the ERP.");
        List<String> current = staff.subjectsOf(row.get("id"));
        for (String s : current) if (s.equalsIgnoreCase(subject)) return;
        List<String> updated = new ArrayList<>(current);
        updated.add(subject);
        staff.setSubjects(row.get("id"), updated);
        audit.log(actorFor(item), "staff.subjects", V.text(item.get("staff_id")), "Added subject: " + subject);
    }

    private void applyItem(Map<String, Object> item) {
        String kind = V.s(item.get("kind"));
        switch (kind) {
            case "subject_add": applySubjectAdd(item); break;
            case "marks": applyMarks(item); break;
            case "attendance": applyAttendance(item); break;
            default: throw new ErpException("Unknown change type \"" + kind + "\".");
        }
    }

    /** One result per item: {id, ok, error}. A failing item does not stop the others. */
    public List<Object> apply(List<Object> items) {
        List<Object> results = new ArrayList<>();
        for (Object o : items) {
            Map<String, Object> item = V.map(o);
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("id", item.get("id"));
            try {
                applyItem(item);
                result.put("ok", true);
            } catch (RuntimeException e) {
                System.err.println("[portal changes] " + item.get("id") + " " + e.getMessage());
                result.put("ok", false);
                result.put("error", String.valueOf(e.getMessage()));
            }
            results.add(result);
        }
        return results;
    }
}
