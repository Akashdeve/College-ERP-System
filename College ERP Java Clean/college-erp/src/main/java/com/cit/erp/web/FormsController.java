package com.cit.erp.web;

import com.cit.erp.core.ErpCore;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Google sign-in, Forms and Sheets. */
@RestController
public class FormsController {
    private final ErpCore core;

    public FormsController(ErpCore core) {
        this.core = core;
    }

    @GetMapping("/api/google/status")
    public Map<String, Object> googleStatus() {
        return core.forms.googleStatus();
    }

    /** Step 1 of connecting: returns the Google page the browser must open. */
    @PostMapping("/api/google/connect")
    public Map<String, Object> googleConnect() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("authUrl", core.google.startConnect());
        return out;
    }

    /** Step 2: waits (up to two minutes) until the person finishes signing in on Google's page. */
    @PostMapping("/api/google/connect/wait")
    public Map<String, Object> googleConnectWait() {
        return core.google.awaitConnect();
    }

    @PostMapping("/api/google/cancel")
    public Map<String, Object> googleCancel() {
        return core.google.cancelConnect();
    }

    @PostMapping("/api/google/disconnect")
    public Map<String, Object> googleDisconnect() {
        return core.google.disconnect();
    }

    private static Map<String, Object> objects(Map<String, String> in) {
        return new LinkedHashMap<String, Object>(in);
    }

    @GetMapping("/api/forms")
    public List<Map<String, Object>> forms(@RequestParam Map<String, String> filters) {
        return core.forms.listForms(objects(filters));
    }

    @GetMapping("/api/forms/{id}")
    public Map<String, Object> formDetail(@PathVariable("id") String id) {
        return core.forms.formDetail(id);
    }

    @PostMapping("/api/forms")
    public Map<String, Object> createForm(@RequestBody Map<String, Object> payload) {
        return core.forms.createForm(payload);
    }

    @PostMapping("/api/forms/import")
    public Map<String, Object> importForm(@RequestBody Map<String, Object> payload) {
        return core.forms.importForm(payload);
    }

    @PostMapping("/api/forms/{id}/sync")
    public Map<String, Object> syncForm(@PathVariable("id") String id) {
        return core.forms.sync(id);
    }

    @DeleteMapping("/api/forms/{id}")
    public Map<String, Object> deleteForm(@PathVariable("id") String id) {
        return core.forms.delete(id);
    }

    @GetMapping("/api/sheets")
    public List<Map<String, Object>> sheets(@RequestParam Map<String, String> filters) {
        return core.forms.listSheets(objects(filters));
    }

    @GetMapping("/api/sheets/{id}")
    public Map<String, Object> sheetDetail(@PathVariable("id") String id) {
        return core.forms.sheetDetail(id);
    }

    @PostMapping("/api/sheets")
    public Map<String, Object> createSheet(@RequestBody Map<String, Object> payload) {
        return core.forms.createSheet(payload);
    }
}
