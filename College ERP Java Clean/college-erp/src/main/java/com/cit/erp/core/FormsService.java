package com.cit.erp.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Forms and Sheets. A "sheet" is a Google Form whose questions are the sheet's columns. Students
 * fill one row each (their own response) and the ERP shows all responses as a grid with
 * Filled / Not filled per student.
 */
public final class FormsService {
    private static final List<String> FORM_FIELD_TYPES =
            Arrays.asList("short_text", "paragraph", "multiple_choice", "checkbox", "dropdown", "date");
    private static final List<String> CHOICE_TYPES = Arrays.asList("multiple_choice", "checkbox", "dropdown");
    private static final List<String> SHEET_COLUMN_TYPES = Arrays.asList("text", "date");

    private final Db db;
    private final GoogleClient google;

    public FormsService(Db db, GoogleClient google) {
        this.db = db;
        this.google = google;
    }

    /* ----------------------------------- helpers ---------------------------------- */

    private static Map<String, Object> registerQuestion() {
        Map<String, Object> q = new LinkedHashMap<>();
        q.put("label", "Register No");
        q.put("type", "short_text");
        q.put("required", true);
        q.put("options", new ArrayList<>());
        return q;
    }

    private static long[] requireClass(Map<String, Object> payload) {
        long batchId = V.l(V.get(payload, "batch_id"));
        long yearId = V.l(V.get(payload, "study_year_id"));
        long sectionId = V.l(V.get(payload, "section_id"));
        if (batchId == 0 || yearId == 0 || sectionId == 0) throw new ErpException("Select batch, year, and section first");
        return new long[] {batchId, yearId, sectionId};
    }

    private List<Map<String, Object>> classStudents(Object batchId, Object yearId, Object sectionId) {
        return db.query("SELECT id, register_no, student_name, phone, parent_phone FROM students"
                + " WHERE batch_id = ? AND study_year_id = ? AND section_id = ?"
                + " ORDER BY register_no COLLATE NOCASE ASC", batchId, yearId, sectionId);
    }

    /** Latest response per student for one form, keyed by student id. */
    private Map<Object, Map<String, Object>> latestResponses(Object formId) {
        List<Map<String, Object>> rows = db.query("SELECT student_id, submitted_at, answers_json FROM form_responses"
                + " WHERE form_id = ? AND student_id IS NOT NULL ORDER BY submitted_at DESC", formId);
        Map<Object, Map<String, Object>> byStudent = new HashMap<>();
        for (Map<String, Object> r : rows) byStudent.putIfAbsent(r.get("student_id"), r);
        return byStudent;
    }

    /** One Google answer as display text. */
    private static String answerText(Map<String, Object> answers, String googleQuestionId) {
        Map<String, Object> answer = V.map(V.map(V.map(answers).get(googleQuestionId)).get("textAnswers"));
        List<String> values = new ArrayList<>();
        for (Object a : V.list(answer.get("answers"))) values.add(V.text(V.map(a).get("value")));
        return String.join(", ", values);
    }

    /* ------------------------------------ Google ---------------------------------- */

    public Map<String, Object> googleStatus() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("configured", google.isConfigured());
        m.put("connected", google.isConnected());
        return m;
    }

    /* --------------------------------------- lists --------------------------------- */

    private List<Map<String, Object>> listByKind(Map<String, Object> filters, String kind) {
        long[] cls = requireClass(filters);
        int total = classStudents(cls[0], cls[1], cls[2]).size();
        List<Map<String, Object>> rows = db.query("SELECT f.id, f.title, f.created_at, f.last_synced_at,"
                + " (SELECT COUNT(DISTINCT fr.student_id) FROM form_responses fr"
                + "   WHERE fr.form_id = f.id AND fr.student_id IS NOT NULL) AS filled_count,"
                + " (SELECT COUNT(*) FROM form_questions q WHERE q.form_id = f.id AND q.position > 0) AS column_count"
                + " FROM forms f WHERE f.batch_id = ? AND f.study_year_id = ? AND f.section_id = ? AND f.kind = ?"
                + " ORDER BY f.id DESC", cls[0], cls[1], cls[2], kind);
        for (Map<String, Object> row : rows) row.put("total", total);
        return rows;
    }

    public List<Map<String, Object>> listForms(Map<String, Object> filters) {
        return listByKind(filters, "form");
    }

    public List<Map<String, Object>> listSheets(Map<String, Object> filters) {
        return listByKind(filters, "sheet");
    }

    private static String editUrl(Object googleFormId) {
        return "https://docs.google.com/forms/d/" + googleFormId + "/edit";
    }

    public Map<String, Object> formDetail(Object id) {
        Map<String, Object> form = db.one("SELECT * FROM forms WHERE id = ? AND kind = ?", V.n(id), "form");
        if (form == null) throw new ErpException("Form not found");

        List<Map<String, Object>> students = classStudents(form.get("batch_id"), form.get("study_year_id"), form.get("section_id"));
        Map<Object, Map<String, Object>> responses = latestResponses(form.get("id"));

        List<Object> rows = new ArrayList<>();
        long filled = 0;
        for (Map<String, Object> s : students) {
            Map<String, Object> response = responses.get(s.get("id"));
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("student_id", s.get("id"));
            row.put("register_no", s.get("register_no"));
            row.put("student_name", s.get("student_name"));
            row.put("phone", V.s(s.get("phone")));
            row.put("parent_phone", V.s(s.get("parent_phone")));
            row.put("filled", response != null);
            row.put("submitted_at", response == null ? "" : V.s(response.get("submitted_at")));
            if (response != null) filled++;
            rows.add(row);
        }

        Map<String, Object> info = new LinkedHashMap<>();
        info.put("id", form.get("id"));
        info.put("title", form.get("title"));
        info.put("responder_url", form.get("responder_url"));
        info.put("edit_url", editUrl(form.get("google_form_id")));
        info.put("last_synced_at", form.get("last_synced_at"));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("form", info);
        result.put("total", rows.size());
        result.put("filled", filled);
        result.put("rows", rows);
        return result;
    }

    public Map<String, Object> sheetDetail(Object id) {
        // Works for any form: a sheet is a form whose questions are its columns.
        Map<String, Object> sheet = db.one("SELECT * FROM forms WHERE id = ?", V.n(id));
        if (sheet == null) throw new ErpException("Sheet not found");

        List<Map<String, Object>> questions = db.query("SELECT position, label, field_type, google_question_id"
                + " FROM form_questions WHERE form_id = ? ORDER BY position ASC", sheet.get("id"));
        List<Map<String, Object>> students = classStudents(sheet.get("batch_id"), sheet.get("study_year_id"), sheet.get("section_id"));
        Map<Object, Map<String, Object>> responses = latestResponses(sheet.get("id"));

        List<Map<String, Object>> columns = new ArrayList<>();
        for (Map<String, Object> q : questions.subList(Math.min(1, questions.size()), questions.size())) {
            Map<String, Object> c = new LinkedHashMap<>();
            c.put("key", V.text(q.get("position")));
            c.put("label", q.get("label"));
            c.put("type", q.get("field_type"));
            c.put("google_question_id", q.get("google_question_id"));
            columns.add(c);
        }

        List<Object> rows = new ArrayList<>();
        long filled = 0;
        for (Map<String, Object> s : students) {
            Map<String, Object> response = responses.get(s.get("id"));
            Map<String, Object> answers = response == null ? new LinkedHashMap<>()
                    : Json.parseObject((String) response.get("answers_json"));
            Map<String, Object> values = new LinkedHashMap<>();
            for (Map<String, Object> c : columns) {
                values.put((String) c.get("key"), response == null ? "" : answerText(answers, V.s(c.get("google_question_id"))));
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("student_id", s.get("id"));
            row.put("register_no", s.get("register_no"));
            row.put("student_name", s.get("student_name"));
            row.put("filled", response != null);
            row.put("submitted_at", response == null ? "" : V.s(response.get("submitted_at")));
            row.put("values", values);
            if (response != null) filled++;
            rows.add(row);
        }

        List<Object> publicColumns = new ArrayList<>();
        for (Map<String, Object> c : columns) {
            Map<String, Object> out = new LinkedHashMap<>(c);
            out.remove("google_question_id");
            publicColumns.add(out);
        }

        Map<String, Object> info = new LinkedHashMap<>();
        info.put("id", sheet.get("id"));
        info.put("title", sheet.get("title"));
        info.put("responder_url", sheet.get("responder_url"));
        info.put("edit_url", editUrl(sheet.get("google_form_id")));
        info.put("last_synced_at", sheet.get("last_synced_at"));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("sheet", info);
        result.put("columns", publicColumns);
        result.put("total", rows.size());
        result.put("filled", filled);
        result.put("rows", rows);
        return result;
    }

    /* -------------------------------------- create --------------------------------- */

    /** Creates in Google first. If that fails, nothing is saved here. */
    private Map<String, Object> createFormRecord(long[] cls, String kind, String title, List<Map<String, Object>> questions) {
        Map<String, Object> created = google.createForm(title, questions);
        List<Object> questionIds = V.list(created.get("questionIds"));

        String stamp = V.now();
        long id = db.tx(() -> {
            long formId = db.insert("INSERT INTO forms (kind, title, batch_id, study_year_id, section_id,"
                            + " google_form_id, responder_url, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    kind, title, cls[0], cls[1], cls[2], created.get("formId"), V.s(created.get("responderUri")), stamp, stamp);
            for (int i = 0; i < questions.size(); i++) {
                Map<String, Object> q = questions.get(i);
                db.exec("INSERT INTO form_questions (form_id, position, label, field_type, options_json, required,"
                                + " google_question_id) VALUES (?, ?, ?, ?, ?, ?, ?)",
                        formId, i, q.get("label"), q.get("type"), Json.stringify(q.get("options")),
                        V.truthy(q.get("required")) ? 1 : 0, i < questionIds.size() ? V.s(questionIds.get(i)) : "");
            }
            return formId;
        });

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("id", id);
        return result;
    }

    public Map<String, Object> createForm(Map<String, Object> payload) {
        long[] cls = requireClass(payload);
        String title = V.trim(V.get(payload, "title"));
        if (title.isEmpty()) throw new ErpException("Form title is required");

        List<Map<String, Object>> questions = new ArrayList<>();
        for (Object item : V.list(payload.get("questions"))) {
            Map<String, Object> raw = V.map(item);
            Map<String, Object> q = new LinkedHashMap<>();
            q.put("label", V.trim(raw.get("label")));
            q.put("type", V.s(raw.get("type"), "short_text"));
            q.put("required", V.truthy(raw.get("required")));
            List<Object> options = new ArrayList<>();
            for (Object o : V.list(raw.get("options"))) {
                String t = V.text(o).trim();
                if (!t.isEmpty()) options.add(t);
            }
            q.put("options", options);
            questions.add(q);
        }
        if (questions.isEmpty()) throw new ErpException("Add at least one question");

        for (Map<String, Object> q : questions) {
            String label = (String) q.get("label");
            String type = (String) q.get("type");
            if (label.isEmpty()) throw new ErpException("Every question needs text");
            if (!FORM_FIELD_TYPES.contains(type)) throw new ErpException("Unknown question type: " + type);
            if (CHOICE_TYPES.contains(type) && V.list(q.get("options")).isEmpty()) {
                throw new ErpException("Add at least one option for \"" + label + "\"");
            }
        }

        List<Map<String, Object>> all = new ArrayList<>();
        all.add(registerQuestion());
        all.addAll(questions);
        return createFormRecord(cls, "form", title, all);
    }

    public Map<String, Object> createSheet(Map<String, Object> payload) {
        long[] cls = requireClass(payload);
        String title = V.trim(V.get(payload, "title"));
        if (title.isEmpty()) throw new ErpException("Sheet name is required");

        List<Object> input = V.list(payload.get("columns"));
        if (input.isEmpty()) throw new ErpException("Add at least one column");

        List<Map<String, Object>> all = new ArrayList<>();
        all.add(registerQuestion());
        for (Object item : input) {
            Map<String, Object> c = V.map(item);
            String label = V.trim(c.get("label"));
            String type = V.s(c.get("type"), "text");
            if (label.isEmpty()) throw new ErpException("Every column needs a name");
            if (!SHEET_COLUMN_TYPES.contains(type)) throw new ErpException("Unknown column type: " + type);
            Map<String, Object> q = new LinkedHashMap<>();
            q.put("label", label);
            q.put("type", type.equals("date") ? "date" : "short_text");
            q.put("required", V.truthy(c.get("required")));
            q.put("options", new ArrayList<>());
            all.add(q);
        }
        return createFormRecord(cls, "sheet", title, all);
    }

    /* --------------------------------------- sync ---------------------------------- */

    public Map<String, Object> sync(Object id) {
        Map<String, Object> form = db.one("SELECT * FROM forms WHERE id = ?", V.n(id));
        if (form == null) throw new ErpException("Form not found");

        Map<String, Object> register = db.one(
                "SELECT google_question_id FROM form_questions WHERE form_id = ? AND position = 0", form.get("id"));
        String registerQuestionId = register == null ? "" : V.s(register.get("google_question_id"));

        List<Object> responses = google.listResponses((String) form.get("google_form_id"));

        Map<String, Object> byRegister = new HashMap<>();
        for (Map<String, Object> s : db.query("SELECT id, register_no FROM students")) {
            byRegister.put(V.text(s.get("register_no")).trim().toUpperCase(), s.get("id"));
        }

        return db.tx(() -> {
            long matched = 0, unmatched = 0;
            for (Object item : responses) {
                Map<String, Object> response = V.map(item);
                Map<String, Object> answers = V.map(response.get("answers"));
                String submitted = answerText(answers, registerQuestionId).trim();
                Object studentId = byRegister.get(submitted.toUpperCase());
                if (studentId != null) matched++;
                else unmatched++;

                db.exec("INSERT INTO form_responses (form_id, google_response_id, student_id, register_no_submitted,"
                                + " submitted_at, answers_json) VALUES (?, ?, ?, ?, ?, ?)"
                                + " ON CONFLICT(google_response_id) DO UPDATE SET student_id = excluded.student_id,"
                                + " register_no_submitted = excluded.register_no_submitted,"
                                + " submitted_at = excluded.submitted_at, answers_json = excluded.answers_json",
                        form.get("id"), response.get("responseId"), studentId, submitted,
                        V.s(response.get("lastSubmittedTime"), V.s(response.get("createTime"))), Json.stringify(answers));
            }
            String stamp = V.now();
            db.exec("UPDATE forms SET last_synced_at = ?, updated_at = ? WHERE id = ?", stamp, stamp, form.get("id"));

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("success", true);
            result.put("total", responses.size());
            result.put("matched", matched);
            result.put("unmatched", unmatched);
            return result;
        });
    }

    /* -------------------------------------- import --------------------------------- */
    // Adds a form that was made in Google Forms directly. The "Register No" question is moved to
    // the front so it works the same way as forms created in the ERP.

    private static String parseFormId(Object text) {
        Matcher m = Pattern.compile("/forms/d/([A-Za-z0-9_-]+)").matcher(V.s(text));
        return m.find() ? m.group(1) : "";
    }

    private static String questionTypeOf(Map<String, Object> question) {
        if (question.get("textQuestion") != null) {
            return V.truthy(V.map(question.get("textQuestion")).get("paragraph")) ? "paragraph" : "short_text";
        }
        if (question.get("choiceQuestion") != null) {
            String type = V.s(V.map(question.get("choiceQuestion")).get("type"));
            if (type.equals("CHECKBOX")) return "checkbox";
            if (type.equals("DROP_DOWN")) return "dropdown";
            return "multiple_choice";
        }
        if (question.get("dateQuestion") != null) return "date";
        return "short_text";
    }

    public Map<String, Object> importForm(Map<String, Object> payload) {
        long[] cls = requireClass(payload);
        String kind = "sheet".equals(payload.get("kind")) ? "sheet" : "form";
        String url = V.s(payload.get("url"));

        if (Pattern.compile("/forms/d/e/").matcher(url).find()) {
            throw new ErpException("This is the form link for students (it has /forms/d/e/). Paste the edit link instead: "
                    + "open the form in Google Forms and copy the address that ends with /edit.");
        }
        String formId = parseFormId(url);
        if (formId.isEmpty()) throw new ErpException("Paste the Google Form edit link (it contains /forms/d/ and ends with /edit)");
        if (db.one("SELECT id FROM forms WHERE google_form_id = ?", formId) != null) {
            throw new ErpException("This form is already in the ERP");
        }

        Map<String, Object> full;
        try {
            full = google.getForm(formId);
        } catch (ErpException e) {
            if (V.s(e.getMessage()).toLowerCase().contains("not found")) {
                throw new ErpException("Google could not find this form with the account connected in the ERP. "
                        + "Check that the form was made with that same Google account. "
                        + "If not, press Disconnect Google, then Connect Google, and sign in with the account that owns the form.");
            }
            throw e;
        }

        List<Map<String, Object>> questions = new ArrayList<>();
        for (Object item : V.list(full.get("items"))) {
            Map<String, Object> question = V.map(V.map(V.map(item).get("questionItem")).get("question"));
            if (question.isEmpty()) continue;
            List<Object> options = new ArrayList<>();
            if (question.get("choiceQuestion") != null) {
                for (Object o : V.list(V.map(question.get("choiceQuestion")).get("options"))) {
                    Object value = V.map(o).get("value");
                    if (V.truthy(value)) options.add(value);
                }
            }
            Map<String, Object> q = new LinkedHashMap<>();
            q.put("label", V.trim(V.map(item).get("title")));
            q.put("type", questionTypeOf(question));
            q.put("required", V.truthy(question.get("required")));
            q.put("options", options);
            q.put("googleQuestionId", V.s(question.get("questionId")));
            questions.add(q);
        }

        int registerIndex = -1;
        for (int i = 0; i < questions.size(); i++) {
            if (Pattern.compile("register", Pattern.CASE_INSENSITIVE).matcher((String) questions.get(i).get("label")).find()) {
                registerIndex = i;
                break;
            }
        }
        if (registerIndex == -1) {
            throw new ErpException("This Google Form needs a question named \"Register No\". Add it in Google Forms, then import again.");
        }
        List<Map<String, Object>> ordered = new ArrayList<>();
        ordered.add(questions.remove(registerIndex));
        ordered.addAll(questions);

        String stamp = V.now();
        Map<String, Object> info = V.map(full.get("info"));
        long id = db.tx(() -> {
            long newId = db.insert("INSERT INTO forms (kind, title, batch_id, study_year_id, section_id, google_form_id,"
                            + " responder_url, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    kind, V.s(info.get("title"), "Imported form"), cls[0], cls[1], cls[2], formId,
                    V.s(full.get("responderUri")), stamp, stamp);
            for (int i = 0; i < ordered.size(); i++) {
                Map<String, Object> q = ordered.get(i);
                db.exec("INSERT INTO form_questions (form_id, position, label, field_type, options_json, required,"
                                + " google_question_id) VALUES (?, ?, ?, ?, ?, ?, ?)",
                        newId, i, q.get("label"), q.get("type"), Json.stringify(q.get("options")),
                        V.truthy(q.get("required")) ? 1 : 0, q.get("googleQuestionId"));
            }
            return newId;
        });

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("id", id);
        return result;
    }

    /** Removes a form or sheet from the ERP. Its Google file is not touched. */
    public Map<String, Object> delete(Object id) {
        long formId = V.l(id);
        if (formId == 0) throw new ErpException("Choose a form or sheet to delete");
        if (db.one("SELECT id FROM forms WHERE id = ?", formId) == null) {
            throw new ErpException("This form or sheet is already deleted");
        }
        db.txRun(() -> {
            db.exec("DELETE FROM form_responses WHERE form_id = ?", formId);
            db.exec("DELETE FROM form_questions WHERE form_id = ?", formId);
            db.exec("DELETE FROM forms WHERE id = ?", formId);
        });
        return StudentService.ok();
    }
}
