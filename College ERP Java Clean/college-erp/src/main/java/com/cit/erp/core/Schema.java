package com.cit.erp.core;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Creates the tables and applies the in-place upgrades. This is the same schema the
 * Electron version used, with IF NOT EXISTS everywhere, so an existing
 * college-erp.sqlite file opens as it is and nothing in it is touched.
 */
public final class Schema {
    private Schema() {}

    public static void init(Db db) {
        db.script(TABLES);

        if (db.one("SELECT id FROM settings WHERE id = 1") == null) {
            String stamp = V.now();
            db.exec("INSERT INTO settings (id, college_name, department_name, department_code, periods_per_day,"
                            + " working_days_json, attendance_statuses_json, exam_types_json, created_at, updated_at)"
                            + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    1, Defaults.COLLEGE_NAME, Defaults.DEPARTMENT_NAME, Defaults.DEPARTMENT_CODE,
                    Defaults.PERIODS_PER_DAY, Json.stringify(Defaults.WORKING_DAYS),
                    Json.stringify(Defaults.ATTENDANCE_STATUSES), Json.stringify(Defaults.EXAM_TYPES), stamp, stamp);
        }

        migrate(db);
        db.script(AUDIT_AND_LOCKOUTS);
        db.script(FORMS_TABLES);
    }

    private static List<String> columns(Db db, String table) {
        return db.query("PRAGMA table_info(" + table + ")").stream()
                .map(row -> String.valueOf(row.get("name")))
                .collect(Collectors.toList());
    }

    /** Older database files lack some columns and tables; add them in place. */
    private static void migrate(Db db) {
        List<String> settings = columns(db, "settings");
        if (!settings.contains("student_email_domain")) db.exec("ALTER TABLE settings ADD COLUMN student_email_domain TEXT DEFAULT ''");
        if (!settings.contains("logo_data_url")) db.exec("ALTER TABLE settings ADD COLUMN logo_data_url TEXT DEFAULT ''");
        if (!settings.contains("background_data_url")) db.exec("ALTER TABLE settings ADD COLUMN background_data_url TEXT DEFAULT ''");

        db.exec("CREATE TABLE IF NOT EXISTS custom_subjects (name TEXT PRIMARY KEY COLLATE NOCASE, created_at TEXT NOT NULL)");

        List<String> staff = columns(db, "staff");
        if (!staff.contains("staff_id")) db.exec("ALTER TABLE staff ADD COLUMN staff_id TEXT DEFAULT ''");
        if (!staff.contains("dob")) db.exec("ALTER TABLE staff ADD COLUMN dob TEXT DEFAULT ''");
        if (!staff.contains("pin_hash")) db.exec("ALTER TABLE staff ADD COLUMN pin_hash TEXT DEFAULT ''");

        List<String> students = columns(db, "students");
        if (!students.contains("pin_hash")) db.exec("ALTER TABLE students ADD COLUMN pin_hash TEXT DEFAULT ''");

        // One row per staff member per subject (a staff member can teach several).
        db.exec("CREATE TABLE IF NOT EXISTS staff_subjects ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, staff_id INTEGER NOT NULL,"
                + " subject_name TEXT NOT NULL COLLATE NOCASE, UNIQUE(staff_id, subject_name))");

        // Move each existing single subject (staff.subject_name) into the new table, once.
        List<Map<String, Object>> legacy = db.query(
                "SELECT id, subject_name FROM staff WHERE TRIM(COALESCE(subject_name, '')) <> ''");
        for (Map<String, Object> row : legacy) {
            if (db.count("SELECT COUNT(*) AS c FROM staff_subjects WHERE staff_id = ?", row.get("id")) == 0) {
                for (String name : V.splitSubjects(row.get("subject_name"))) {
                    db.exec("INSERT OR IGNORE INTO staff_subjects (staff_id, subject_name) VALUES (?, ?)", row.get("id"), name);
                }
            }
        }
    }

    private static final String TABLES = ""
            + "CREATE TABLE IF NOT EXISTS settings (\n"
            + "  id INTEGER PRIMARY KEY CHECK (id = 1),\n"
            + "  college_name TEXT, department_name TEXT, department_code TEXT,\n"
            + "  periods_per_day INTEGER DEFAULT 8, working_days_json TEXT,\n"
            + "  attendance_statuses_json TEXT, exam_types_json TEXT,\n"
            + "  created_at TEXT, updated_at TEXT);\n"

            + "CREATE TABLE IF NOT EXISTS batches (\n"
            + "  id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL UNIQUE,\n"
            + "  created_at TEXT NOT NULL, updated_at TEXT NOT NULL);\n"

            + "CREATE TABLE IF NOT EXISTS study_years (\n"
            + "  id INTEGER PRIMARY KEY AUTOINCREMENT, batch_id INTEGER NOT NULL, year_name TEXT NOT NULL,\n"
            + "  sort_order INTEGER DEFAULT 1, created_at TEXT NOT NULL, updated_at TEXT NOT NULL,\n"
            + "  FOREIGN KEY (batch_id) REFERENCES batches(id) ON DELETE CASCADE,\n"
            + "  UNIQUE(batch_id, year_name));\n"

            + "CREATE TABLE IF NOT EXISTS sections (\n"
            + "  id INTEGER PRIMARY KEY AUTOINCREMENT, batch_id INTEGER NOT NULL, study_year_id INTEGER NOT NULL,\n"
            + "  section_name TEXT NOT NULL, created_at TEXT NOT NULL, updated_at TEXT NOT NULL,\n"
            + "  FOREIGN KEY (batch_id) REFERENCES batches(id) ON DELETE CASCADE,\n"
            + "  FOREIGN KEY (study_year_id) REFERENCES study_years(id) ON DELETE CASCADE,\n"
            + "  UNIQUE(study_year_id, section_name));\n"

            + "CREATE TABLE IF NOT EXISTS students (\n"
            + "  id INTEGER PRIMARY KEY AUTOINCREMENT, batch_id INTEGER NOT NULL, study_year_id INTEGER NOT NULL,\n"
            + "  section_id INTEGER NOT NULL, register_no TEXT NOT NULL UNIQUE, student_name TEXT NOT NULL,\n"
            + "  phone TEXT DEFAULT '', email TEXT DEFAULT '', dob TEXT DEFAULT '', gender TEXT DEFAULT '',\n"
            + "  address TEXT DEFAULT '', parent_name TEXT DEFAULT '', parent_phone TEXT DEFAULT '',\n"
            + "  admission_no TEXT DEFAULT '', blood_group TEXT DEFAULT '', status TEXT DEFAULT 'Active',\n"
            + "  custom_fields_json TEXT DEFAULT '[]', created_at TEXT NOT NULL, updated_at TEXT NOT NULL,\n"
            + "  FOREIGN KEY (batch_id) REFERENCES batches(id) ON DELETE RESTRICT,\n"
            + "  FOREIGN KEY (study_year_id) REFERENCES study_years(id) ON DELETE RESTRICT,\n"
            + "  FOREIGN KEY (section_id) REFERENCES sections(id) ON DELETE RESTRICT);\n"

            + "CREATE TABLE IF NOT EXISTS staff (\n"
            + "  id INTEGER PRIMARY KEY AUTOINCREMENT, staff_id TEXT DEFAULT '', staff_name TEXT NOT NULL,\n"
            + "  designation TEXT NOT NULL, dob TEXT DEFAULT '', phone TEXT DEFAULT '', email TEXT DEFAULT '',\n"
            + "  department_name TEXT DEFAULT '', subject_name TEXT DEFAULT '', notes TEXT DEFAULT '',\n"
            + "  status TEXT DEFAULT 'Active', assigned_batch_id INTEGER, assigned_year_id INTEGER,\n"
            + "  assigned_section_id INTEGER, created_at TEXT NOT NULL, updated_at TEXT NOT NULL,\n"
            + "  FOREIGN KEY (assigned_batch_id) REFERENCES batches(id) ON DELETE SET NULL,\n"
            + "  FOREIGN KEY (assigned_year_id) REFERENCES study_years(id) ON DELETE SET NULL,\n"
            + "  FOREIGN KEY (assigned_section_id) REFERENCES sections(id) ON DELETE SET NULL);\n"

            + "CREATE TABLE IF NOT EXISTS attendance_records (\n"
            + "  id INTEGER PRIMARY KEY AUTOINCREMENT, attendance_date TEXT NOT NULL, batch_id INTEGER NOT NULL,\n"
            + "  study_year_id INTEGER NOT NULL, section_id INTEGER NOT NULL, student_id INTEGER NOT NULL,\n"
            + "  status TEXT NOT NULL, reason TEXT DEFAULT '', created_at TEXT NOT NULL, updated_at TEXT NOT NULL,\n"
            + "  FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE CASCADE,\n"
            + "  UNIQUE(attendance_date, student_id));\n"

            + "CREATE TABLE IF NOT EXISTS timetable_periods (\n"
            + "  id INTEGER PRIMARY KEY AUTOINCREMENT, batch_id INTEGER NOT NULL, study_year_id INTEGER NOT NULL,\n"
            + "  section_id INTEGER NOT NULL, period_no INTEGER NOT NULL, label TEXT DEFAULT '',\n"
            + "  start_time TEXT DEFAULT '', end_time TEXT DEFAULT '', created_at TEXT NOT NULL, updated_at TEXT NOT NULL,\n"
            + "  UNIQUE(batch_id, study_year_id, section_id, period_no));\n"

            + "CREATE TABLE IF NOT EXISTS timetable_entries (\n"
            + "  id INTEGER PRIMARY KEY AUTOINCREMENT, batch_id INTEGER NOT NULL, study_year_id INTEGER NOT NULL,\n"
            + "  section_id INTEGER NOT NULL, day_name TEXT NOT NULL, period_no INTEGER NOT NULL,\n"
            + "  subject_name TEXT DEFAULT '', staff_name TEXT DEFAULT '', room_name TEXT DEFAULT '',\n"
            + "  is_lab INTEGER DEFAULT 0, merge_with_next INTEGER DEFAULT 0, created_at TEXT NOT NULL,\n"
            + "  updated_at TEXT NOT NULL, UNIQUE(batch_id, study_year_id, section_id, day_name, period_no));\n"

            + "CREATE TABLE IF NOT EXISTS exam_records (\n"
            + "  id INTEGER PRIMARY KEY AUTOINCREMENT, exam_type TEXT NOT NULL, batch_id INTEGER NOT NULL,\n"
            + "  study_year_id INTEGER NOT NULL, section_id INTEGER NOT NULL, subject_name TEXT NOT NULL,\n"
            + "  student_id INTEGER NOT NULL, marks_50 REAL, marks_100 REAL, grade TEXT DEFAULT '',\n"
            + "  created_at TEXT NOT NULL, updated_at TEXT NOT NULL,\n"
            + "  FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE CASCADE,\n"
            + "  UNIQUE(exam_type, study_year_id, section_id, subject_name, student_id));\n"

            + "CREATE TABLE IF NOT EXISTS due_records (\n"
            + "  id INTEGER PRIMARY KEY AUTOINCREMENT, batch_id INTEGER NOT NULL, study_year_id INTEGER NOT NULL,\n"
            + "  section_id INTEGER NOT NULL, student_id INTEGER NOT NULL, due_title TEXT NOT NULL,\n"
            + "  amount REAL NOT NULL DEFAULT 0, status TEXT NOT NULL DEFAULT 'Pending', due_date TEXT DEFAULT '',\n"
            + "  description TEXT DEFAULT '', paid_date TEXT DEFAULT '', created_at TEXT NOT NULL,\n"
            + "  updated_at TEXT NOT NULL,\n"
            + "  FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE CASCADE,\n"
            + "  UNIQUE(student_id, due_title));\n"

            + "CREATE INDEX IF NOT EXISTS idx_students_batch_year_section ON students(batch_id, study_year_id, section_id);\n"
            + "CREATE INDEX IF NOT EXISTS idx_students_register_no ON students(register_no);\n"
            + "CREATE INDEX IF NOT EXISTS idx_students_name ON students(student_name);\n"
            + "CREATE INDEX IF NOT EXISTS idx_staff_assigned ON staff(assigned_batch_id, assigned_year_id, assigned_section_id);\n"
            + "CREATE INDEX IF NOT EXISTS idx_attendance_filters ON attendance_records(attendance_date, batch_id, study_year_id, section_id);\n"
            + "CREATE INDEX IF NOT EXISTS idx_exam_filters ON exam_records(exam_type, batch_id, study_year_id, section_id, subject_name);\n"
            + "CREATE INDEX IF NOT EXISTS idx_due_filters ON due_records(due_title, batch_id, study_year_id, section_id, status);\n"
            + "CREATE INDEX IF NOT EXISTS idx_timetable_entries_filters ON timetable_entries(batch_id, study_year_id, section_id, day_name, period_no);\n"
            + "CREATE INDEX IF NOT EXISTS idx_timetable_periods_filters ON timetable_periods(batch_id, study_year_id, section_id, period_no);\n";

    private static final String AUDIT_AND_LOCKOUTS = ""
            + "CREATE TABLE IF NOT EXISTS audit_log (\n"
            + "  id INTEGER PRIMARY KEY AUTOINCREMENT, at TEXT NOT NULL, actor_id TEXT DEFAULT '',\n"
            + "  actor_name TEXT DEFAULT '', actor_role TEXT DEFAULT '', action TEXT NOT NULL,\n"
            + "  subject TEXT DEFAULT '', detail TEXT DEFAULT '');\n"
            + "CREATE TABLE IF NOT EXISTS login_lockouts (\n"
            + "  lock_key TEXT PRIMARY KEY, fail_count INTEGER NOT NULL DEFAULT 0,\n"
            + "  lock_count INTEGER NOT NULL DEFAULT 0, locked_until INTEGER NOT NULL DEFAULT 0);\n";

    private static final String FORMS_TABLES = ""
            + "CREATE TABLE IF NOT EXISTS forms (\n"
            + "  id INTEGER PRIMARY KEY AUTOINCREMENT, kind TEXT NOT NULL DEFAULT 'form', title TEXT NOT NULL,\n"
            + "  batch_id INTEGER NOT NULL, study_year_id INTEGER NOT NULL, section_id INTEGER NOT NULL,\n"
            + "  google_form_id TEXT NOT NULL UNIQUE, responder_url TEXT NOT NULL, created_at TEXT NOT NULL,\n"
            + "  updated_at TEXT NOT NULL, last_synced_at TEXT DEFAULT '');\n"
            + "CREATE TABLE IF NOT EXISTS form_questions (\n"
            + "  id INTEGER PRIMARY KEY AUTOINCREMENT, form_id INTEGER NOT NULL, position INTEGER NOT NULL,\n"
            + "  label TEXT NOT NULL, field_type TEXT NOT NULL, options_json TEXT DEFAULT '[]',\n"
            + "  required INTEGER DEFAULT 0, google_question_id TEXT DEFAULT '',\n"
            + "  FOREIGN KEY (form_id) REFERENCES forms(id) ON DELETE CASCADE);\n"
            + "CREATE TABLE IF NOT EXISTS form_responses (\n"
            + "  id INTEGER PRIMARY KEY AUTOINCREMENT, form_id INTEGER NOT NULL,\n"
            + "  google_response_id TEXT NOT NULL UNIQUE, student_id INTEGER,\n"
            + "  register_no_submitted TEXT DEFAULT '', submitted_at TEXT DEFAULT '',\n"
            + "  answers_json TEXT DEFAULT '{}',\n"
            + "  FOREIGN KEY (form_id) REFERENCES forms(id) ON DELETE CASCADE);\n"
            + "CREATE INDEX IF NOT EXISTS idx_forms_class ON forms(batch_id, study_year_id, section_id, kind);\n";
}
