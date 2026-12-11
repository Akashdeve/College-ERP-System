package com.cit.erp.core;

import java.nio.file.Path;

/**
 * Builds and holds every service. This is plain Java (no framework): the web layer only
 * calls these services, and the same code can be tested without starting a server.
 */
public final class ErpCore implements AutoCloseable {
    public final Db db;
    public final AuditService audit;
    public final SettingsService settings;
    public final AcademicService academic;
    public final StudentService students;
    public final StaffService staff;
    public final AuthService auth;
    public final AttendanceService attendance;
    public final TimetableService timetable;
    public final ExamService exams;
    public final DueService dues;
    public final DashboardService dashboard;
    public final GoogleClient google;
    public final FormsService forms;
    public final PortalSync portal;

    public ErpCore(Path dataDir, String googleClientId, String googleClientSecret, String secretKey) {
        this.db = new Db(dataDir.resolve("college-erp.sqlite"));
        Schema.init(db);

        SecretBox secrets = new SecretBox(dataDir, secretKey);
        this.audit = new AuditService(db);
        this.settings = new SettingsService(db);
        this.academic = new AcademicService(db);
        this.students = new StudentService(db);
        this.staff = new StaffService(db, audit);
        this.auth = new AuthService(db);
        this.attendance = new AttendanceService(db, audit);
        this.timetable = new TimetableService(db);
        this.exams = new ExamService(db, audit);
        this.dues = new DueService(db);
        this.dashboard = new DashboardService(db);
        this.google = new GoogleClient(googleClientId, googleClientSecret, dataDir, secrets);
        this.forms = new FormsService(db, google);
        PortalQueue queue = new PortalQueue(db, audit, staff, exams, attendance);
        this.portal = new PortalSync(db, settings, staff, queue, secrets, dataDir);
    }

    @Override
    public void close() {
        portal.close();
        db.close();
    }
}
