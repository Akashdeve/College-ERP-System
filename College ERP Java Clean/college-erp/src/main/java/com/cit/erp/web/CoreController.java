package com.cit.erp.web;

import com.cit.erp.core.ErpCore;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Settings, dashboard, academic structure and the activity log. */
@RestController
public class CoreController {
    private final ErpCore core;

    public CoreController(ErpCore core) {
        this.core = core;
    }

    @GetMapping("/api/settings")
    public Map<String, Object> settings() {
        return core.settings.get();
    }

    @PutMapping("/api/settings")
    public Map<String, Object> saveSettings(@RequestBody Map<String, Object> payload) {
        return core.settings.save(payload);
    }

    @GetMapping("/api/dashboard")
    public Map<String, Object> dashboard(@RequestParam Map<String, String> filters) {
        return core.dashboard.get(filters);
    }

    @GetMapping("/api/academic/structure")
    public List<Map<String, Object>> structure() {
        return core.academic.structure();
    }

    @PostMapping("/api/academic/batches")
    public Map<String, Object> createBatch(@RequestBody Map<String, Object> payload) {
        return core.academic.createBatch(payload);
    }

    @PostMapping("/api/academic/years")
    public Map<String, Object> createYear(@RequestBody Map<String, Object> payload) {
        return core.academic.createStudyYear(payload);
    }

    @PostMapping("/api/academic/sections")
    public Map<String, Object> createSection(@RequestBody Map<String, Object> payload) {
        return core.academic.createSection(payload);
    }

    @GetMapping("/api/audit")
    public List<Map<String, Object>> audit(@RequestParam Map<String, String> filters) {
        return core.audit.list(filters);
    }
}
