import React, { useCallback, useEffect, useState } from 'react';
import { firstName, formatDateTime, whatsappLink } from './shared';
import { exportResponsesXlsx } from './exportXlsx';
import ImportPanel from './ImportPanel';
import { usePinConfirm } from '../../components/PinConfirm';
import StatBar from '../../components/StatBar';

const QUESTION_TYPES = [
  { value: 'short_text', label: 'Short answer' },
  { value: 'paragraph', label: 'Paragraph' },
  { value: 'multiple_choice', label: 'Multiple choice' },
  { value: 'checkbox', label: 'Checkboxes' },
  { value: 'dropdown', label: 'Dropdown' },
  { value: 'date', label: 'Date' }
];

const CHOICE_TYPES = ['multiple_choice', 'checkbox', 'dropdown'];

const EMPTY_QUESTION = { label: '', type: 'short_text', required: false, optionsText: '' };

export default function FormsTab({ classFilters, googleConnected, onMessage, onOpenWhatsApp }) {
  const [forms, setForms] = useState([]);
  const [selectedId, setSelectedId] = useState(null);
  const [detail, setDetail] = useState(null);
  const [building, setBuilding] = useState(false);
  const [importing, setImporting] = useState(false);
  const [draftTitle, setDraftTitle] = useState('');
  const [draftQuestions, setDraftQuestions] = useState([{ ...EMPTY_QUESTION, label: 'Name', required: true }]);
  const [busy, setBusy] = useState(false);
  const requestPin = usePinConfirm();

  const loadForms = useCallback(async () => {
    try {
      const rows = await window.erpAPI.listForms(classFilters);
      setForms(rows);
      setSelectedId((prev) => (rows.some((f) => f.id === prev) ? prev : rows[0]?.id ?? null));
    } catch (error) {
      onMessage(error.message);
    }
  }, [classFilters, onMessage]);

  const loadDetail = useCallback(async () => {
    if (!selectedId) {
      setDetail(null);
      return;
    }
    try {
      setDetail(await window.erpAPI.getFormDetail(selectedId));
    } catch (error) {
      onMessage(error.message);
    }
  }, [selectedId, onMessage]);

  useEffect(() => {
    loadForms();
  }, [loadForms]);

  useEffect(() => {
    loadDetail();
  }, [loadDetail]);

  /* ---------- Builder: question cards ---------- */

  function updateQuestion(index, patch) {
    setDraftQuestions((prev) => prev.map((q, i) => (i === index ? { ...q, ...patch } : q)));
  }

  function removeQuestion(index) {
    setDraftQuestions((prev) => prev.filter((_, i) => i !== index));
  }

  function duplicateQuestion(index) {
    setDraftQuestions((prev) => {
      const copy = { ...prev[index] };
      return [...prev.slice(0, index + 1), copy, ...prev.slice(index + 1)];
    });
  }

  function moveQuestion(index, direction) {
    setDraftQuestions((prev) => {
      const target = index + direction;
      if (target < 0 || target >= prev.length) return prev;
      const next = [...prev];
      [next[index], next[target]] = [next[target], next[index]];
      return next;
    });
  }

  function resetBuilder() {
    setBuilding(false);
    setDraftTitle('');
    setDraftQuestions([{ ...EMPTY_QUESTION, label: 'Name', required: true }]);
  }

  async function handleCreate() {
    const title = draftTitle.trim();
    if (!title) {
      onMessage('Give the form a title.');
      return;
    }

    const questions = draftQuestions
      .filter((q) => q.label.trim())
      .map((q) => ({
        label: q.label.trim(),
        type: q.type,
        required: q.required,
        options: q.optionsText.split('\n').map((s) => s.trim()).filter(Boolean)
      }));

    if (!questions.length) {
      onMessage('Add at least one question.');
      return;
    }

    try {
      setBusy(true);
      const result = await window.erpAPI.createForm({ ...classFilters, title, questions });
      resetBuilder();
      await loadForms();
      setSelectedId(result.id);
      onMessage('Form created in Google Forms. Use Copy Link or the reminder buttons to send it.');
    } catch (error) {
      onMessage(error.message);
    } finally {
      setBusy(false);
    }
  }

  /* ---------- Actions on a form ---------- */

  // Removes this form from the ERP only. The Google file is not deleted.
  async function handleDelete() {
    const current = forms.find((item) => item.id === selectedId);
    if (!current) return;
    const confirmed = await requestPin(
      `Delete "${current.title}" from the ERP? Its responses are removed here. The Google file stays in your Google Drive.`
    );
    if (!confirmed) return;
    try {
      await window.erpAPI.deleteFormRecord(selectedId);
      onMessage('Removed from the ERP. The Google file is still in your Google Drive.');
      await loadForms();
    } catch (error) {
      onMessage(error?.message || 'Could not delete this form.');
    }
  }

  async function handleSync() {
    try {
      setBusy(true);
      const result = await window.erpAPI.syncForm(selectedId);
      await loadDetail();
      await loadForms();
      const unmatched = result.unmatched
        ? ` ${result.unmatched} could not be matched to a register number.`
        : '';
      onMessage(`Synced ${result.total} responses. ${result.matched} matched to students.${unmatched}`);
    } catch (error) {
      onMessage(error.message);
    } finally {
      setBusy(false);
    }
  }

  async function copyLink() {
    if (!detail) return;
    try {
      await navigator.clipboard.writeText(detail.form.responder_url);
      onMessage('Form link copied.');
    } catch {
      onMessage('Copy is blocked here. Select the link and copy it.');
    }
  }

  async function handleExport() {
    if (!selectedId) return;
    try {
      const sheet = await window.erpAPI.getSheetDetail(selectedId);
      const result = await exportResponsesXlsx(sheet);
      if (result.saved) onMessage(`Exported to ${result.path}`);
    } catch (error) {
      onMessage(error.message);
    }
  }

  function openInGoogle() {
    if (!detail) return;
    window.erpAPI.openExternal(detail.form.edit_url).catch((error) => onMessage(error.message));
  }

  function sendReminder(row) {
    if (!detail) return;
    const phone = row.phone || row.parent_phone;
    const message = `Hi ${firstName(row.student_name)}, please fill the ${detail.form.title} form: ${detail.form.responder_url}`;
    const link = whatsappLink(phone, message);
    if (!link) {
      onMessage(`${row.student_name} has no phone number saved.`);
      return;
    }
    if (onOpenWhatsApp) {
      onOpenWhatsApp(link);
    } else {
      window.erpAPI.openExternal(link).catch((error) => onMessage(error.message));
    }
  }

  /* ---------- Views ---------- */

  if (importing) {
    return (
      <ImportPanel
        kind="form"
        classFilters={classFilters}
        onMessage={onMessage}
        onCancel={() => setImporting(false)}
        onDone={async (id) => {
          setImporting(false);
          await loadForms();
          setSelectedId(id);
        }}
      />
    );
  }

  if (building) {
    return (
      <div className="registry-layout">
        <div className="page-card">
          <div className="page-card-header">
            <div>
              <h2>New Google Form</h2>
              <p>Register No is added first automatically, so each reply matches a student.</p>
            </div>
          </div>

          <div className="registry-form">
            <div className="field-group">
              <label>Form title</label>
              <input
                type="text"
                value={draftTitle}
                placeholder="e.g. Semester 4 Attendance Form"
                onChange={(e) => setDraftTitle(e.target.value)}
              />
            </div>

            <div className="custom-fields-box">
              <div className="custom-fields-list">
                <div className="fs-question">
                  <input type="text" value="Register No (added automatically)" disabled />
                  <input type="text" value="Short answer" disabled />
                  <span className="fs-required">Required</span>
                  <span />
                </div>

                {draftQuestions.map((q, index) => (
                  <div className="fs-question" key={index}>
                    <input
                      type="text"
                      placeholder="Question"
                      value={q.label}
                      onChange={(e) => updateQuestion(index, { label: e.target.value })}
                    />

                    <select value={q.type} onChange={(e) => updateQuestion(index, { type: e.target.value })}>
                      {QUESTION_TYPES.map((t) => (
                        <option key={t.value} value={t.value}>
                          {t.label}
                        </option>
                      ))}
                    </select>

                    <label className="fs-required">
                      <input
                        type="checkbox"
                        checked={q.required}
                        onChange={(e) => updateQuestion(index, { required: e.target.checked })}
                      />
                      Required
                    </label>

                    <div className="fs-card-actions">
                      <button type="button" className="ghost-btn" onClick={() => moveQuestion(index, -1)} disabled={index === 0} aria-label="Move up">
                        ↑
                      </button>
                      <button type="button" className="ghost-btn" onClick={() => moveQuestion(index, 1)} disabled={index === draftQuestions.length - 1} aria-label="Move down">
                        ↓
                      </button>
                      <button type="button" className="ghost-btn" onClick={() => duplicateQuestion(index)}>
                        Duplicate
                      </button>
                      <button type="button" className="table-btn delete" onClick={() => removeQuestion(index)}>
                        Remove
                      </button>
                    </div>

                    {CHOICE_TYPES.includes(q.type) ? (
                      <textarea
                        placeholder="One option per line"
                        value={q.optionsText}
                        onChange={(e) => updateQuestion(index, { optionsText: e.target.value })}
                      />
                    ) : null}
                  </div>
                ))}
              </div>

              <div style={{ marginTop: 12 }}>
                <button
                  type="button"
                  className="ghost-btn"
                  onClick={() => setDraftQuestions((prev) => [...prev, { ...EMPTY_QUESTION }])}
                >
                  + Add question
                </button>
              </div>
            </div>

            <div className="form-submit-row between">
              <button type="button" className="ghost-btn" onClick={resetBuilder} disabled={busy}>
                Cancel
              </button>
              <button type="button" className="primary-btn" onClick={handleCreate} disabled={busy}>
                {busy ? 'Creating...' : 'Create Form'}
              </button>
            </div>
          </div>
        </div>
      </div>
    );
  }

  return (
    <div className="registry-layout">
      <div className="page-card">
        <div className="page-card-header">
          <div>
            <h2>Forms in this class</h2>
            <p>Select a form to see who has filled it.</p>
          </div>
          <button
            type="button"
            className="primary-btn"
            onClick={() => setBuilding(true)}
            disabled={!googleConnected}
          >
            + New Form
          </button>
          <button
            type="button"
            className="secondary-btn"
            onClick={() => setImporting(true)}
            disabled={!googleConnected}
          >
            Import Google Form
          </button>
        </div>

        <div className="table-wrap">
          <table className="erp-table">
            <thead>
              <tr>
                <th>Form</th>
                <th>Created</th>
                <th>Filled</th>
                <th>Last Synced</th>
                <th></th>
              </tr>
            </thead>
            <tbody>
              {forms.length ? (
                forms.map((form) => (
                  <tr key={form.id} className={form.id === selectedId ? 'fs-row-selected' : ''}>
                    <td>{form.title}</td>
                    <td>{formatDateTime(form.created_at)}</td>
                    <td>
                      {form.filled_count} / {form.total}
                    </td>
                    <td>{form.last_synced_at ? formatDateTime(form.last_synced_at) : 'Never'}</td>
                    <td>
                      <button type="button" className="table-btn edit" onClick={() => setSelectedId(form.id)}>
                        {form.id === selectedId ? 'Viewing' : 'Open'}
                      </button>
                    </td>
                  </tr>
                ))
              ) : (
                <tr>
                  <td colSpan="5" className="no-data">
                    No forms for this class yet.
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </div>

      {detail ? (
        <>
          <div className="page-grid">
            <div className="stat-card lavender">
              <span>Students in Class</span>
              <strong>{detail.total}</strong>
            </div>
            <div className="stat-card green">
              <span>Filled</span>
              <strong>{detail.filled}</strong>
            </div>
            <div className="stat-card red">
              <span>Not Filled</span>
              <strong>{detail.total - detail.filled}</strong>
            </div>
            <div className="stat-card blue">
              <span>Last Synced</span>
              <strong style={{ fontSize: 16 }}>
                {detail.form.last_synced_at ? formatDateTime(detail.form.last_synced_at) : 'Never'}
              </strong>
            </div>

          <StatBar
            title="Responses"
            total={detail.total}
            segments={[
              { label: 'Filled', value: detail.filled, tone: 'good' },
              { label: 'Not filled', value: detail.total - detail.filled, tone: 'bad' }
            ]}
          />
          </div>

          <div className="page-card">
            <div className="page-card-header">
              <div>
                <h2>{detail.form.title}</h2>
                <p className="fs-link-text">{detail.form.responder_url}</p>
              </div>
              <div className="page-actions">
                <button type="button" className="ghost-btn" onClick={copyLink}>
                  Copy Link
                </button>
                <button type="button" className="ghost-btn" onClick={handleExport}>
                  Export .xlsx
                </button>
                <button type="button" className="ghost-btn" onClick={openInGoogle}>
                  Open in Google
                </button>
                <button type="button" className="danger-btn" onClick={handleDelete}>
                  Delete
                </button>
                <button type="button" className="secondary-btn" onClick={handleSync} disabled={busy || !googleConnected}>
                  {busy ? 'Syncing...' : 'Sync Responses'}
                </button>
              </div>
            </div>

            <div className="table-wrap">
              <table className="erp-table">
                <thead>
                  <tr>
                    <th>Register No</th>
                    <th>Student Name</th>
                    <th>Status</th>
                    <th>Submitted</th>
                    <th>Reminder</th>
                  </tr>
                </thead>
                <tbody>
                  {detail.rows.map((row) => (
                    <tr key={row.student_id}>
                      <td>{row.register_no}</td>
                      <td>{row.student_name}</td>
                      <td>
                        {row.filled ? (
                          <span className="status-chip present">Filled</span>
                        ) : (
                          <span className="badge pending">Not filled</span>
                        )}
                      </td>
                      <td>{row.filled ? formatDateTime(row.submitted_at) : '-'}</td>
                      <td>
                        {row.filled ? (
                          <span className="subtle-note">Done</span>
                        ) : (
                          <button type="button" className="table-btn edit" onClick={() => sendReminder(row)}>
                            Send on WhatsApp
                          </button>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        </>
      ) : (
        <div className="page-card">
          <div className="empty-state">
            <div>
              <h3>No form selected</h3>
              <p>Create a form for this class, then send the link to students on WhatsApp.</p>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
