import React, { useEffect, useState } from 'react';
import { useWorkingClass } from '../context/WorkingClassContext';
import StatBar from '../components/StatBar';

function getDefaultDate() {
  return new Date().toISOString().slice(0, 10);
}

export default function Attendance() {
  // The class comes from the top bar, so it is not picked again on this page.
  const { filters: classSel, update: updateClass, ready: classReady } = useWorkingClass();
  const [attendanceRows, setAttendanceRows] = useState([]);
  const [selectedStudentIds, setSelectedStudentIds] = useState([]);
  const [statusMessage, setStatusMessage] = useState('');
  const [isLoadingRows, setIsLoadingRows] = useState(false);
  const [isSaving, setIsSaving] = useState(false);

  const [pageFilters, setPageFilters] = useState({
    attendance_date: getDefaultDate()
  });

  const filters = { ...pageFilters, ...classSel };

  // Load the register automatically when the class or date changes.
  useEffect(() => {
    if (classReady) {
      handleLoadAttendance();
    }
  }, [classReady, classSel.batch_id, classSel.study_year_id, classSel.section_id, pageFilters.attendance_date]);

  const totalStudents = attendanceRows.length;
  const presentCount = attendanceRows.filter((row) => row.status === 'Present').length;
  const absentCount = attendanceRows.filter((row) => row.status === 'Absent').length;
  const onDutyCount = attendanceRows.filter((row) => row.status === 'On Duty').length;

  const allSelected =
    totalStudents > 0 && selectedStudentIds.length === totalStudents;

  function handleFilterChange(field, value) {
    if (field === 'batch_id' || field === 'study_year_id' || field === 'section_id') {
      updateClass(field, value);
      return;
    }
    setPageFilters((prev) => ({ ...prev, [field]: value }));
  }

  async function handleLoadAttendance() {
    if (!filters.batch_id || !filters.study_year_id || !filters.section_id) {
      setStatusMessage('Choose batch, year and section in the top bar first.');
      return;
    }

    try {
      setIsLoadingRows(true);

      const response = await window.erpAPI.getAttendanceStudentList({
        batch_id: Number(filters.batch_id),
        study_year_id: Number(filters.study_year_id),
        section_id: Number(filters.section_id),
        attendance_date: filters.attendance_date
      });

      const normalizedRows = Array.isArray(response)
        ? response.map((student) => ({
            id: student.id,
            register_no: student.register_no || '',
            student_name: student.student_name || '',
            status: student.status || 'Present',
            reason: student.reason || ''
          }))
        : [];

      setAttendanceRows(normalizedRows);
      setSelectedStudentIds([]);
      setStatusMessage('Attendance list loaded successfully.');
    } catch (error) {
      console.error('Failed to load attendance rows:', error);
      setStatusMessage(error?.message || 'Failed to load attendance list.');
    } finally {
      setIsLoadingRows(false);
    }
  }

  function toggleSelectAll(checked) {
    if (checked) {
      setSelectedStudentIds(attendanceRows.map((row) => row.id));
      return;
    }

    setSelectedStudentIds([]);
  }

  function toggleSingleSelection(studentId, checked) {
    setSelectedStudentIds((prev) => {
      if (checked) {
        return Array.from(new Set([...prev, studentId]));
      }

      return prev.filter((id) => id !== studentId);
    });
  }

  function updateSingleRowStatus(studentId, status) {
    setAttendanceRows((prev) =>
      prev.map((row) => {
        if (row.id !== studentId) return row;

        return {
          ...row,
          status,
          reason: status === 'Absent' ? row.reason : ''
        };
      })
    );
  }

  function updateSingleRowReason(studentId, reason) {
    setAttendanceRows((prev) =>
      prev.map((row) => {
        if (row.id !== studentId) return row;

        return {
          ...row,
          reason
        };
      })
    );
  }

  function applyBulkStatus(status) {
    if (!selectedStudentIds.length) {
      setStatusMessage('Select at least one student.');
      return;
    }

    setAttendanceRows((prev) =>
      prev.map((row) => {
        if (!selectedStudentIds.includes(row.id)) return row;

        return {
          ...row,
          status,
          reason: status === 'Absent' ? row.reason : ''
        };
      })
    );

    setStatusMessage(`Bulk status applied: ${status}`);
  }

  function markAllPresent() {
    setAttendanceRows((prev) =>
      prev.map((row) => ({
        ...row,
        status: 'Present',
        reason: ''
      }))
    );

    setSelectedStudentIds([]);
    setStatusMessage('All students marked as Present.');
  }

  async function handleSaveAttendance() {
    if (!filters.batch_id || !filters.study_year_id || !filters.section_id) {
      setStatusMessage('Select batch, year, and section before saving attendance.');
      return;
    }

    if (!attendanceRows.length) {
      setStatusMessage('No attendance rows available to save.');
      return;
    }

    const absentWithoutReason = attendanceRows.find(
      (row) => row.status === 'Absent' && !String(row.reason || '').trim()
    );

    if (absentWithoutReason) {
      setStatusMessage(
        `Absent reason is required for ${absentWithoutReason.student_name}.`
      );
      return;
    }

    try {
      setIsSaving(true);

      const payload = {
        batch_id: Number(filters.batch_id),
        study_year_id: Number(filters.study_year_id),
        section_id: Number(filters.section_id),
        attendance_date: filters.attendance_date,
        entries: attendanceRows.map((row) => ({
          student_id: row.id,
          register_no: row.register_no,
          student_name: row.student_name,
          status: row.status,
          reason: row.status === 'Absent' ? String(row.reason || '').trim() : ''
        }))
      };

      await window.erpAPI.saveAttendance(payload);
      setSelectedStudentIds([]);
      setStatusMessage('Attendance saved successfully.');
    } catch (error) {
      console.error('Failed to save attendance:', error);
      setStatusMessage(error?.message || 'Failed to save attendance.');
    } finally {
      setIsSaving(false);
    }
  }

  return (
    <div className="registry-layout">
      <div className="page-card">
        <div className="page-card-header">
          <div>
            <h2>Attendance</h2>
            <p>Pick the date. The class is chosen once at the top of the page.</p>
          </div>
        </div>

        {statusMessage ? <div className="inline-message">{statusMessage}</div> : null}

        <div className="registry-toolbar">
          <div className="field-group">
            <label>Date</label>
            <input
              type="date"
              value={filters.attendance_date}
              onChange={(e) => handleFilterChange('attendance_date', e.target.value)}
            />
          </div>
        </div>

        <div className="form-submit-row left">
          <button
            type="button"
            className="primary-btn"
            onClick={handleLoadAttendance}
            disabled={isLoadingRows}
          >
            {isLoadingRows ? 'Loading...' : 'Load Students'}
          </button>
        </div>
      </div>

      <div className="page-grid">
        <div className="stat-card lavender">
          <span>Total Students</span>
          <strong>{totalStudents}</strong>
        </div>

        <div className="stat-card green">
          <span>Present</span>
          <strong>{presentCount}</strong>
        </div>

        <div className="stat-card red">
          <span>Absent</span>
          <strong>{absentCount}</strong>
        </div>

        <div className="stat-card blue">
          <span>On Duty</span>
          <strong>{onDutyCount}</strong>
        </div>
      </div>

      <StatBar
        title="Attendance progress"
        total={totalStudents}
        segments={[
          { label: 'Present', value: presentCount, tone: 'good' },
          { label: 'Absent', value: absentCount, tone: 'bad' },
          { label: 'On Duty', value: onDutyCount, tone: 'info' }
        ]}
      />

      <div className="page-card">
        <div className="page-card-header">
          <div>
            <h2>Bulk Actions</h2>
            <p>Mark multiple students at once to reduce manual work.</p>
          </div>
        </div>

        <div className="bulk-toolbar">
          <button
            type="button"
            className="secondary-btn"
            onClick={markAllPresent}
            disabled={!attendanceRows.length}
          >
            Mark All Present
          </button>

          <button
            type="button"
            className="ghost-btn"
            onClick={() => applyBulkStatus('Absent')}
            disabled={!selectedStudentIds.length}
          >
            Mark Selected Absent
          </button>

          <button
            type="button"
            className="ghost-btn"
            onClick={() => applyBulkStatus('On Duty')}
            disabled={!selectedStudentIds.length}
          >
            Mark Selected On Duty
          </button>

          <button
            type="button"
            className="primary-btn"
            onClick={handleSaveAttendance}
            disabled={isSaving || !attendanceRows.length}
          >
            {isSaving ? 'Saving...' : 'Save Attendance'}
          </button>
        </div>
      </div>

      <div className="page-card">
        <div className="page-card-header">
          <div>
            <h2>Attendance Register</h2>
            <p>Reason is mandatory only for absent students.</p>
          </div>
        </div>

        <div className="table-wrap">
          <table className="erp-table attendance-table">
            <thead>
              <tr>
                <th style={{ width: 60 }}>
                  <input
                    type="checkbox"
                    checked={allSelected}
                    onChange={(e) => toggleSelectAll(e.target.checked)}
                    disabled={!attendanceRows.length}
                  />
                </th>
                <th>Register No</th>
                <th>Student Name</th>
                <th>Status</th>
                <th>Reason</th>
              </tr>
            </thead>

            <tbody>
              {isLoadingRows ? (
                <tr>
                  <td colSpan="5" className="no-data">
                    Loading attendance register...
                  </td>
                </tr>
              ) : attendanceRows.length ? (
                attendanceRows.map((row) => (
                  <tr key={row.id}>
                    <td>
                      <input
                        type="checkbox"
                        checked={selectedStudentIds.includes(row.id)}
                        onChange={(e) =>
                          toggleSingleSelection(row.id, e.target.checked)
                        }
                      />
                    </td>

                    <td>{row.register_no || '-'}</td>
                    <td>{row.student_name || '-'}</td>

                    <td>
                      <div className="status-toggle-group">
                        <button
                          type="button"
                          className={`status-chip ${
                            row.status === 'Present' ? 'present' : ''
                          }`}
                          onClick={() => updateSingleRowStatus(row.id, 'Present')}
                        >
                          Present
                        </button>

                        <button
                          type="button"
                          className={`status-chip ${
                            row.status === 'Absent' ? 'absent' : ''
                          }`}
                          onClick={() => updateSingleRowStatus(row.id, 'Absent')}
                        >
                          Absent
                        </button>

                        <button
                          type="button"
                          className={`status-chip ${
                            row.status === 'On Duty' ? 'onduty' : ''
                          }`}
                          onClick={() => updateSingleRowStatus(row.id, 'On Duty')}
                        >
                          On Duty
                        </button>
                      </div>
                    </td>

                    <td>
                      {row.status === 'Absent' ? (
                        <input
                          type="text"
                          className="reason-input"
                          value={row.reason}
                          onChange={(e) =>
                            updateSingleRowReason(row.id, e.target.value)
                          }
                          placeholder="Enter absent reason"
                        />
                      ) : (
                        <span className="subtle-note">Not required</span>
                      )}
                    </td>
                  </tr>
                ))
              ) : (
                <tr>
                  <td colSpan="5" className="no-data">
                    No attendance rows loaded.
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
}