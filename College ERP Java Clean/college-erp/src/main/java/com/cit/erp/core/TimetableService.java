package com.cit.erp.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A timetable is stored as (periods, grid): a period setup (number, label, times) plus a
 * day x period grid, so the screen can send back exactly the shape it edits.
 */
public final class TimetableService {
    private final Db db;

    public TimetableService(Db db) {
        this.db = db;
    }

    public Map<String, Object> get(Map<String, ?> filters) {
        long batchId = V.l(V.get(filters, "batch_id"));
        long studyYearId = V.l(V.get(filters, "study_year_id"));
        long sectionId = V.l(V.get(filters, "section_id"));

        Map<String, Object> empty = new LinkedHashMap<>();
        empty.put("periods", new ArrayList<>());
        empty.put("grid", new ArrayList<>());
        if (batchId == 0 || studyYearId == 0 || sectionId == 0) return empty;

        List<Map<String, Object>> periodRows = db.query(
                "SELECT period_no, label, start_time, end_time FROM timetable_periods"
                        + " WHERE batch_id = ? AND study_year_id = ? AND section_id = ? ORDER BY period_no ASC",
                batchId, studyYearId, sectionId);
        if (periodRows.isEmpty()) return empty;

        List<Map<String, Object>> entryRows = db.query(
                "SELECT day_name, period_no, subject_name, staff_name, room_name, is_lab, merge_with_next"
                        + " FROM timetable_entries WHERE batch_id = ? AND study_year_id = ? AND section_id = ?",
                batchId, studyYearId, sectionId);

        Map<String, Map<String, Object>> entryMap = new HashMap<>();
        for (Map<String, Object> e : entryRows) {
            entryMap.put(e.get("day_name") + "__" + V.text(e.get("period_no")), e);
        }

        List<Object> grid = new ArrayList<>();
        for (String dayName : Defaults.DAYS_OF_WEEK) {
            List<Object> entries = new ArrayList<>();
            for (Map<String, Object> period : periodRows) {
                Map<String, Object> found = entryMap.get(dayName + "__" + V.text(period.get("period_no")));
                Map<String, Object> entry = new LinkedHashMap<>();
                entry.put("period_no", period.get("period_no"));
                entry.put("subject_name", found == null ? "" : V.s(found.get("subject_name")));
                entry.put("staff_name", found == null ? "" : V.s(found.get("staff_name")));
                entry.put("room_name", found == null ? "" : V.s(found.get("room_name")));
                entry.put("is_lab", found != null && V.truthy(found.get("is_lab")));
                entry.put("merge_with_next", found != null && V.truthy(found.get("merge_with_next")));
                entries.add(entry);
            }
            Map<String, Object> day = new LinkedHashMap<>();
            day.put("day_name", dayName);
            day.put("entries", entries);
            grid.add(day);
        }

        List<Object> periods = new ArrayList<>();
        for (Map<String, Object> p : periodRows) {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("period_no", p.get("period_no"));
            out.put("label", p.get("label"));
            out.put("start_time", p.get("start_time"));
            out.put("end_time", p.get("end_time"));
            periods.add(out);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("periods", periods);
        result.put("grid", grid);
        return result;
    }

    public Map<String, Object> save(Map<String, Object> payload) {
        long batchId = V.l(V.get(payload, "batch_id"));
        long studyYearId = V.l(V.get(payload, "study_year_id"));
        long sectionId = V.l(V.get(payload, "section_id"));
        List<Object> periods = V.list(V.get(payload, "periods"));
        List<Object> grid = V.list(V.get(payload, "grid"));

        if (batchId == 0 || studyYearId == 0 || sectionId == 0) throw new ErpException("Class selection is required");
        if (periods.isEmpty()) throw new ErpException("At least one period is required");

        return db.tx(() -> {
            db.exec("DELETE FROM timetable_entries WHERE batch_id = ? AND study_year_id = ? AND section_id = ?",
                    batchId, studyYearId, sectionId);
            db.exec("DELETE FROM timetable_periods WHERE batch_id = ? AND study_year_id = ? AND section_id = ?",
                    batchId, studyYearId, sectionId);

            String stamp = V.now();

            for (Object item : periods) {
                Map<String, Object> period = V.map(item);
                db.exec("INSERT INTO timetable_periods (batch_id, study_year_id, section_id, period_no, label,"
                                + " start_time, end_time, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                        batchId, studyYearId, sectionId, V.n(period.get("period_no")),
                        V.s(period.get("label")), V.s(period.get("start_time")), V.s(period.get("end_time")),
                        stamp, stamp);
            }

            for (Object dayItem : grid) {
                Map<String, Object> dayRow = V.map(dayItem);
                String dayName = V.s(dayRow.get("day_name"));
                for (Object entryItem : V.list(dayRow.get("entries"))) {
                    Map<String, Object> entry = V.map(entryItem);
                    db.exec("INSERT INTO timetable_entries (batch_id, study_year_id, section_id, day_name, period_no,"
                                    + " subject_name, staff_name, room_name, is_lab, merge_with_next, created_at, updated_at)"
                                    + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                            batchId, studyYearId, sectionId, dayName, V.n(entry.get("period_no")),
                            V.s(entry.get("subject_name")), V.s(entry.get("staff_name")), V.s(entry.get("room_name")),
                            V.truthy(entry.get("is_lab")) ? 1 : 0, V.truthy(entry.get("merge_with_next")) ? 1 : 0,
                            stamp, stamp);
                }
            }
            return StudentService.ok();
        });
    }
}
