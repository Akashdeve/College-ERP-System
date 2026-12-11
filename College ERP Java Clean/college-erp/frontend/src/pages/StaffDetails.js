import React, { useEffect, useState } from 'react';
import { useWorkingClass, classLabel } from '../context/WorkingClassContext';

const emptyStaffForm = {
  id: null,
  staff_id: '',
  staff_name: '',
  designation: 'Assistant Professor',
  dob: '',
  phone: '',
  email: '',
  department_name: 'AI & DS',
  subject_name: '',
  batch_id: '',
  study_year_id: '',
  section_id: '',
  notes: '',
  status: 'Active'
};

const designationOptions = [
  'Assistant Professor',
  'Associate Professor',
  'Professor',
  'Head of Department',
  'Lab Instructor',
  'Guest Faculty'
];

export default function StaffDetails() {
  // The class is chosen once in the top bar and used here.
  const { structure: academicStructure, filters: classSel } = useWorkingClass();

  const [staffList, setStaffList] = useState([]);
  const [staffForm, setStaffForm] = useState(emptyStaffForm);
  const [searchText, setSearchText] = useState('');
  const [statusMessage, setStatusMessage] = useState('');
  const [isLoadingStaff, setIsLoadingStaff] = useState(false);
  const [isSaving, setIsSaving] = useState(false);
  const [showAllStaff, setShowAllStaff] = useState(false);

  // Staff list follows the top-bar class unless "Show all staff" is ticked.
  const filters = showAllStaff ? { batch_id: '', study_year_id: '', section_id: '' } : classSel;

  useEffect(() => {
    loadStaffList();
  }, [filters.batch_id, filters.study_year_id, filters.section_id]);

  // Class of the staff member being added or edited. New staff use the top-bar class.
  const formClass = staffForm.id
    ? {
        batch_id: staffForm.batch_id,
        study_year_id: staffForm.study_year_id,
        section_id: staffForm.section_id
      }
    : {
        batch_id: classSel.batch_id,
        study_year_id: classSel.study_year_id,
        section_id: classSel.section_id
      };

  const formClassText = classLabel(academicStructure, formClass);

  async function loadStaffList(customSearch = searchText) {
    try {
      setIsLoadingStaff(true);

      const response = await window.erpAPI.listStaff({
        batch_id: filters.batch_id ? Number(filters.batch_id) : null,
        study_year_id: filters.study_year_id ? Number(filters.study_year_id) : null,
        section_id: filters.section_id ? Number(filters.section_id) : null,
        search: customSearch || ''
      });

      setStaffList(Array.isArray(response) ? response : []);
    } catch (error) {
      console.error('Failed to load staff list:', error);
      setStatusMessage('Failed to load staff records.');
    } finally {
      setIsLoadingStaff(false);
    }
  }

  function handleFormChange(field, value) {
    setStaffForm((prev) => {
      if (field === 'batch_id') {
        return {
          ...prev,
          batch_id: value,
          study_year_id: '',
          section_id: ''
        };
      }

      if (field === 'study_year_id') {
        return {
          ...prev,
          study_year_id: value,
          section_id: ''
        };
      }

      return {
        ...prev,
        [field]: value
      };
    });
  }

  function resetStaffForm() {
    setStaffForm(emptyStaffForm);
  }

  function handleEditStaff(staff) {
    setStaffForm({
      id: staff.id || null,
      staff_id: staff.staff_id || '',
      staff_name: staff.staff_name || '',
      designation: staff.designation || 'Assistant Professor',
      dob: staff.dob || '',
      phone: staff.phone || '',
      email: staff.email || '',
      department_name: staff.department_name || 'AI & DS',
      subject_name: staff.subject_name || '',
      batch_id: staff.batch_id ? String(staff.batch_id) : '',
      study_year_id: staff.study_year_id ? String(staff.study_year_id) : '',
      section_id: staff.section_id ? String(staff.section_id) : '',
      notes: staff.notes || '',
      status: staff.status || 'Active'
    });

    setStatusMessage('Staff record loaded for editing.');
  }

  async function handleResetPin(staff) {
    const confirmed = window.confirm(
      `Reset the login PIN for ${staff.staff_name}? They will create a new PIN at their next login.`
    );
    if (!confirmed) return;

    try {
      await window.erpAPI.resetLoginPin({ role: 'staff', id: staff.id });
      setStatusMessage(`PIN reset for ${staff.staff_name}.`);
    } catch (error) {
      setStatusMessage(error?.message || 'Failed to reset PIN.');
    }
  }

  async function handleDeleteStaff(staffId) {
    const confirmed = window.confirm('Are you sure you want to delete this staff record?');

    if (!confirmed) return;

    try {
      await window.erpAPI.deleteStaff(staffId);
      setStatusMessage('Staff record deleted successfully.');
      await loadStaffList();

      if (String(staffForm.id) === String(staffId)) {
        resetStaffForm();
      }
    } catch (error) {
      console.error('Failed to delete staff:', error);
      setStatusMessage(error?.message || 'Failed to delete staff record.');
    }
  }

  async function handleSubmit(event) {
    event.preventDefault();

    const staffName = String(staffForm.staff_name || '').trim();
    const subjectName = String(staffForm.subject_name || '').trim();

    if (!staffName) {
      setStatusMessage('Staff name is required.');
      return;
    }

    if (!subjectName) {
      setStatusMessage('Subject name is required.');
      return;
    }

    if (!formClass.batch_id || !formClass.study_year_id || !formClass.section_id) {
      setStatusMessage('Choose batch, year and section in the top bar first.');
      return;
    }

    const payload = {
      id: staffForm.id || null,
      staff_id: String(staffForm.staff_id || '').trim(),
      staff_name: staffName,
      designation: String(staffForm.designation || '').trim(),
      dob: String(staffForm.dob || '').trim(),
      phone: String(staffForm.phone || '').trim(),
      email: String(staffForm.email || '').trim(),
      department_name: String(staffForm.department_name || '').trim(),
      subject_name: subjectName,
      batch_id: Number(formClass.batch_id),
      study_year_id: Number(formClass.study_year_id),
      section_id: Number(formClass.section_id),
      notes: String(staffForm.notes || '').trim(),
      status: staffForm.status || 'Active'
    };

    try {
      setIsSaving(true);

      if (staffForm.id) {
        await window.erpAPI.updateStaff(payload);
        setStatusMessage('Staff record updated successfully.');
      } else {
        await window.erpAPI.addStaff(payload);
        setStatusMessage('Staff record added successfully.');
      }

      resetStaffForm();
      await loadStaffList();
    } catch (error) {
      console.error('Failed to save staff:', error);
      setStatusMessage(error?.message || 'Failed to save staff record.');
    } finally {
      setIsSaving(false);
    }
  }

  function handleSearchSubmit() {
    loadStaffList(searchText);
  }

  function handleSearchReset() {
    setSearchText('');
    loadStaffList('');
  }

  return (
    <div className="registry-layout">
      <div className="page-card">
        <div className="page-card-header">
          <div>
            <h2>Staff Allocation</h2>
            <p>Add staff and assign them to the class chosen in the top bar.</p>
          </div>
        </div>

        {statusMessage ? <div className="inline-message">{statusMessage}</div> : null}

        <form className="registry-form" onSubmit={handleSubmit}>
          <div className="form-grid three">
            <div className="field-group">
              <label>Staff Name *</label>
              <input
                type="text"
                value={staffForm.staff_name}
                onChange={(e) => handleFormChange('staff_name', e.target.value)}
                placeholder="Enter staff name"
                required
              />
            </div>

            <div className="field-group">
              <label>Designation</label>
              <select
                value={staffForm.designation}
                onChange={(e) => handleFormChange('designation', e.target.value)}
              >
                {designationOptions.map((designation) => (
                  <option key={designation} value={designation}>
                    {designation}
                  </option>
                ))}
              </select>
            </div>

            <div className="field-group">
              <label>Status</label>
              <select
                value={staffForm.status}
                onChange={(e) => handleFormChange('status', e.target.value)}
              >
                <option value="Active">Active</option>
                <option value="Inactive">Inactive</option>
              </select>
            </div>
          </div>

          <div className="form-grid three">
            <div className="field-group">
              <label>Staff ID (login)</label>
              <input
                type="text"
                value={staffForm.staff_id}
                onChange={(e) => handleFormChange('staff_id', e.target.value)}
                placeholder="e.g. CIT-STF-101"
              />
            </div>

            <div className="field-group">
              <label>Date of Birth (login)</label>
              <input
                type="date"
                value={staffForm.dob}
                onChange={(e) => handleFormChange('dob', e.target.value)}
              />
            </div>

            <div className="field-group">
              <label>Subject Name(s) *</label>
              <input
                type="text"
                value={staffForm.subject_name}
                onChange={(e) => handleFormChange('subject_name', e.target.value)}
                placeholder="Separate with commas, e.g. Machine Learning, Deep Learning"
                required
              />
            </div>
          </div>

          <div className="form-grid three">
            <div className="field-group">
              <label>Phone</label>
              <input
                type="text"
                value={staffForm.phone}
                onChange={(e) => handleFormChange('phone', e.target.value)}
                placeholder="Phone number"
              />
            </div>

            <div className="field-group">
              <label>Email</label>
              <input
                type="email"
                value={staffForm.email}
                onChange={(e) => handleFormChange('email', e.target.value)}
                placeholder="Email address"
              />
            </div>

            <div className="field-group">
              <label>Department</label>
              <input
                type="text"
                value={staffForm.department_name}
                onChange={(e) => handleFormChange('department_name', e.target.value)}
                placeholder="Department"
              />
            </div>
          </div>

          <div className="class-target">
            {formClassText ? (
              <>
                Class: <strong>{formClassText}</strong>
                {staffForm.id ? ' (editing an existing record)' : ' (from the top bar)'}
              </>
            ) : (
              'Choose batch, year and section in the top bar first.'
            )}
          </div>

          <div className="form-grid one">
            <div className="field-group">
              <label>Notes</label>
              <textarea
                rows="3"
                value={staffForm.notes}
                onChange={(e) => handleFormChange('notes', e.target.value)}
                placeholder="Additional notes"
              />
            </div>
          </div>

          <div className="form-submit-row between">
            <button
              type="button"
              className="ghost-btn"
              onClick={resetStaffForm}
            >
              Clear
            </button>

            <button
              type="submit"
              className="primary-btn"
              disabled={isSaving}
            >
              {isSaving
                ? 'Saving...'
                : staffForm.id
                ? 'Update Staff'
                : 'Add Staff'}
            </button>
          </div>
        </form>
      </div>

      <div className="page-card">
        <div className="page-card-header">
          <div>
            <h2>Staff Records</h2>
            <p>Staff of the class chosen at the top. Search by name or staff ID.</p>
          </div>
        </div>

        <div className="registry-toolbar two">
          <div className="field-group">
            <label>Showing</label>
            <label className="check-row">
              <input
                type="checkbox"
                checked={showAllStaff}
                onChange={(e) => setShowAllStaff(e.target.checked)}
              />
              Show all staff (not only the class in the top bar)
            </label>
          </div>
        </div>

        <div className="registry-toolbar two">
          <div className="field-group">
            <label>Search</label>
            <input
              type="text"
              value={searchText}
              onChange={(e) => setSearchText(e.target.value)}
              placeholder="Search by name, designation, subject"
            />
          </div>

          <div className="field-group">
            <label>Action</label>
            <div className="inline-action">
              <button
                type="button"
                className="primary-btn"
                onClick={handleSearchSubmit}
              >
                Search
              </button>

              <button
                type="button"
                className="ghost-btn"
                onClick={handleSearchReset}
              >
                Reset
              </button>
            </div>
          </div>
        </div>

        <div className="table-wrap">
          <table className="erp-table">
            <thead>
              <tr>
                <th>Staff ID</th>
                <th>Name</th>
                <th>Designation</th>
                <th>Subject</th>
                <th>Batch</th>
                <th>Year</th>
                <th>Section</th>
                <th>Phone</th>
                <th>Email</th>
                <th>Status</th>
                <th>Actions</th>
              </tr>
            </thead>

            <tbody>
              {isLoadingStaff ? (
                <tr>
                  <td colSpan="11" className="no-data">
                    Loading staff records...
                  </td>
                </tr>
              ) : staffList.length ? (
                staffList.map((staff) => (
                  <tr key={staff.id}>
                    <td>{staff.staff_id || '-'}</td>
                    <td>{staff.staff_name || '-'}</td>
                    <td>{staff.designation || '-'}</td>
                    <td>{staff.subject_name || '-'}</td>
                    <td>{staff.batch_name || '-'}</td>
                    <td>{staff.year_name || '-'}</td>
                    <td>{staff.section_name || '-'}</td>
                    <td>{staff.phone || '-'}</td>
                    <td>{staff.email || '-'}</td>
                    <td>{staff.status || '-'}</td>
                    <td>
                      <div className="table-actions">
                        <button
                          type="button"
                          className="table-btn edit"
                          onClick={() => handleEditStaff(staff)}
                        >
                          Edit
                        </button>

                        <button
                          type="button"
                          className="table-btn edit"
                          onClick={() => handleResetPin(staff)}
                        >
                          Reset PIN
                        </button>
                        <button
                          type="button"
                          className="table-btn delete"
                          onClick={() => handleDeleteStaff(staff.id)}
                        >
                          Delete
                        </button>
                      </div>
                    </td>
                  </tr>
                ))
              ) : (
                <tr>
                  <td colSpan="11" className="no-data">
                    No staff records found.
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