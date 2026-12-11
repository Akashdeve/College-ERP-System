import React, { useState } from 'react';

// Adds a form that was already made in Google Forms, using its link.
// kind: 'form' shows under Google Forms, 'sheet' shows under Excel Sheets.
export default function ImportPanel({ kind, classFilters, onDone, onCancel, onMessage }) {
  const [url, setUrl] = useState('');
  const [busy, setBusy] = useState(false);
  const label = kind === 'sheet' ? 'Sheet' : 'Form';

  async function handleImport() {
    if (!url.trim()) {
      onMessage('Paste the Google Form link first.');
      return;
    }
    try {
      setBusy(true);
      const result = await window.erpAPI.importForm({ ...classFilters, kind, url: url.trim() });
      onMessage(`${label} imported. It will show who filled it after you press Sync Responses.`);
      onDone(result.id);
    } catch (error) {
      onMessage(error.message);
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="registry-layout">
      <div className="page-card">
        <div className="page-card-header">
          <div>
            <h2>Import a Google {label}</h2>
            <p>
              Made it in Google Forms yourself? Paste its link here, and the ERP will show who filled it.
            </p>
          </div>
        </div>

        <div className="registry-form">
          <div className="field-group">
            <label>Google Form link</label>
            <input
              type="text"
              value={url}
              placeholder="https://docs.google.com/forms/d/.../edit"
              onChange={(e) => setUrl(e.target.value)}
            />
          </div>

          <div className="inline-message">
            The form needs a question named <strong>Register No</strong>. Students type their register number there,
            and that is how the ERP matches each reply to a student.
          </div>

          <div className="form-submit-row between">
            <button type="button" className="ghost-btn" onClick={onCancel} disabled={busy}>
              Cancel
            </button>
            <button type="button" className="primary-btn" onClick={handleImport} disabled={busy}>
              {busy ? 'Importing...' : `Import ${label}`}
            </button>
          </div>
        </div>
      </div>
    </div>
  );
}
