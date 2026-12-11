package com.cit.erp.web;

import com.cit.erp.core.ErpCore;
import jakarta.servlet.http.HttpSession;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Students, staff, attendance, timetable, exams and dues. */
@RestController
public class RecordsController {
    private final ErpCore core;

    public RecordsController(ErpCore core) {
        this.core = core;
    }

    /* ----------------------------------- students ---------------------------------- */

    @GetMapping("/api/students")
    public List<Map<String, Object>> students(@RequestParam Map<String, String> filters) {
        return core.students.list(filters);
    }

    @PostMapping("/api/students")
    public Map<String, Object> addStudent(@RequestBody Map<String, Object> payload) {
        return core.students.add(payload);
    }

    @PutMapping("/api/students")
    public Map<String, Object> updateStudent(@RequestBody Map<String, Object> payload) {
        return core.students.update(payload);
    }

    @DeleteMapping("/api/students/{id}")
    public Map<String, Object> deleteStudent(@PathVariable("id") String id) {
        return core.students.delete(id);
    }

    @PostMapping("/api/students/bulk-import")
    public Map<String, Object> bulkImport(@RequestBody Map<String, Object> payload) {
        return core.students.bulkImport(payload);
    }

    /* ------------------------------------- staff ------------------------------------ */

    @GetMapping("/api/staff")
    public List<Map<String, Object>> staff(@RequestParam Map<String, String> filters) {
        return core.staff.list(filters);
    }

    @PostMapping("/api/staff")
    public Map<String, Object> addStaff(@RequestBody Map<String, Object> payload, HttpSession session) {
        return core.staff.add(payload, SessionUser.actor(session));
    }

    @PutMapping("/api/staff")
    public Map<String, Object> updateStaff(@RequestBody Map<String, Object> payload, HttpSession session) {
        return core.staff.update(payload, SessionUser.actor(session));
    }

    @DeleteMapping("/api/staff/{id}")
    public Map<String, Object> deleteStaff(@PathVariable("id") String id, HttpSession session) {
        return core.staff.delete(id, SessionUser.actor(session));
    }

    /* ---------------------------------- attendance ---------------------------------- */

    @GetMapping("/api/attendance")
    public List<Map<String, Object>> attendance(@RequestParam Map<String, String> filters) {
        return core.attendance.list(filters);
    }

    @PostMapping("/api/attendance")
    public Map<String, Object> saveAttendance(@RequestBody Map<String, Object> payload, HttpSession session) {
        return core.attendance.save(payload, SessionUser.actor(session));
    }

    /* ----------------------------------- timetable ---------------------------------- */

    @GetMapping("/api/timetable")
    public Map<String, Object> timetable(@RequestParam Map<String, String> filters) {
        return core.timetable.get(filters);
    }

    @PutMapping("/api/timetable")
    public Map<String, Object> saveTimetable(@RequestBody Map<String, Object> payload) {
        return core.timetable.save(payload);
    }

    /* ------------------------------------- exams ------------------------------------ */

    @GetMapping("/api/exams/subjects")
    public List<String> subjects(@RequestParam Map<String, String> filters) {
        return core.exams.subjects(filters);
    }

    @PostMapping("/api/exams/subjects")
    public Map<String, Object> addSubject(@RequestBody Map<String, Object> payload, HttpSession session) {
        return core.exams.addCustomSubject(payload, SessionUser.actor(session));
    }

    @GetMapping("/api/exams/entries")
    public List<Map<String, Object>> examEntries(@RequestParam Map<String, String> filters) {
        return core.exams.entries(filters);
    }

    @PostMapping("/api/exams/entries")
    public Map<String, Object> saveExamEntries(@RequestBody Map<String, Object> payload, HttpSession session) {
        return core.exams.save(payload, SessionUser.actor(session));
    }

    /* -------------------------------------- dues ------------------------------------ */

    @GetMapping("/api/dues")
    public List<Map<String, Object>> dues(@RequestParam Map<String, String> filters) {
        return core.dues.records(new java.util.LinkedHashMap<String, Object>(filters));
    }

    @GetMapping("/api/dues/titles")
    public List<String> dueTitles(@RequestParam Map<String, String> filters) {
        return core.dues.titles(filters);
    }

    @PostMapping("/api/dues")
    public Map<String, Object> createDue(@RequestBody Map<String, Object> payload) {
        return core.dues.create(payload);
    }

    @PostMapping("/api/dues/payments")
    public Map<String, Object> savePayments(@RequestBody Map<String, Object> payload) {
        return core.dues.updateStatus(payload);
    }

    @PostMapping("/api/dues/delete-list")
    public Map<String, Object> deleteDueList(@RequestBody Map<String, Object> payload) {
        return core.dues.deleteList(payload);
    }
}
