import React, { useEffect, useMemo, useState } from 'react';
import { useWorkingClass } from '../context/WorkingClassContext';

const daysOfWeek = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday'];

// Fixed 8-period day, 45 minutes each, 8:00 AM to 3:00 PM.
// Break: 9:30 - 9:45. Lunch: 11:15 - 12:00 (45 min).
// Times are editable directly in the grid header below.
const defaultPeriods = [
  { period_no: 1, label: 'Period 1', start_time: '08:00', end_time: '08:45' },
  { period_no: 2, label: 'Period 2', start_time: '08:45', end_time: '09:30' },
  { period_no: 3, label: 'Period 3', start_time: '09:45', end_time: '10:30' },
  { period_no: 4, label: 'Period 4', start_time: '10:30', end_time: '11:15' },
  { period_no: 5, label: 'Period 5', start_time: '12:00', end_time: '12:45' },
  { period_no: 6, label: 'Period 6', start_time: '12:45', end_time: '13:30' },
  { period_no: 7, label: 'Period 7', start_time: '13:30', end_time: '14:15' },
  { period_no: 8, label: 'Period 8', start_time: '14:15', end_time: '15:00' }
];

// Purely visual break markers rendered as their own columns in the grid.
// Same for every class, so not saved with the timetable — only their
// times are editable, right in the header.
const defaultBreaks = [
  { key: 'break', afterPeriod: 2, label: 'Break', start_time: '09:30', end_time: '09:45' },
  { key: 'lunch', afterPeriod: 4, label: 'Lunch', start_time: '11:15', end_time: '12:00' }
];

function createEmptyEntry(dayName, periodNo) {
  return {
    day_name: dayName,
    period_no: periodNo,
    subject_name: ''
  };
}

function createDefaultGrid() {
  return daysOfWeek.map((dayName) => ({
    day_name: dayName,
    entries: defaultPeriods.map((period) => createEmptyEntry(dayName, period.period_no))
  }));
}

export default function Timetable() {
  // The class is chosen once in the top bar and used here.
  const { filters, ready: classReady } = useWorkingClass();
  const [staffList, setStaffList] = useState([]);
  const [timetableGrid, setTimetableGrid] = useState(createDefaultGrid());
  const [periodConfig, setPeriodConfig] = useState(defaultPeriods);
  const [breakConfig, setBreakConfig] = useState(defaultBreaks);
  const [statusMessage, setStatusMessage] = useState('');
  const [isLoadingTimetable, setIsLoadingTimetable] = useState(false);
  const [isSaving, setIsSaving] = useState(false);

  // Load the timetable as soon as a class is chosen in the top bar.
  useEffect(() => {
    if (classReady) {
      handleLoadTimetable();
    }
  }, [classReady, filters.batch_id, filters.study_year_id, filters.section_id]);

  useEffect(() => {
    loadStaffList();
  }, []);

  // subject name (lowercased) -> staff name, pulled straight from Staff Details.
  const subjectStaffMap = useMemo(() => {
    const map = new Map();
    staffList.forEach((staff) => {
      const subject = String(staff.subject_name || '').trim().toLowerCase();
      if (subject && !map.has(subject)) {
        map.set(subject, staff.staff_name || '');
      }
    });
    return map;
  }, [staffList]);

  function staffFor(subjectName) {
    const key = String(subjectName || '').trim().toLowerCase();
    if (!key) return '';
    return subjectStaffMap.get(key) || '';
  }

  // Subjects actually assigned to staff for the class currently selected —
  // used to build an autocomplete list so subject names in the grid always
  // match what's in Staff Details exactly (no more silent typos).
  const classSubjectOptions = useMemo(() => {
    if (!filters.batch_id || !filters.study_year_id || !filters.section_id) return [];

    const names = staffList
      .filter(
        (staff) =>
          String(staff.batch_id) === String(filters.batch_id) &&
          String(staff.study_year_id) === String(filters.study_year_id) &&
          String(staff.section_id) === String(filters.section_id)
      )
      .map((staff) => String(staff.subject_name || '').trim())
      .filter(Boolean);

    return Array.from(new Set(names)).sort();
  }, [staffList, filters.batch_id, filters.study_year_id, filters.section_id]);

  async function loadStaffList() {
    try {
      const response = await window.erpAPI.listStaff({});
      setStaffList(Array.isArray(response) ? response : []);
    } catch (error) {
      console.error('Failed to load staff list:', error);
    }
  }

  function updatePeriodTime(periodNo, field, value) {
    setPeriodConfig((prev) =>
      prev.map((period) =>
        period.period_no !== periodNo ? period : { ...period, [field]: value }
      )
    );
  }

  function updateBreakConfig(key, field, value) {
    setBreakConfig((prev) =>
      prev.map((item) => (item.key === key ? { ...item, [field]: value } : item))
    );
  }

  function updateGridEntry(dayName, periodNo, value) {
    setTimetableGrid((prev) =>
      prev.map((dayRow) => {
        if (dayRow.day_name !== dayName) return dayRow;

        return {
          ...dayRow,
          entries: dayRow.entries.map((entry) =>
            entry.period_no !== periodNo ? entry : { ...entry, subject_name: value }
          )
        };
      })
    );
  }

  function resetTimetable() {
    setTimetableGrid(createDefaultGrid());
    setPeriodConfig(defaultPeriods);
    setBreakConfig(defaultBreaks);
    setStatusMessage('Timetable reset successfully.');
  }


  async function handleLoadTimetable() {
    if (!filters.batch_id || !filters.study_year_id || !filters.section_id) {
      setStatusMessage('Select batch, year, and section first.');
      return;
    }

    try {
      setIsLoadingTimetable(true);
      await loadStaffList();

      const response = await window.erpAPI.getTimetable({
        batch_id: Number(filters.batch_id),
        study_year_id: Number(filters.study_year_id),
        section_id: Number(filters.section_id)
      });

      if (response?.periods && Array.isArray(response.periods) && response.periods.length) {
        setPeriodConfig(response.periods);
      } else {
        setPeriodConfig(defaultPeriods);
      }

      if (response?.grid && Array.isArray(response.grid) && response.grid.length) {
        setTimetableGrid(
          response.grid
            .filter((dayRow) => daysOfWeek.includes(dayRow.day_name))
            .map((dayRow) => ({
              day_name: dayRow.day_name,
              entries: dayRow.entries.map((entry) => ({
                day_name: dayRow.day_name,
                period_no: entry.period_no,
                subject_name: entry.subject_name || ''
              }))
            }))
        );
      } else {
        setTimetableGrid(createDefaultGrid());
      }

      setStatusMessage('Timetable loaded successfully.');
    } catch (error) {
      console.error('Failed to load timetable:', error);
      setStatusMessage(error?.message || 'Failed to load timetable.');
    } finally {
      setIsLoadingTimetable(false);
    }
  }

  async function handleSaveTimetable() {
    if (!filters.batch_id || !filters.study_year_id || !filters.section_id) {
      setStatusMessage('Select batch, year, and section before saving timetable.');
      return;
    }

    const payload = {
      batch_id: Number(filters.batch_id),
      study_year_id: Number(filters.study_year_id),
      section_id: Number(filters.section_id),
      periods: periodConfig.map((period) => ({
        period_no: period.period_no,
        label: period.label,
        start_time: period.start_time,
        end_time: period.end_time
      })),
      grid: timetableGrid.map((dayRow) => ({
        day_name: dayRow.day_name,
        entries: dayRow.entries.map((entry) => {
          const subjectName = String(entry.subject_name || '').trim();
          return {
            period_no: entry.period_no,
            subject_name: subjectName,
            staff_name: staffFor(subjectName),
            room_name: '',
            is_lab: false,
            merge_with_next: false
          };
        })
      }))
    };

    try {
      setIsSaving(true);
      await window.erpAPI.saveTimetable(payload);
      setStatusMessage('Timetable saved successfully.');
    } catch (error) {
      console.error('Failed to save timetable:', error);
      setStatusMessage(error?.message || 'Failed to save timetable.');
    } finally {
      setIsSaving(false);
    }
  }

  // Builds the ordered list of columns to render: real periods interleaved
  // with the fixed Break / Lunch markers, based on afterPeriod.
  const gridColumns = useMemo(() => {
    const columns = [];
    periodConfig.forEach((period) => {
      columns.push({ type: 'period', period });
      const marker = breakConfig.find((b) => b.afterPeriod === period.period_no);
      if (marker) columns.push({ type: 'break', marker });
    });
    return columns;
  }, [periodConfig, breakConfig]);

  return (
    <div className="registry-layout">
      <div className="page-card">
        <div className="page-card-header">
          <div>
            <h2>Timetable</h2>
            <p>The timetable of the class chosen at the top. It loads automatically.</p>
          </div>
        </div>

        {statusMessage ? <div className="inline-message">{statusMessage}</div> : null}

        <div className="bulk-toolbar">
          <button
            type="button"
            className="primary-btn"
            onClick={handleLoadTimetable}
            disabled={isLoadingTimetable}
          >
            {isLoadingTimetable ? 'Loading...' : 'Load Timetable'}
          </button>

          <button type="button" className="ghost-btn" onClick={resetTimetable}>
            Reset Grid
          </button>

          <button
            type="button"
            className="primary-btn"
            onClick={handleSaveTimetable}
            disabled={isSaving}
          >
            {isSaving ? 'Saving...' : 'Save Timetable'}
          </button>
        </div>
      </div>

      <div className="page-card">
        <div className="page-card-header">
          <div>
            <h2>Weekly Timetable Grid</h2>
            <p>
              Type the subject in each box — staff name is fetched automatically from Staff
              Details. Click a time in the header to edit it.
            </p>
          </div>
        </div>

        {filters.batch_id && filters.study_year_id && filters.section_id ? (
          classSubjectOptions.length ? (
            <div className="subtle-note">
              Recognized subjects for this class (from Staff Details): {classSubjectOptions.join(', ')}
            </div>
          ) : (
            <div className="inline-message error">
              No staff are assigned to this batch/year/section yet, so staff names can't be
              auto-filled. Assign a subject to a staff member for this class in Staff Details first.
            </div>
          )
        ) : null}

        <datalist id="tt-subject-options">
          {classSubjectOptions.map((subject) => (
            <option key={subject} value={subject} />
          ))}
        </datalist>

        <div className="table-wrap">
          <table className="erp-table timetable-table simple">
            <thead>
              <tr>
                <th style={{ width: 110 }}>Day</th>
                {gridColumns.map((col) =>
                  col.type === 'period' ? (
                    <th key={`p-${col.period.period_no}`}>
                      <div className="tt-head-cell">
                        <strong>{col.period.label}</strong>
                        <div className="tt-time-edit">
                          <input
                            type="time"
                            className="tt-time-input"
                            value={col.period.start_time}
                            onChange={(e) =>
                              updatePeriodTime(col.period.period_no, 'start_time', e.target.value)
                            }
                          />
                          <span>-</span>
                          <input
                            type="time"
                            className="tt-time-input"
                            value={col.period.end_time}
                            onChange={(e) =>
                              updatePeriodTime(col.period.period_no, 'end_time', e.target.value)
                            }
                          />
                        </div>
                      </div>
                    </th>
                  ) : (
                    <th key={`b-${col.marker.key}`} className="tt-break-col">
                      <div className="tt-head-cell">
                        <strong>{col.marker.label}</strong>
                        <div className="tt-time-edit">
                          <input
                            type="time"
                            className="tt-time-input"
                            value={col.marker.start_time}
                            onChange={(e) =>
                              updateBreakConfig(col.marker.key, 'start_time', e.target.value)
                            }
                          />
                          <span>-</span>
                          <input
                            type="time"
                            className="tt-time-input"
                            value={col.marker.end_time}
                            onChange={(e) =>
                              updateBreakConfig(col.marker.key, 'end_time', e.target.value)
                            }
                          />
                        </div>
                      </div>
                    </th>
                  )
                )}
              </tr>
            </thead>
            <tbody>
              {timetableGrid.map((dayRow) => (
                <tr key={dayRow.day_name}>
                  <td className="tt-day-cell">{dayRow.day_name}</td>

                  {gridColumns.map((col) => {
                    if (col.type === 'break') {
                      return (
                        <td key={`b-${dayRow.day_name}-${col.marker.key}`} className="tt-break-col">
                          <div className="tt-break-cell">{col.marker.label}</div>
                        </td>
                      );
                    }

                    const entry = dayRow.entries.find(
                      (item) => item.period_no === col.period.period_no
                    ) || { subject_name: '' };

                    return (
                      <td key={`${dayRow.day_name}-${col.period.period_no}`}>
                        <div className="tt-slot-card simple">
                          <input
                            type="text"
                            list="tt-subject-options"
                            className="tt-input"
                            value={entry.subject_name}
                            onChange={(e) =>
                              updateGridEntry(dayRow.day_name, col.period.period_no, e.target.value)
                            }
                            placeholder="Subject"
                          />
                          <div
                            className={`tt-staff-auto ${
                              entry.subject_name && !staffFor(entry.subject_name) ? 'unmatched' : ''
                            }`}
                          >
                            {entry.subject_name
                              ? staffFor(entry.subject_name) || 'No staff assigned'
                              : '—'}
                          </div>
                        </div>
                      </td>
                    );
                  })}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
}
