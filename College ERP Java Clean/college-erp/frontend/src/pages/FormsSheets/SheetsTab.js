import React, { useCallback, useEffect, useRef, useState } from 'react';
import { formatDateTime, firstName, whatsappLink } from './shared';
import { exportResponsesXlsx } from './exportXlsx';
import ImportPanel from './ImportPanel';
import { usePinConfirm } from '../../components/PinConfirm';
import StatBar from '../../components/StatBar';

const EMPTY_COLUMN = { label: '', type: 'text', required: false };

// Excel-style sheet builder: columns are typed across a header row.
// Typing in the last column and pressing Enter adds the next column, like Excel.
export default function SheetsTab({ classFilters, googleConnected, onMessage, onOpenWhatsApp }) {
  const [sheets, setSheets] = useState([]);
  const [selectedId, setSelectedId] = useState(null);
  const requestPin = usePinConfirm();
  const [detail, setDetail] = useState(null);
  const [building, setBuilding] = useState(false);
  const [importing, setImporting] = useState(false);
  const [draftTitle, setDraftTitle] = useState('');
  const [draftColumns, setDraftColumns] = useState([{ ...EMPTY_COLUMN, label: 'Address' }]);
  const [busy, setBusy] = useState(false);
  const focusIndexRef = useRef(null);
  const inputRefs = useRef({});

  const loadSheets = useCallback(async () => {
    try {
      const rows = await window.erpAPI.listSheets(classFilters);
      setSheets(rows);
      setSelectedId((prev) => (rows.some((s) => s.id === prev) ? prev : rows[0]?.id ?? null));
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
      setDetail(await window.erpAPI.getSheetDetail(selectedId));
    } catch (error) {
      onMessage(error.message);
    }
  }, [selectedId, onMessage]);

  useEffect(() => {
    loadSheets();
  }, [loadSheets]);

  useEffect(() => {
    loadDetail();
  }, [loadDetail]);

  // After Enter adds a column, move the cursor into the new header cell.
  useEffect(() => {
    if (focusIndexRef.current !== null) {
      const input = inputRefs.current[focusIndexRef.current];
      if (input) input.focus();
      focusIndexRef.current = null;
    }
  });

  /* ---------- Builder: header row ---------- */

  function updateColumn(index, patch) {
    setDraftColumns((prev) => prev.map((c, i) => (i === index ? { ...c, ...patch } : c)));
  }

  function insertColumnAfter(index) {
    setDraftColumns((prev) => {
      const next = [...prev.slice(0, index + 1), { ...EMPTY_COLUMN }, ...prev.slice(index + 1)];
      return next;
    });
    focusIndexRef.current = index + 1;
  }

  function removeColumn(index) {
    setDraftColumns((prev) => prev.filter((_, i) => i !== index));
  }

  function handleHeaderKeyDown(event, index) {
    if (event.key === 'Enter') {
      event.preventDefault();
      insertColumnAfter(index);
    }
  }

  function resetBuilder() {
    setBuilding(false);
    setDraftTitle('');
    setDraftColumns([{ ...EMPTY_COLUMN, label: 'Address' }]);
  }

  async function handleCreate() {
    const title = draftTitle.trim();
    if (!title) {
      onMessage('Give the sheet a name.');
      return;
    }

    const columns = draftColumns
      .filter((c) => c.label.trim())
      .map((c) => ({ label: c.label.trim(), type: c.type, required: c.required }));

    if (!columns.length) {
      onMessage('Type at least one column name.');
      return;
    }

    try {
      setBusy(true);
      const result = await window.erpAPI.createSheet({ ...classFilters, title, columns });
      resetBuilder();
      await loadSheets();
      setSelectedId(result.id);
      onMessage('Sheet created. Copy the link and send it to students.');
    } catch (error) {
      onMessage(error.message);
    } finally {
      setBusy(false);
    }
  }

  /* ---------- Actions on a sheet ---------- */

  // Removes this sheet from the ERP only. The Google file is not deleted.
  async function handleDelete() {
    const current = sheets.find((item) => item.id === selectedId);
    if (!current) return;
    const confirmed = await requestPin(
      `Delete "${current.title}" from the ERP? Its responses are removed here. The Google file stays in your Google Drive.`
    );
    if (!confirmed) return;
    try {
      await window.erpAPI.deleteFormRecord(selectedId);
      onMessage('Removed from the ERP. The Google file is still in your Google Drive.');
      await loadSheets();
    } catch (error) {
      onMessage(error?.message || 'Could not delete this sheet.');
    }
  }

  async function handleSync() {
    try {
      setBusy(true);
      const result = await window.erpAPI.syncForm(selectedId);
      await loadDetail();
      await loadSheets();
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
      await navigator.clipboard.writeText(detail.sheet.responder_url);
      onMessage('Sheet link copied.');
    } catch {
      onMessage('Copy is blocked here. Select the link and copy it.');
    }
  }

  async function handleExport() {
    if (!detail) return;
    try {
      const result = await exportResponsesXlsx(detail);
      if (result.saved) onMessage(`Exported to ${result.path}`);
    } catch (error) {
      onMessage(error.message);
    }
  }

  function openInGoogle() {
    if (!detail) return;
    window.erpAPI.openExternal(detail.sheet.edit_url).catch((error) => onMessage(error.message));
  }

  function sendReminder(row) {
    if (!detail) return;
    const phone = row.phone || row.parent_phone;
    const message = `Hi ${firstName(row.student_name)}, please fill the ${detail.sheet.title} sheet: ${detail.sheet.responder_url}`;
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
        kind="sheet"
        classFilters={classFilters}
        onMessage={onMessage}
        onCancel={() => setImporting(false)}
        onDone={async (id) => {
          setImporting(false);
          await loadSheets();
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
              <h2>New Sheet</h2>
              <p>Type column names across the header row. Press Enter to add the next column, like Excel.</p>
            </div>
          </div>

          <div className="registry-form">
            <div className="field-group">
              <label>Sheet name</label>
              <input
                type="text"
                value={draftTitle}
                placeholder="e.g. Hostel Details"
                onChange={(e) => setDraftTitle(e.target.value)}
              />
            </div>

            <div className="table-wrap">
              <table className="erp-table">
                <thead>
                  <tr>
                    <th style={{ width: 70 }}>#</th>
                    <th>Register No</th>
                    {draftColumns.map((col, index) => (
                      <th key={index} style={{ minWidth: 170 }}>
                        <input
                          type="text"
                          ref={(el) => {
                            inputRefs.current[index] = el;
                          }}
                          placeholder={`Column ${index + 1}`}
                          value={col.label}
                          onChange={(e) => updateColumn(index, { label: e.target.value })}
                          onKeyDown={(e) => handleHeaderKeyDown(e, index)}
                        />
                        <div className="fs-toolbar" style={{ marginTop: 8, gap: 6 }}>
                          <select value={col.type} onChange={(e) => updateColumn(index, { type: e.target.value })}>
                            <option value="text">Text</option>
                            <option value="date">Date</option>
                          </select>
                          <label className="fs-required">
                            <input
                              type="checkbox"
                              checked={col.required}
                              onChange={(e) => updateColumn(index, { required: e.target.checked })}
                            />
                            Required
                          </label>
                          <button type="button" className="table-btn delete" onClick={() => removeColumn(index)}>
                            Remove
                          </button>
                        </div>
                      </th>
                    ))}
                    <th style={{ width: 80 }}>
                      <button
                        type="button"
                        className="ghost-btn"
                        onClick={() => insertColumnAfter(draftColumns.length - 1)}
                      >
                        + Column
                      </button>
                    </th>
                  </tr>
                </thead>
                <tbody>
                  <tr>
                    <td>Preview</td>
                    <td>Filled by student</td>
                    {draftColumns.map((col, index) => (
                      <td key={index} className="subtle-note">
                        {col.type === 'date' ? 'dd-mm-yyyy' : 'Answer'}
                      </td>
                    ))}
                    <td></td>
                  </tr>
                </tbody>
              </table>
            </div>

            <div className="form-submit-row between">
              <button type="button" className="ghost-btn" onClick={resetBuilder} disabled={busy}>
                Cancel
              </button>
              <button type="button" className="primary-btn" onClick={handleCreate} disabled={busy}>
                {busy ? 'Creating...' : 'Create Sheet'}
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
            <h2>Sheets in this class</h2>
            <p>Students fill a row each, and you see it live.</p>
          </div>
          <button
            type="button"
            className="primary-btn"
            onClick={() => setBuilding(true)}
            disabled={!googleConnected}
          >
            + New Sheet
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
                <th>Sheet</th>
                <th>Columns</th>
                <th>Filled</th>
                <th>Last Synced</th>
                <th></th>
              </tr>
            </thead>
            <tbody>
              {sheets.length ? (
                sheets.map((sheet) => (
                  <tr key={sheet.id} className={sheet.id === selectedId ? 'fs-row-selected' : ''}>
                    <td>{sheet.title}</td>
                    <td>{sheet.column_count}</td>
                    <td>
                      {sheet.filled_count} / {sheet.total}
                    </td>
                    <td>{sheet.last_synced_at ? formatDateTime(sheet.last_synced_at) : 'Never'}</td>
                    <td>
                      <button type="button" className="table-btn edit" onClick={() => setSelectedId(sheet.id)}>
                        {sheet.id === selectedId ? 'Viewing' : 'Open'}
                      </button>
                    </td>
                  </tr>
                ))
              ) : (
                <tr>
                  <td colSpan="5" className="no-data">
                    No sheets for this class yet.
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
                {detail.sheet.last_synced_at ? formatDateTime(detail.sheet.last_synced_at) : 'Never'}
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
                <h2>{detail.sheet.title}</h2>
                <p className="fs-link-text">{detail.sheet.responder_url}</p>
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
                    {detail.columns.map((col) => (
                      <th key={col.key}>{col.label}</th>
                    ))}
                    <th>Status</th>
                    <th>Reminder</th>
                  </tr>
                </thead>
                <tbody>
                  {detail.rows.map((row) => (
                    <tr key={row.student_id}>
                      <td>{row.register_no}</td>
                      <td>{row.student_name}</td>
                      {detail.columns.map((col) => (
                        <td key={col.key}>{row.values[col.key] || '-'}</td>
                      ))}
                      <td>
                        {row.filled ? (
                          <span className="status-chip present">Filled</span>
                        ) : (
                          <span className="badge pending">Not filled</span>
                        )}
                      </td>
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
              <h3>No sheet selected</h3>
              <p>Create a sheet for this class, then send the link to students.</p>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
