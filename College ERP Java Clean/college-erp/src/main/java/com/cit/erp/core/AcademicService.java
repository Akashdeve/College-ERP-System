package com.cit.erp.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Batches, study years and sections. */
public final class AcademicService {
    private final Db db;

    public AcademicService(Db db) {
        this.db = db;
    }

    /** Batches with their years and each year's sections, newest batch first. */
    public List<Map<String, Object>> structure() {
        List<Map<String, Object>> rows = db.query(
                "SELECT b.id AS batch_id, b.name AS batch_name, y.id AS year_id, y.year_name,"
                        + " s.id AS section_id, s.section_name"
                        + " FROM batches b"
                        + " LEFT JOIN study_years y ON y.batch_id = b.id"
                        + " LEFT JOIN sections s ON s.study_year_id = y.id"
                        + " ORDER BY b.id DESC, y.sort_order ASC, s.section_name ASC");

        Map<Object, Map<String, Object>> batches = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> batch = batches.get(row.get("batch_id"));
            if (batch == null) {
                batch = new LinkedHashMap<>();
                batch.put("id", row.get("batch_id"));
                batch.put("name", row.get("batch_name"));
                batch.put("years", new ArrayList<Map<String, Object>>());
                batches.put(row.get("batch_id"), batch);
            }
            if (row.get("year_id") == null) continue;

            List<Map<String, Object>> years = castList(batch.get("years"));
            Map<String, Object> year = null;
            for (Map<String, Object> y : years) {
                if (y.get("id").equals(row.get("year_id"))) {
                    year = y;
                    break;
                }
            }
            if (year == null) {
                year = new LinkedHashMap<>();
                year.put("id", row.get("year_id"));
                year.put("name", row.get("year_name"));
                year.put("sections", new ArrayList<Map<String, Object>>());
                years.add(year);
            }
            if (row.get("section_id") != null) {
                Map<String, Object> section = new LinkedHashMap<>();
                section.put("id", row.get("section_id"));
                section.put("name", row.get("section_name"));
                castList(year.get("sections")).add(section);
            }
        }
        return new ArrayList<>(batches.values());
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> castList(Object o) {
        return (List<Map<String, Object>>) o;
    }

    public Map<String, Object> createBatch(Map<String, Object> payload) {
        String name = V.trim(V.get(payload, "name"));
        if (name.isEmpty()) throw new ErpException("Batch name is required");
        String stamp = V.now();
        long id = db.insert("INSERT INTO batches (name, created_at, updated_at) VALUES (?, ?, ?)", name, stamp, stamp);
        return created(id);
    }

    public Map<String, Object> createStudyYear(Map<String, Object> payload) {
        long batchId = V.l(V.get(payload, "batch_id"));
        String yearName = V.trim(V.get(payload, "year_name"));
        long sortOrder = V.l(V.truthy(V.get(payload, "sort_order")) ? payload.get("sort_order") : 1);
        if (batchId == 0) throw new ErpException("Batch is required");
        if (yearName.isEmpty()) throw new ErpException("Year name is required");
        String stamp = V.now();
        long id = db.insert("INSERT INTO study_years (batch_id, year_name, sort_order, created_at, updated_at)"
                + " VALUES (?, ?, ?, ?, ?)", batchId, yearName, sortOrder, stamp, stamp);
        return created(id);
    }

    public Map<String, Object> createSection(Map<String, Object> payload) {
        long batchId = V.l(V.get(payload, "batch_id"));
        long studyYearId = V.l(V.get(payload, "study_year_id"));
        String sectionName = V.trim(V.get(payload, "section_name"));
        if (batchId == 0) throw new ErpException("Batch is required");
        if (studyYearId == 0) throw new ErpException("Study year is required");
        if (sectionName.isEmpty()) throw new ErpException("Section name is required");
        String stamp = V.now();
        long id = db.insert("INSERT INTO sections (batch_id, study_year_id, section_name, created_at, updated_at)"
                + " VALUES (?, ?, ?, ?, ?)", batchId, studyYearId, sectionName, stamp, stamp);
        return created(id);
    }

    private static Map<String, Object> created(long id) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("id", id);
        return result;
    }
}
