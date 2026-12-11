import React, { useCallback, useEffect, useState } from 'react';

// Who changed what, and the old and new values. Read-only.
const ACTION_FILTERS = [
  { value: '', label: 'All activity' },
  { value: 'login', label: 'Sign-ins' },
  { value: 'marks', label: 'Marks' },
  { value: 'attendance', label: 'Attendance' },
  { value: 'staff', label: 'Staff details' },
  { value: 'subject', label: 'Subjects added' }
];

const ACTION_NAMES = {
  login: 'Signed in',
  'marks.change': 'Mark changed',
  'attendance.change': 'Attendance changed',
  'staff.add': 'Staff added',
  'staff.update': 'Staff updated',
  'staff.subjects': 'Subjects changed',
  'staff.delete': 'Staff removed',
  'subject.add': 'Subject added'
};

function formatTime(value) {
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString();
}

export default function ActivityLog() {
  const [rows, setRows] = useState([]);
  const [search, setSearch] = useState('');
  const [action, setAction] = useState('');
  const [statusMessage, setStatusMessage] = useState('');
  const [isLoading, setIsLoading] = useState(false);

  const loadLog = useCallback(async () => {
    try {
      setIsLoading(true);
      const result = await window.erpAPI.getAuditLog({ search: search.trim(), action, limit: 300 });
      setRows(Array.isArray(result) ? result : []);
      setStatusMessage('');
    } catch (error) {
      setStatusMessage(error?.message || 'Could not load the activity log.');
      setRows([]);
    } finally {
      setIsLoading(false);
    }
  }, [search, action]);

  useEffect(() => {
    loadLog();
  }, [loadLog]);

  return (
    <div className="page-card">
      <div className="page-card-header">
        <div>
          <h2>Activity Log</h2>
          <p>Every mark, attendance and staff change, with who made it and the old and new values.</p>
        </div>
        <button type="button" className="secondary-btn" onClick={loadLog} disabled={isLoading}>
          {isLoading ? 'Loading...' : 'Refresh'}
        </button>
      </div>

      <div className="registry-toolbar two">
        <div className="field-group">
          <label>Search by name, subject or detail</label>
          <input
            type="text"
            value={search}
            placeholder="e.g. Machine Learning or 23AD001"
            onChange={(e) => setSearch(e.target.value)}
          />
        </div>
        <div className="field-group">
          <label>Type of activity</label>
          <select value={action} onChange={(e) => setAction(e.target.value)}>
            {ACTION_FILTERS.map((item) => (
              <option key={item.value} value={item.value}>{item.label}</option>
            ))}
          </select>
        </div>
      </div>

      {statusMessage ? <p className="status-message">{statusMessage}</p> : null}

      <div className="table-wrap">
        <table className="erp-table">
          <thead>
            <tr>
              <th>When</th>
              <th>Who</th>
              <th>Action</th>
              <th>Subject</th>
              <th>Change</th>
            </tr>
          </thead>
          <tbody>
            {rows.length === 0 ? (
              <tr>
                <td colSpan={5} style={{ textAlign: 'center' }}>No activity yet.</td>
              </tr>
            ) : (
              rows.map((row) => (
                <tr key={row.id}>
                  <td>{formatTime(row.at)}</td>
                  <td>
                    {row.actor_name || row.actor_id || '-'}
                    <div className="field-hint">{row.actor_id}{row.actor_role ? ` · ${row.actor_role}` : ''}</div>
                  </td>
                  <td>{ACTION_NAMES[row.action] || row.action}</td>
                  <td>{row.subject || '-'}</td>
                  <td>{row.detail || '-'}</td>
                </tr>
              ))
            )}
          </tbody>
        </table>
      </div>
    </div>
  );
}
