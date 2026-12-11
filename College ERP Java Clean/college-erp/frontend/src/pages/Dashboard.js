import React, { useEffect, useMemo, useState } from 'react';
import { useWorkingClass } from '../context/WorkingClassContext';

function getTodayDate() {
  return new Date().toISOString().slice(0, 10);
}

function getMonthInfo(baseDateString) {
  const baseDate = baseDateString ? new Date(baseDateString) : new Date();
  const year = baseDate.getFullYear();
  const month = baseDate.getMonth();

  const firstDay = new Date(year, month, 1);
  const lastDay = new Date(year, month + 1, 0);

  return {
    year,
    month,
    monthLabel: firstDay.toLocaleString('default', {
      month: 'long',
      year: 'numeric'
    }),
    firstDayIndex: firstDay.getDay(),
    totalDays: lastDay.getDate()
  };
}

function buildCalendarCells(baseDateString) {
  const { year, month, firstDayIndex, totalDays } = getMonthInfo(baseDateString);
  const cells = [];

  for (let i = 0; i < firstDayIndex; i += 1) {
    cells.push({ type: 'empty', value: null });
  }

  for (let day = 1; day <= totalDays; day += 1) {
    const fullDate = new Date(year, month, day).toISOString().slice(0, 10);
    cells.push({ type: 'date', value: day, fullDate });
  }

  while (cells.length % 7 !== 0) {
    cells.push({ type: 'empty', value: null });
  }

  return cells;
}

export default function Dashboard() {
  // The class is chosen once in the top bar and used here.
  const { filters, ready: classReady } = useWorkingClass();

  const [dashboardData, setDashboardData] = useState({
    total_students: 0,
    present_count: 0,
    absent_count: 0,
    on_duty_count: 0,
    pending_due_rows: []
  });

  const [selectedDate, setSelectedDate] = useState(getTodayDate());
  const [statusMessage, setStatusMessage] = useState('');
  const [isLoadingDashboard, setIsLoadingDashboard] = useState(false);

  // Refresh the summary when the class or the date changes.
  useEffect(() => {
    if (classReady) {
      handleLoadDashboard(selectedDate);
    }
  }, [classReady, filters.batch_id, filters.study_year_id, filters.section_id, selectedDate]);

  const calendarCells = useMemo(() => buildCalendarCells(selectedDate), [selectedDate]);
  const monthInfo = useMemo(() => getMonthInfo(selectedDate), [selectedDate]);

  async function handleLoadDashboard(customDate = selectedDate) {
    if (!classReady) {
      setStatusMessage('Choose batch, year and section in the top bar first.');
      return;
    }

    try {
      setIsLoadingDashboard(true);

      const response = await window.erpAPI.getDashboardSummary({
        batch_id: Number(filters.batch_id),
        study_year_id: Number(filters.study_year_id),
        section_id: Number(filters.section_id),
        selected_date: customDate
      });

      setDashboardData({
        total_students: response?.total_students || 0,
        present_count: response?.present_count || 0,
        absent_count: response?.absent_count || 0,
        on_duty_count: response?.on_duty_count || 0,
        pending_due_rows: Array.isArray(response?.pending_due_rows)
          ? response.pending_due_rows
          : []
      });

      setStatusMessage('Dashboard loaded successfully.');
    } catch (error) {
      console.error('Failed to load dashboard summary:', error);
      setStatusMessage(error?.message || 'Failed to load dashboard summary.');
    } finally {
      setIsLoadingDashboard(false);
    }
  }

  function changeCalendarMonth(direction) {
    const date = new Date(selectedDate);
    date.setMonth(date.getMonth() + direction);

    const nextDate = date.toISOString().slice(0, 10);
    setSelectedDate(nextDate);
  }

  function handleCalendarDateClick(dateString) {
    setSelectedDate(dateString);
  }

  return (
    <div className="registry-layout">
      <div className="page-card">
        <div className="page-card-header">
          <div>
            <h2>Dashboard</h2>
            <p>Attendance summary and pending dues for the class chosen at the top.</p>
          </div>
        </div>

        {statusMessage ? <div className="inline-message">{statusMessage}</div> : null}

        <div className="registry-toolbar">
          <div className="field-group">
            <label>Selected Date</label>
            <input
              type="date"
              value={selectedDate}
              onChange={(e) => setSelectedDate(e.target.value)}
            />
          </div>
        </div>

        <div className="form-submit-row left">
          <button
            type="button"
            className="primary-btn"
            onClick={() => handleLoadDashboard()}
            disabled={isLoadingDashboard}
          >
            {isLoadingDashboard ? 'Loading...' : 'Refresh'}
          </button>
        </div>
      </div>

      <div className="page-grid">
        <div className="stat-card lavender">
          <span>Total Students</span>
          <strong>{dashboardData.total_students}</strong>
        </div>

        <div className="stat-card green">
          <span>Today Present</span>
          <strong>{dashboardData.present_count}</strong>
        </div>

        <div className="stat-card red">
          <span>Today Absent</span>
          <strong>{dashboardData.absent_count}</strong>
        </div>

        <div className="stat-card blue">
          <span>On Duty</span>
          <strong>{dashboardData.on_duty_count}</strong>
        </div>
      </div>

      <div className="dashboard-two-column">
        <div className="page-card">
          <div className="page-card-header">
            <div>
              <h2>Calendar</h2>
              <p>Pick a date and reload dashboard data for that day.</p>
            </div>
          </div>

          <div className="calendar-header-row">
            <button
              type="button"
              className="ghost-btn"
              onClick={() => changeCalendarMonth(-1)}
            >
              Previous
            </button>

            <strong>{monthInfo.monthLabel}</strong>

            <button
              type="button"
              className="ghost-btn"
              onClick={() => changeCalendarMonth(1)}
            >
              Next
            </button>
          </div>

          <div className="calendar-grid week-labels">
            {['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'].map((day) => (
              <div key={day} className="calendar-week-label">
                {day}
              </div>
            ))}
          </div>

          <div className="calendar-grid dates">
            {calendarCells.map((cell, index) =>
              cell.type === 'empty' ? (
                <div key={`empty-${index}`} className="calendar-cell empty" />
              ) : (
                <button
                  key={cell.fullDate}
                  type="button"
                  className={`calendar-cell date ${
                    cell.fullDate === selectedDate ? 'active' : ''
                  }`}
                  onClick={() => handleCalendarDateClick(cell.fullDate)}
                >
                  {cell.value}
                </button>
              )
            )}
          </div>

          <div className="form-submit-row left">
            <button
              type="button"
              className="primary-btn"
              onClick={() => handleLoadDashboard(selectedDate)}
              disabled={isLoadingDashboard}
            >
              Reload for Selected Date
            </button>
          </div>
        </div>

        <div className="page-card">
          <div className="page-card-header">
            <div>
              <h2>Pending Due Summary</h2>
              <p>Shows unpaid due items for the selected class and date context.</p>
            </div>
          </div>

          <div className="table-wrap">
            <table className="erp-table">
              <thead>
                <tr>
                  <th>Register No</th>
                  <th>Student Name</th>
                  <th>Due Title</th>
                  <th>Amount</th>
                </tr>
              </thead>

              <tbody>
                {dashboardData.pending_due_rows.length ? (
                  dashboardData.pending_due_rows.map((row, index) => (
                    <tr key={`${row.register_no}-${index}`}>
                      <td>{row.register_no || '-'}</td>
                      <td>{row.student_name || '-'}</td>
                      <td>{row.due_title || '-'}</td>
                      <td>{row.amount ?? '-'}</td>
                    </tr>
                  ))
                ) : (
                  <tr>
                    <td colSpan="4" className="no-data">
                      No pending due records found.
                    </td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>
        </div>
      </div>
    </div>
  );
}