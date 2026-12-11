package com.cit.erp.core;

import java.text.Collator;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class ExamService {
    private final Db db;
    private final AuditService audit;

    public ExamService(Db db, AuditService audit) {
        this.db = db;
        this.audit = audit;
    }

    /**
     * Every subject from Staff Details, plus subjects added in the ERP, exam records and the timetable.
     * The list is the same for every signed-in user: class staff often enter marks for colleagues.
     * Case-only duplicates ("DBMS" and "dbms ") are shown once.
     */
    public List<String> subjects(Map<String, ?> filters) {
        List<String> where = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        if (V.truthy(V.get(filters, "batch_id"))) { where.add("batch_id = ?"); params.add(V.n(filters.get("batch_id"))); }
        if (V.truthy(V.get(filters, "study_year_id"))) { where.add("study_year_id = ?"); params.add(V.n(filters.get("study_year_id"))); }
        if (V.truthy(V.get(filters, "section_id"))) { where.add("section_id = ?"); params.add(V.n(filters.get("section_id"))); }
        String clause = where.isEmpty() ? "" : " WHERE " + String.join(" AND ", where);

        List<String> all = new ArrayList<>();
        // Staff subjects first: a subject belongs to the staff member and any class can use it.
        db.query("SELECT DISTINCT subject_name FROM staff_subjects").forEach(r -> all.add((String) r.get("subject_name")));
        db.query("SELECT name FROM custom_subjects").forEach(r -> all.add((String) r.get("name")));
        db.query("SELECT DISTINCT subject_name FROM exam_records" + clause, params.toArray())
                .forEach(r -> all.add((String) r.get("subject_name")));
        db.query("SELECT DISTINCT subject_name FROM timetable_entries" + clause, params.toArray())
                .forEach(r -> all.add((String) r.get("subject_name")));

        Map<String, String> seen = new LinkedHashMap<>();
        for (String name : all) {
            String clean = V.s(name).trim().replaceAll("\\s+", " ");
            if (!clean.isEmpty()) seen.putIfAbsent(clean.toUpperCase(), clean);
        }
        List<String> sorted = new ArrayList<>(seen.values());
        Collator collator = Collator.getInstance(Locale.ENGLISH);
        sorted.sort(collator::compare);
        return sorted;
    }

    public Map<String, Object> addCustomSubject(Map<String, Object> payload, Actor actor) {
        String name = V.trim(V.get(payload, "name")).replaceAll("\\s+", " ");
        if (name.isEmpty()) throw new ErpException("Type the subject name first.");
        if (name.length() > 120) throw new ErpException("The subject name is too long.");
        db.exec("INSERT OR IGNORE INTO custom_subjects (name, created_at) VALUES (?, ?)", name, V.now());
        audit.log(actor, "subject.add", name, "Added to the subject list");

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("subjects", subjects(new LinkedHashMap<>()));
        return result;
    }

    /** The whole class list with each student's marks, so marks entry works from the first save. */
    public List<Map<String, Object>> entries(Map<String, ?> filters) {
        long batchId = V.l(V.get(filters, "batch_id"));
        long studyYearId = V.l(V.get(filters, "study_year_id"));
        long sectionId = V.l(V.get(filters, "section_id"));
        String examType = V.trim(V.get(filters, "exam_type"));
        String subjectName = V.trim(V.get(filters, "subject_name"));

        if (batchId == 0 || studyYearId == 0 || sectionId == 0 || examType.isEmpty() || subjectName.isEmpty()) {
            throw new ErpException("Batch, year, section, exam type, and subject are required");
        }

        return db.query("SELECT st.id AS id, st.id AS student_id, st.register_no, st.student_name,"
                        + " er.marks_50 AS mark_50, er.marks_100 AS mark_100, er.grade AS grade"
                        + " FROM students st"
                        + " LEFT JOIN exam_records er ON er.student_id = st.id AND er.exam_type = ?"
                        + " AND er.study_year_id = st.study_year_id AND er.section_id = st.section_id"
                        + " AND er.subject_name = ?"
                        + " WHERE st.batch_id = ? AND st.study_year_id = ? AND st.section_id = ?"
                        + " ORDER BY st.register_no COLLATE NOCASE ASC",
                examType, subjectName, batchId, studyYearId, sectionId);
    }

    public Map<String, Object> save(Map<String, Object> payload, Actor actor) {
        String examType = V.trim(V.get(payload, "exam_type"));
        long batchId = V.l(V.get(payload, "batch_id"));
        long studyYearId = V.l(V.get(payload, "study_year_id"));
        long sectionId = V.l(V.get(payload, "section_id"));
        String subjectName = V.trim(V.get(payload, "subject_name"));
        List<Object> rows = V.list(V.get(payload, "entries"));

        if (examType.isEmpty()) throw new ErpException("Exam type is required");
        if (batchId == 0 || studyYearId == 0 || sectionId == 0) throw new ErpException("Class selection is required");
        if (subjectName.isEmpty()) throw new ErpException("Subject name is required");

        return db.tx(() -> {
            String stamp = V.now();

            for (Object item : rows) {
                Map<String, Object> row = V.map(item);
                Double marks50 = parseMark(row.get("mark_50"));
                Double marks100 = parseMark(row.get("mark_100"));
                String grade = V.trim(row.get("grade"));

                if (examType.equals("IA-1") || examType.equals("IA-2")) {
                    if (marks50 != null) marks100 = marks50 * 2;
                } else if (examType.equals("IA-3")) {
                    marks50 = null;
                } else if (examType.equals("Semester")) {
                    marks50 = null;
                    marks100 = null;
                }

                Object studentId = V.n(row.get("student_id"));
                Map<String, Object> previous = db.one(
                        "SELECT marks_50, marks_100, grade FROM exam_records"
                                + " WHERE exam_type = ? AND study_year_id = ? AND section_id = ? AND subject_name = ? AND student_id = ?",
                        examType, studyYearId, sectionId, subjectName, studentId);

                boolean blank = marks50 == null && marks100 == null && grade.isEmpty();
                boolean changed = previous != null
                        ? !same(previous.get("marks_50"), marks50) || !same(previous.get("marks_100"), marks100)
                                || !V.s(previous.get("grade")).equals(grade)
                        : !blank;
                if (changed) {
                    Map<String, Object> student = db.one("SELECT register_no FROM students WHERE id = ?", studentId);
                    String register = student != null && student.get("register_no") != null
                            ? (String) student.get("register_no")
                            : "student " + V.text(row.get("student_id"));
                    audit.log(actor, "marks.change", subjectName + " · " + examType,
                            register + ": " + markText(previous) + " → " + markText(marks50, marks100, grade));
                }

                db.exec("INSERT INTO exam_records (exam_type, batch_id, study_year_id, section_id, subject_name,"
                                + " student_id, marks_50, marks_100, grade, created_at, updated_at)"
                                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"
                                + " ON CONFLICT(exam_type, study_year_id, section_id, subject_name, student_id)"
                                + " DO UPDATE SET marks_50 = excluded.marks_50, marks_100 = excluded.marks_100,"
                                + " grade = excluded.grade, updated_at = excluded.updated_at",
                        examType, batchId, studyYearId, sectionId, subjectName, studentId, marks50, marks100, grade,
                        stamp, stamp);
            }
            return StudentService.ok();
        });
    }

    /** Blank or unreadable means "no mark". */
    private static Double parseMark(Object v) {
        if (v == null || "".equals(v)) return null;
        double d = V.num(v);
        return Double.isNaN(d) ? null : d;
    }

    private static boolean same(Object stored, Double value) {
        if (stored == null || value == null) return stored == null && value == null;
        return ((Number) stored).doubleValue() == value;
    }

    private static String markText(Map<String, Object> mark) {
        if (mark == null) return "-";
        Double m100 = mark.get("marks_100") == null ? null : ((Number) mark.get("marks_100")).doubleValue();
        Double m50 = mark.get("marks_50") == null ? null : ((Number) mark.get("marks_50")).doubleValue();
        return markText(m50, m100, V.s(mark.get("grade")));
    }

    private static String markText(Double m50, Double m100, String grade) {
        if (m100 != null) return V.fmtNum(m100);
        if (m50 != null) return V.fmtNum(m50);
        return grade == null || grade.isEmpty() ? "-" : grade;
    }
}
