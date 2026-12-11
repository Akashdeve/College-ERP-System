package com.cit.erp.web;

import com.cit.erp.core.ErpCore;
import java.util.Map;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Student portal connection settings and manual sync. */
@RestController
@RequestMapping("/api/portal")
public class PortalController {
    private final ErpCore core;

    public PortalController(ErpCore core) {
        this.core = core;
    }

    @GetMapping
    public Map<String, Object> status() {
        return core.portal.status();
    }

    @PostMapping("/probe")
    public Map<String, Object> probe(@RequestBody Map<String, Object> payload) {
        return core.portal.probe(payload.get("url"));
    }

    @PutMapping
    public Map<String, Object> save(@RequestBody Map<String, Object> payload) {
        return core.portal.save(payload);
    }

    @PostMapping("/sync")
    public Map<String, Object> syncNow() {
        return core.portal.syncNow();
    }

    @DeleteMapping
    public Map<String, Object> clear() {
        return core.portal.clear();
    }
}
