package com.cit.erp.core;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Fixed configuration that used to be the CONFIG object in db.js. */
public final class Defaults {
    private Defaults() {}

    public static final String COLLEGE_NAME = "CIT";
    public static final String DEPARTMENT_NAME = "Artificial Intelligence and Data Science";
    public static final String DEPARTMENT_CODE = "AI&DS";
    public static final String DEFAULT_ATTENDANCE_STATUS = "Present";
    public static final int PERIODS_PER_DAY = 8;

    public static final List<String> ATTENDANCE_STATUSES = Arrays.asList("Present", "Absent", "On Duty");
    public static final List<String> EXAM_TYPES = Arrays.asList("IA-1", "IA-2", "IA-3", "Semester");
    public static final List<String> WORKING_DAYS = Arrays.asList("Monday", "Tuesday", "Wednesday", "Thursday", "Friday");
    public static final List<String> DAYS_OF_WEEK = WORKING_DAYS;

    public static Map<String, Object> marksConfig() {
        Map<String, Object> cfg = new LinkedHashMap<>();
        cfg.put("IA-1", entryMode("50_AND_AUTO_100"));
        cfg.put("IA-2", entryMode("50_AND_AUTO_100"));
        cfg.put("IA-3", entryMode("DIRECT_100"));
        cfg.put("Semester", entryMode("GRADE"));
        return cfg;
    }

    private static Map<String, Object> entryMode(String mode) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("entryMode", mode);
        return m;
    }
}
