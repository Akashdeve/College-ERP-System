import React, { useEffect, useState } from 'react';
import { useWorkingClass } from '../context/WorkingClassContext';
import { usePinConfirm } from '../components/PinConfirm';
import StatBar from '../components/StatBar';

const defaultDueForm = {
  due_title: '',
  amount: '',
  due_date: '',
  description: ''
};

function getTodayDate() {
  return new Date().toISOString().slice(0, 10);
}

export default function PendingDues() {
  // The class is chosen once in the top bar and used here.
  const { filters: classSel, update: updateClass, ready: classReady } = useWorkingClass();

  const [dueRows, setDueRows] = useState([]);
  const [dueTitles, setDueTitles] = useState([]);
  const [dueSearch, setDueSearch] = useState('');
  const requestPin = usePinConfirm();
  const [dueForm, setDueForm] = useState({
    ...defaultDueForm,
    due_date: getTodayDate()
  });

  const [statusMessage, setStatusMessage] = useState('');
  const [isLoadingRows, setIsLoadingRows] = useState(false);
  const [isCreatingDue, setIsCreatingDue] = useState(false);
  const [isSavingPayments, setIsSavingPayments] = useState(false);

  const [pageFilters, setPageFilters] = useState({
    due_title: ''
  });

  const filters = { ...pageFilters, ...classSel };

  // When the class changes, load the dues already recorded for it (if a due is chosen).
  useEffect(() => {
    if (classReady && pageFilters.due_title) {
      handleLoadDueRows();
    }
  }, [classReady, classSel.batch_id, classSel.study_year_id, classSel.section_id]);

  // Titles already created for this class, shown as choices in the Load field.
  async function loadDueTitles(overrideFilters = null) {
    const active = overrideFilters || filters;
    if (!active.batch_id || !active.study_year_id || !active.section_id) {
      setDueTitles([]);
      return;
    }
    try {
      const titles = await window.erpAPI.getDueTitles({
        batch_id: Number(active.batch_id),
        study_year_id: Number(active.study_year_id),
        section_id: Number(active.section_id)
      });
      setDueTitles(Array.isArray(titles) ? titles : []);
    } catch (error) {
      console.error('Failed to load due titles:', error);
      setDueTitles([]);
    }
  }

  useEffect(() => {
    if (classReady) loadDueTitles();
  }, [classReady, classSel.batch_id, classSel.study_year_id, classSel.section_id]);

  // Search by name or register no. Only changes what is shown, not the saved list.
  const searchTerm = dueSearch.trim().toLowerCase();
  const visibleDueRows = searchTerm
    ? dueRows.filter(
        (row) =>
          String(row.register_no || '').toLowerCase().includes(searchTerm) ||
          String(row.student_name || '').toLowerCase().includes(searchTerm)
      )
    : dueRows;

  const totalStudents = dueRows.length;
  const paidCount = dueRows.filter((row) => row.is_paid).length;
  const unpaidCount = dueRows.filter((row) => !row.is_paid).length;

  function handleFilterChange(field, value) {
    if (field === 'batch_id' || field === 'study_year_id' || field === 'section_id') {
      updateClass(field, value);
      setPageFilters((prev) => ({ ...prev, due_title: '' }));
      return;
    }
    setPageFilters((prev) => ({ ...prev, [field]: value }));
  }

  function handleDueFormChange(field, value) {
    setDueForm((prev) => ({
      ...prev,
      [field]: value
    }));
  }

  function resetDueForm() {
    setDueForm({
      ...defaultDueForm,
      due_date: getTodayDate()
    });
  }

  async function handleCreateDue() {
    const dueTitle = String(dueForm.due_title || '').trim();
    const description = String(dueForm.description || '').trim();
    const amount = Number(dueForm.amount);

    if (!classReady) {
      setStatusMessage('Choose batch, year and section in the top bar before creating a due.');
      return;
    }

    if (!dueTitle) {
      setStatusMessage('Due title is required.');
      return;
    }

    if (!dueForm.amount || Number.isNaN(amount) || amount <= 0) {
      setStatusMessage('Enter a valid amount.');
      return;
    }

    try {
      setIsCreatingDue(true);

      await window.erpAPI.createPendingDue({
        batch_id: Number(filters.batch_id),
        study_year_id: Number(filters.study_year_id),
        section_id: Number(filters.section_id),
        due_title: dueTitle,
        amount,
        due_date: dueForm.due_date || getTodayDate(),
        description
      });

      setStatusMessage('Pending due created successfully for the selected class.');
      handleFilterChange('due_title', dueTitle);
      resetDueForm();
      loadDueTitles();

      await handleLoadDueRows({
        ...filters,
        due_title: dueTitle
      });
    } catch (error) {
      console.error('Failed to create pending due:', error);
      setStatusMessage(error?.message || 'Failed to create pending due.');
    } finally {
      setIsCreatingDue(false);
    }
  }

  async function handleLoadDueRows(overrideFilters = null) {
    const activeFilters = overrideFilters || filters;

    if (
      !activeFilters.batch_id ||
      !activeFilters.study_year_id ||
      !activeFilters.section_id ||
      !activeFilters.due_title
    ) {
      setStatusMessage('Choose a class in the top bar and enter a due title first.');
      return;
    }

    try {
      setIsLoadingRows(true);

      const response = await window.erpAPI.getPendingDueEntries({
        batch_id: Number(activeFilters.batch_id),
        study_year_id: Number(activeFilters.study_year_id),
        section_id: Number(activeFilters.section_id),
        due_title: activeFilters.due_title
      });

      const rows = Array.isArray(response)
        ? response.map((student) => ({
            id: student.id,
            due_entry_id: student.due_entry_id || null,
            student_id: student.student_id || null,
            register_no: student.register_no || '',
            student_name: student.student_name || '',
            amount: student.amount ?? '',
            due_title: student.due_title || activeFilters.due_title,
            is_paid: Boolean(student.is_paid),
            paid_date: student.paid_date || ''
          }))
        : [];

      setDueRows(rows);
      setStatusMessage('Pending due records loaded successfully.');
    } catch (error) {
      console.error('Failed to load due rows:', error);
      setStatusMessage(error?.message || 'Failed to load pending due records.');
    } finally {
      setIsLoadingRows(false);
    }
  }

  function updateRowCheckbox(rowId, checked) {
    setDueRows((prev) =>
      prev.map((row) =>
        row.id === rowId
          ? {
              ...row,
              is_paid: checked,
              paid_date: checked ? row.paid_date || getTodayDate() : ''
            }
          : row
      )
    );
  }

  function updateRowPaidDate(rowId, value) {
    setDueRows((prev) =>
      prev.map((row) =>
        row.id === rowId
          ? {
              ...row,
              paid_date: value
            }
          : row
      )
    );
  }

  // Deletes a whole due list for this class. Needs the staff member's PIN.
  async function handleDeleteDueList() {
    const title = String(filters.due_title || '').trim();
    if (!classReady || !title) {
      setStatusMessage('Choose a class and a due list first.');
      return;
    }

    const confirmed = await requestPin(
      `Delete the due list "${title}" for this class? Every student's entry for it will be removed. This cannot be undone.`
    );
    if (!confirmed) return;

    try {
      await window.erpAPI.deleteDueList({
        batch_id: Number(filters.batch_id),
        study_year_id: Number(filters.study_year_id),
        section_id: Number(filters.section_id),
        due_title: title
      });
      setDueRows([]);
      setPageFilters((prev) => ({ ...prev, due_title: '' }));
      setStatusMessage(`Due list "${title}" deleted.`);
      loadDueTitles();
    } catch (error) {
      console.error('Failed to delete due list:', error);
      setStatusMessage(error?.message || 'Failed to delete the due list.');
    }
  }

  async function handleSavePayments() {
    if (!dueRows.length) {
      setStatusMessage('No due records available to save.');
      return;
    }

    const invalidPaidRow = dueRows.find(
      (row) => row.is_paid && !String(row.paid_date || '').trim()
    );

    if (invalidPaidRow) {
      setStatusMessage(`Paid date is required for ${invalidPaidRow.student_name}.`);
      return;
    }

    try {
      setIsSavingPayments(true);

      await window.erpAPI.savePendingDuePayments({
        batch_id: Number(filters.batch_id),
        study_year_id: Number(filters.study_year_id),
        section_id: Number(filters.section_id),
        due_title: filters.due_title,
        entries: dueRows.map((row) => ({
          due_entry_id: row.due_entry_id,
          student_id: row.student_id,
          register_no: row.register_no,
          student_name: row.student_name,
          amount: row.amount === '' ? null : Number(row.amount),
          is_paid: Boolean(row.is_paid),
          paid_date: row.is_paid ? row.paid_date : null
        }))
      });

      setStatusMessage('Payment status updated successfully.');
    } catch (error) {
      console.error('Failed to save payment updates:', error);
      setStatusMessage(error?.message || 'Failed to update payment status.');
    } finally {
      setIsSavingPayments(false);
    }
  }

  return (
    <div className="registry-layout">
      <div className="page-card">
        <div className="page-card-header">
          <div>
            <h2>Create Pending Due</h2>
            <p>Create a due for the class chosen at the top, then track paid status student-wise.</p>
          </div>
        </div>

        {statusMessage ? <div className="inline-message">{statusMessage}</div> : null}

        <div className="form-grid four">
          <div className="field-group">
            <label>Due Title / Purpose</label>
            <input
              type="text"
              value={dueForm.due_title}
              onChange={(e) => handleDueFormChange('due_title', e.target.value)}
              placeholder="Exam Fees / Lab Fees / T-Shirts"
            />
          </div>

          <div className="field-group">
            <label>Amount</label>
            <input
              type="number"
              min="0"
              step="0.01"
              value={dueForm.amount}
              onChange={(e) => handleDueFormChange('amount', e.target.value)}
              placeholder="Enter amount"
            />
          </div>

          <div className="field-group">
            <label>Due Date</label>
            <input
              type="date"
              value={dueForm.due_date}
              onChange={(e) => handleDueFormChange('due_date', e.target.value)}
            />
          </div>

          <div className="field-group">
            <label>Load Due Title</label>
            <input
              type="text"
              list="due-title-options"
              value={filters.due_title}
              onChange={(e) => handleFilterChange('due_title', e.target.value)}
              onKeyDown={(e) => {
                if (e.key === 'Enter') {
                  e.preventDefault();
                  handleLoadDueRows();
                }
              }}
              placeholder="Type or pick a due title"
              autoComplete="off"
            />
            <datalist id="due-title-options">
              {dueTitles.map((title) => (
                <option key={title} value={title} />
              ))}
            </datalist>
          </div>
        </div>

        <div className="form-grid one">
          <div className="field-group">
            <label>Description</label>
            <textarea
              rows="3"
              value={dueForm.description}
              onChange={(e) => handleDueFormChange('description', e.target.value)}
              placeholder="Optional note for this due"
            />
          </div>
        </div>

        <div className="bulk-toolbar">
          <button
            type="button"
            className="primary-btn"
            onClick={handleCreateDue}
            disabled={isCreatingDue}
          >
            {isCreatingDue ? 'Creating...' : 'Create Due'}
          </button>

          <button
            type="button"
            className="ghost-btn"
            onClick={resetDueForm}
          >
            Clear Form
          </button>

          <button
            type="button"
            className="primary-btn"
            onClick={() => handleLoadDueRows()}
            disabled={isLoadingRows}
          >
            {isLoadingRows ? 'Loading...' : 'Load Due Register'}
          </button>

          <button
            type="button"
            className="primary-btn"
            onClick={handleSavePayments}
            disabled={isSavingPayments || !dueRows.length}
          >
            {isSavingPayments ? 'Saving...' : 'Save Payment Status'}
          </button>

          <button
            type="button"
            className="danger-btn"
            onClick={handleDeleteDueList}
            disabled={!dueRows.length}
          >
            Delete Due List
          </button>
        </div>
      </div>

      <div className="page-grid">
        <div className="stat-card lavender">
          <span>Total Students</span>
          <strong>{totalStudents}</strong>
        </div>

        <div className="stat-card green">
          <span>Paid</span>
          <strong>{paidCount}</strong>
        </div>

        <div className="stat-card red">
          <span>Unpaid</span>
          <strong>{unpaidCount}</strong>
        </div>
      </div>

      <StatBar
        title="Payment progress"
        total={totalStudents}
        segments={[
          { label: 'Paid', value: paidCount, tone: 'good' },
          { label: 'Unpaid', value: unpaidCount, tone: 'bad' }
        ]}
      />

      <div className="page-card">
        <div className="page-card-header">
          <div>
            <h2>Pending Due Register</h2>
            <p>Student list is fetched from the student register for the selected class and due title.</p>
          </div>
        </div>

        <div className="search-row">
          <div className="field-group">
            <label>Search by name or register no</label>
            <input
              type="text"
              value={dueSearch}
              onChange={(e) => setDueSearch(e.target.value)}
              placeholder="e.g. 23AD045 or Kishore"
            />
          </div>
          <span className="search-count">
            {visibleDueRows.length} of {dueRows.length} shown
          </span>
        </div>

        <div className="table-wrap">
          <table className="erp-table">
            <thead>
              <tr>
                <th>Register No</th>
                <th>Student Name</th>
                <th>Due Title</th>
                <th>Amount</th>
                <th>Paid</th>
                <th>Paid Date</th>
              </tr>
            </thead>

            <tbody>
              {isLoadingRows ? (
                <tr>
                  <td colSpan="6" className="no-data">
                    Loading due register...
                  </td>
                </tr>
              ) : visibleDueRows.length ? (
                visibleDueRows.map((row) => (
                  <tr key={row.id}>
                    <td>{row.register_no || '-'}</td>
                    <td>{row.student_name || '-'}</td>
                    <td>{row.due_title || '-'}</td>
                    <td>{row.amount ?? '-'}</td>
                    <td>
                      <input
                        type="checkbox"
                        checked={row.is_paid}
                        onChange={(e) => updateRowCheckbox(row.id, e.target.checked)}
                      />
                    </td>
                    <td>
                      <input
                        type="date"
                        className="reason-input"
                        value={row.paid_date}
                        onChange={(e) => updateRowPaidDate(row.id, e.target.value)}
                        disabled={!row.is_paid}
                      />
                    </td>
                  </tr>
                ))
              ) : (
                <tr>
                  <td colSpan="6" className="no-data">
                    No due records loaded.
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