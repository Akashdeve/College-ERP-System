import React, { useEffect, useRef, useState } from 'react';
import * as XLSX from 'xlsx';
import { useWorkingClass, classLabel } from '../context/WorkingClassContext';

const emptyStudentForm = {
  id: null,
  batch_id: '',
  study_year_id: '',
  section_id: '',
  register_no: '',
  student_name: '',
  phone: '',
  email: '',
  dob: '',
  gender: '',
  address: '',
  parent_name: '',
  parent_phone: '',
  admission_no: '',
  blood_group: '',
  status: 'Active',
  custom_fields: []
};

const defaultYearOptions = [
  { label: 'First Year', sort_order: 1 },
  { label: 'Second Year', sort_order: 2 },
  { label: 'Third Year', sort_order: 3 },
  { label: 'Final Year', sort_order: 4 }
];

function createEmptyCustomField() {
  return {
    key: '',
    value: ''
  };
}

export default function StudentRegistry() {
  // The class is chosen once in the top bar and used here, so it is not picked again.
  const { structure: academicStructure, filters, ready: classReady, reloadStructure } = useWorkingClass();

  const [students, setStudents] = useState([]);
  const [studentForm, setStudentForm] = useState(emptyStudentForm);
  const [searchText, setSearchText] = useState('');
  const [statusMessage, setStatusMessage] = useState('');
  const [isSaving, setIsSaving] = useState(false);
  const [isLoadingStudents, setIsLoadingStudents] = useState(false);
  const [isImporting, setIsImporting] = useState(false);
  const fileInputRef = useRef(null);

  const [newBatchName, setNewBatchName] = useState('');
  const [newYearName, setNewYearName] = useState('First Year');
  const [newSectionName, setNewSectionName] = useState('');

  useEffect(() => {
    loadStudents();
  }, [filters.batch_id, filters.study_year_id, filters.section_id]);

  // Class of the student being added or edited. New students use the top-bar class.
  const formClass = studentForm.id
    ? {
        batch_id: studentForm.batch_id,
        study_year_id: studentForm.study_year_id,
        section_id: studentForm.section_id
      }
    : {
        batch_id: filters.batch_id,
        study_year_id: filters.study_year_id,
        section_id: filters.section_id
      };

  const formClassText = classLabel(academicStructure, formClass);

  async function loadStudents(customSearch = searchText) {
    try {
      setIsLoadingStudents(true);
      const response = await window.erpAPI.listStudents({
        batch_id: filters.batch_id ? Number(filters.batch_id) : null,
        study_year_id: filters.study_year_id ? Number(filters.study_year_id) : null,
        section_id: filters.section_id ? Number(filters.section_id) : null,
        search: customSearch || ''
      });

      setStudents(Array.isArray(response) ? response : []);
    } catch (error) {
      console.error('Failed to load students:', error);
      setStatusMessage('Failed to load student records.');
    } finally {
      setIsLoadingStudents(false);
    }
  }

  function handleStudentFormChange(field, value) {
    setStudentForm((prev) => {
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

  function resetStudentForm() {
    setStudentForm(emptyStudentForm);
  }

  function addCustomField() {
    setStudentForm((prev) => ({
      ...prev,
      custom_fields: [...prev.custom_fields, createEmptyCustomField()]
    }));
  }

  function updateCustomField(index, key, value) {
    setStudentForm((prev) => ({
      ...prev,
      custom_fields: prev.custom_fields.map((item, currentIndex) =>
        currentIndex === index ? { ...item, [key]: value } : item
      )
    }));
  }

  function removeCustomField(index) {
    setStudentForm((prev) => ({
      ...prev,
      custom_fields: prev.custom_fields.filter((_, currentIndex) => currentIndex !== index)
    }));
  }

  async function handleCreateBatch() {
    const name = String(newBatchName || '').trim();

    if (!name) {
      setStatusMessage('Batch name is required.');
      return;
    }

    try {
      await window.erpAPI.createBatch({ name });
      setNewBatchName('');
      setStatusMessage('Batch created successfully.');
      await reloadStructure();
    } catch (error) {
      console.error('Failed to create batch:', error);
      setStatusMessage(error?.message || 'Failed to create batch.');
    }
  }

  async function handleCreateStudyYear() {
    if (!filters.batch_id) {
      setStatusMessage('Choose a batch in the top bar before adding a year.');
      return;
    }

    const selectedOption = defaultYearOptions.find(
      (item) => item.label === newYearName
    );

    try {
      await window.erpAPI.createStudyYear({
        batch_id: Number(filters.batch_id),
        year_name: newYearName,
        sort_order: selectedOption?.sort_order || 1
      });

      setStatusMessage('Year created successfully.');
      await reloadStructure();
    } catch (error) {
      console.error('Failed to create year:', error);
      setStatusMessage(error?.message || 'Failed to create year.');
    }
  }

  async function handleCreateSection() {
    const name = String(newSectionName || '').trim().toUpperCase();

    if (!filters.batch_id || !filters.study_year_id) {
      setStatusMessage('Choose batch and year in the top bar before adding a section.');
      return;
    }

    if (!name) {
      setStatusMessage('Section name is required.');
      return;
    }

    try {
      await window.erpAPI.createSection({
        batch_id: Number(filters.batch_id),
        study_year_id: Number(filters.study_year_id),
        section_name: name
      });

      setNewSectionName('');
      setStatusMessage('Section created successfully.');
      await reloadStructure();
    } catch (error) {
      console.error('Failed to create section:', error);
      setStatusMessage(error?.message || 'Failed to create section.');
    }
  }

  function handleEditStudent(student) {
    setStudentForm({
      id: student.id || null,
      batch_id: student.batch_id ? String(student.batch_id) : '',
      study_year_id: student.study_year_id ? String(student.study_year_id) : '',
      section_id: student.section_id ? String(student.section_id) : '',
      register_no: student.register_no || '',
      student_name: student.student_name || '',
      phone: student.phone || '',
      email: student.email || '',
      dob: student.dob || '',
      gender: student.gender || '',
      address: student.address || '',
      parent_name: student.parent_name || '',
      parent_phone: student.parent_phone || '',
      admission_no: student.admission_no || '',
      blood_group: student.blood_group || '',
      status: student.status || 'Active',
      custom_fields: Array.isArray(student.custom_fields)
        ? student.custom_fields
        : []
    });

    setStatusMessage('Student loaded for editing.');
  }

  async function handleDeleteStudent(studentId) {
    const confirmed = window.confirm('Are you sure you want to delete this student?');

    if (!confirmed) return;

    try {
      await window.erpAPI.deleteStudent(studentId);
      setStatusMessage('Student deleted successfully.');
      await loadStudents();

      if (String(studentForm.id) === String(studentId)) {
        resetStudentForm();
      }
    } catch (error) {
      console.error('Failed to delete student:', error);
      setStatusMessage(error?.message || 'Failed to delete student.');
    }
  }

  async function handleSubmit(event) {
    event.preventDefault();

    const registerNo = String(studentForm.register_no || '').trim();
    const studentName = String(studentForm.student_name || '').trim();

    if (!formClass.batch_id || !formClass.study_year_id || !formClass.section_id) {
      setStatusMessage('Choose batch, year and section in the top bar first.');
      return;
    }

    if (!registerNo) {
      setStatusMessage('Register number is required.');
      return;
    }

    if (!studentName) {
      setStatusMessage('Student name is required.');
      return;
    }

    const payload = {
      id: studentForm.id || null,
      batch_id: Number(formClass.batch_id),
      study_year_id: Number(formClass.study_year_id),
      section_id: Number(formClass.section_id),
      register_no: registerNo,
      student_name: studentName,
      phone: String(studentForm.phone || '').trim(),
      email: String(studentForm.email || '').trim(),
      dob: studentForm.dob || '',
      gender: String(studentForm.gender || '').trim(),
      address: String(studentForm.address || '').trim(),
      parent_name: String(studentForm.parent_name || '').trim(),
      parent_phone: String(studentForm.parent_phone || '').trim(),
      admission_no: String(studentForm.admission_no || '').trim(),
      blood_group: String(studentForm.blood_group || '').trim(),
      status: studentForm.status || 'Active',
      custom_fields: studentForm.custom_fields.filter(
        (item) => String(item.key || '').trim() || String(item.value || '').trim()
      )
    };

    try {
      setIsSaving(true);

      if (studentForm.id) {
        await window.erpAPI.updateStudent(payload);
        setStatusMessage('Student updated successfully.');
      } else {
        await window.erpAPI.addStudent(payload);
        setStatusMessage('Student added successfully.');
      }

      resetStudentForm();
      await loadStudents();
    } catch (error) {
      console.error('Failed to save student:', error);
      setStatusMessage(error?.message || 'Failed to save student.');
    } finally {
      setIsSaving(false);
    }
  }

  function handleSearchSubmit() {
    loadStudents(searchText);
  }

  function handleSearchReset() {
    setSearchText('');
    loadStudents('');
  }

  const EXPORT_COLUMNS = [
    ['register_no', 'Register No'],
    ['student_name', 'Student Name'],
    ['batch_name', 'Batch'],
    ['year_name', 'Year'],
    ['section_name', 'Section'],
    ['phone', 'Phone'],
    ['email', 'Email'],
    ['dob', 'DOB'],
    ['gender', 'Gender'],
    ['address', 'Address'],
    ['parent_name', 'Parent Name'],
    ['parent_phone', 'Parent Phone'],
    ['admission_no', 'Admission No'],
    ['blood_group', 'Blood Group'],
    ['status', 'Status']
  ];

  function handleExportExcel() {
    if (!students.length) {
      setStatusMessage('No student records to export. Load or search students first.');
      return;
    }

    const rows = students.map((student) => {
      const row = {};
      EXPORT_COLUMNS.forEach(([field, header]) => {
        row[header] = student[field] ?? '';
      });
      return row;
    });

    const worksheet = XLSX.utils.json_to_sheet(rows);
    const workbook = XLSX.utils.book_new();
    XLSX.utils.book_append_sheet(workbook, worksheet, 'Students');

    const stamp = new Date().toISOString().slice(0, 10);
    XLSX.writeFile(workbook, `students-${stamp}.xlsx`);
    setStatusMessage(`Exported ${rows.length} student record(s) to Excel.`);
  }

  // Accepts a handful of common header spellings so real-world sheets
  // (varying case, spacing, underscores) still map correctly.
  const IMPORT_HEADER_MAP = {
    'register no': 'register_no',
    'register_no': 'register_no',
    'registerno': 'register_no',
    'reg no': 'register_no',
    'student name': 'student_name',
    'student_name': 'student_name',
    'name': 'student_name',
    'phone': 'phone',
    'mobile': 'phone',
    'phone number': 'phone',
    'mobile number': 'phone',
    'email': 'email',
    'dob': 'dob',
    'date of birth': 'dob',
    'gender': 'gender',
    'address': 'address',
    'parent name': 'parent_name',
    'parent_name': 'parent_name',
    'parent phone': 'parent_phone',
    'parent_phone': 'parent_phone',
    'admission no': 'admission_no',
    'admission_no': 'admission_no',
    'blood group': 'blood_group',
    'blood_group': 'blood_group',
    'status': 'status'
  };

  function normalizeImportRow(rawRow) {
    const normalized = {};
    Object.keys(rawRow).forEach((header) => {
      const key = IMPORT_HEADER_MAP[String(header || '').trim().toLowerCase()];
      if (key) normalized[key] = String(rawRow[header] ?? '').trim();
    });
    return normalized;
  }

  function handleImportButtonClick() {
    if (!classReady) {
      setStatusMessage('Choose batch, year and section in the top bar before importing.');
      return;
    }
    fileInputRef.current?.click();
  }

  async function handleImportFileSelected(event) {
    const file = event.target.files?.[0];
    event.target.value = '';
    if (!file) return;

    try {
      setIsImporting(true);
      setStatusMessage('Reading Excel file...');

      const buffer = await file.arrayBuffer();
      const workbook = XLSX.read(buffer, { type: 'array' });
      const firstSheetName = workbook.SheetNames[0];
      const sheet = workbook.Sheets[firstSheetName];
      const rawRows = XLSX.utils.sheet_to_json(sheet, { defval: '' });

      if (!rawRows.length) {
        setStatusMessage('The selected file has no data rows.');
        return;
      }

      const rows = rawRows.map(normalizeImportRow).filter((row) => row.register_no && row.student_name);

      if (!rows.length) {
        setStatusMessage('No valid rows found — make sure "Register No" and "Student Name" columns are present.');
        return;
      }

      setStatusMessage(`Importing ${rows.length} row(s)...`);

      const result = await window.erpAPI.bulkImportStudents({
        batch_id: Number(filters.batch_id),
        study_year_id: Number(filters.study_year_id),
        section_id: Number(filters.section_id),
        rows
      });

      setStatusMessage(
        `Import complete — ${result?.inserted || 0} added, ${result?.updated || 0} updated` +
          (result?.skipped ? `, ${result.skipped} skipped.` : '.')
      );

      await loadStudents();
    } catch (error) {
      console.error('Failed to import Excel file:', error);
      setStatusMessage(error?.message || 'Failed to import Excel file.');
    } finally {
      setIsImporting(false);
    }
  }

  return (
    <div className="registry-layout">
      <div className="page-card">
        <div className="page-card-header">
          <div>
            <h2>Classes</h2>
            <p>Set up batches, years and sections once. Choose the class you work on in the top bar.</p>
          </div>
        </div>

        {statusMessage ? <div className="inline-message">{statusMessage}</div> : null}

        <div className="registry-toolbar three">
          <div className="field-group">
            <label>New Batch</label>
            <div className="inline-action">
              <input
                type="text"
                value={newBatchName}
                onChange={(e) => setNewBatchName(e.target.value)}
                placeholder="2026-2027"
              />
              <button type="button" className="primary-btn" onClick={handleCreateBatch}>
                Add Batch
              </button>
            </div>
          </div>

          <div className="field-group">
            <label>Add Year to {filters.batch_id ? 'selected batch' : '(choose batch above)'}</label>
            <div className="inline-action">
              <select value={newYearName} onChange={(e) => setNewYearName(e.target.value)}>
                {defaultYearOptions.map((option) => (
                  <option key={option.label} value={option.label}>
                    {option.label}
                  </option>
                ))}
              </select>
              <button type="button" className="secondary-btn" onClick={handleCreateStudyYear}>
                Add Year
              </button>
            </div>
          </div>

          <div className="field-group">
            <label>Add Section to {filters.study_year_id ? 'selected year' : '(choose year above)'}</label>
            <div className="inline-action">
              <input
                type="text"
                value={newSectionName}
                onChange={(e) => setNewSectionName(e.target.value)}
                placeholder="A"
              />
              <button type="button" className="secondary-btn" onClick={handleCreateSection}>
                Add Section
              </button>
            </div>
          </div>
        </div>
      </div>

      <div className="page-card">
        <div className="page-card-header">
          <div>
            <h2>{studentForm.id ? 'Edit Student' : 'Add Student'}</h2>
            <p>Register number and student name are mandatory fields.</p>
          </div>

          <div className="page-actions">
            <button
              type="button"
              className="ghost-btn"
              onClick={resetStudentForm}
            >
              Clear
            </button>
          </div>
        </div>

        <form className="registry-form" onSubmit={handleSubmit}>
          <div className="class-target">
            {formClassText ? (
              <>
                Class: <strong>{formClassText}</strong>
                {studentForm.id ? ' (editing an existing student)' : ' (from the top bar)'}
              </>
            ) : (
              'Choose batch, year and section in the top bar first.'
            )}
          </div>

          <div className="form-grid three">
            <div className="field-group">
              <label>Register No *</label>
              <input
                type="text"
                value={studentForm.register_no}
                onChange={(e) => handleStudentFormChange('register_no', e.target.value)}
                placeholder="23AIDS001"
                required
              />
            </div>

            <div className="field-group">
              <label>Student Name *</label>
              <input
                type="text"
                value={studentForm.student_name}
                onChange={(e) => handleStudentFormChange('student_name', e.target.value)}
                placeholder="Student name"
                required
              />
            </div>

            <div className="field-group">
              <label>Status</label>
              <select
                value={studentForm.status}
                onChange={(e) => handleStudentFormChange('status', e.target.value)}
              >
                <option value="Active">Active</option>
                <option value="Inactive">Inactive</option>
                <option value="Transferred">Transferred</option>
              </select>
            </div>
          </div>

          <div className="form-grid three">
            <div className="field-group">
              <label>Phone</label>
              <input
                type="text"
                value={studentForm.phone}
                onChange={(e) => handleStudentFormChange('phone', e.target.value)}
                placeholder="Phone number"
              />
            </div>

            <div className="field-group">
              <label>Email</label>
              <input
                type="email"
                value={studentForm.email}
                onChange={(e) => handleStudentFormChange('email', e.target.value)}
                placeholder="Email address"
              />
            </div>

            <div className="field-group">
              <label>Date of Birth</label>
              <input
                type="date"
                value={studentForm.dob}
                onChange={(e) => handleStudentFormChange('dob', e.target.value)}
              />
            </div>
          </div>

          <div className="form-grid three">
            <div className="field-group">
              <label>Gender</label>
              <input
                type="text"
                value={studentForm.gender}
                onChange={(e) => handleStudentFormChange('gender', e.target.value)}
                placeholder="Gender"
              />
            </div>

            <div className="field-group">
              <label>Admission No</label>
              <input
                type="text"
                value={studentForm.admission_no}
                onChange={(e) => handleStudentFormChange('admission_no', e.target.value)}
                placeholder="Admission number"
              />
            </div>

            <div className="field-group">
              <label>Blood Group</label>
              <input
                type="text"
                value={studentForm.blood_group}
                onChange={(e) => handleStudentFormChange('blood_group', e.target.value)}
                placeholder="Blood group"
              />
            </div>
          </div>

          <div className="form-grid three">
            <div className="field-group">
              <label>Parent Name</label>
              <input
                type="text"
                value={studentForm.parent_name}
                onChange={(e) => handleStudentFormChange('parent_name', e.target.value)}
                placeholder="Parent or guardian name"
              />
            </div>

            <div className="field-group">
              <label>Parent Phone</label>
              <input
                type="text"
                value={studentForm.parent_phone}
                onChange={(e) => handleStudentFormChange('parent_phone', e.target.value)}
                placeholder="Parent phone number"
              />
            </div>

            <div className="field-group">
              <label>Address</label>
              <textarea
                rows="2"
                value={studentForm.address}
                onChange={(e) => handleStudentFormChange('address', e.target.value)}
                placeholder="Address"
              />
            </div>
          </div>

          <div className="custom-fields-box">
            <div className="page-card-header compact">
              <div>
                <h3>Custom Fields</h3>
                <p>Add extra student-specific fields when needed.</p>
              </div>

              <button
                type="button"
                className="secondary-btn"
                onClick={addCustomField}
              >
                + Add Field
              </button>
            </div>

            {studentForm.custom_fields.length ? (
              <div className="custom-fields-list">
                {studentForm.custom_fields.map((field, index) => (
                  <div className="custom-row" key={index}>
                    <input
                      type="text"
                      value={field.key}
                      onChange={(e) =>
                        updateCustomField(index, 'key', e.target.value)
                      }
                      placeholder="Field name"
                    />

                    <input
                      type="text"
                      value={field.value}
                      onChange={(e) =>
                        updateCustomField(index, 'value', e.target.value)
                      }
                      placeholder="Field value"
                    />

                    <button
                      type="button"
                      className="danger-btn"
                      onClick={() => removeCustomField(index)}
                    >
                      Remove
                    </button>
                  </div>
                ))}
              </div>
            ) : (
              <div className="subtle-note">No custom fields added.</div>
            )}
          </div>

          <div className="form-submit-row">
            <button type="submit" className="primary-btn" disabled={isSaving}>
              {isSaving
                ? 'Saving...'
                : studentForm.id
                ? 'Update Student'
                : 'Add Student'}
            </button>
          </div>
        </form>
      </div>

      <div className="page-card">
        <div className="page-card-header">
          <div>
            <h2>Student Records</h2>
            <p>Search by student name or register number.</p>
          </div>

          <div className="page-actions">
            <input
              type="file"
              ref={fileInputRef}
              accept=".xlsx,.xls,.csv"
              style={{ display: 'none' }}
              onChange={handleImportFileSelected}
            />

            <button
              type="button"
              className="secondary-btn"
              onClick={handleImportButtonClick}
              disabled={isImporting}
            >
              {isImporting ? 'Importing...' : 'Import Excel'}
            </button>

            <button
              type="button"
              className="ghost-btn"
              onClick={handleExportExcel}
            >
              Export Excel
            </button>
          </div>
        </div>

        <div className="registry-toolbar two">
          <div className="field-group">
            <label>Search</label>
            <input
              type="text"
              value={searchText}
              onChange={(e) => setSearchText(e.target.value)}
              placeholder="Search by register number or name"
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

        <div className="subtle-note">
          Import adds or updates students in the class chosen in the top bar (matched by Register No).
          Export downloads the students currently shown in the table below.
        </div>

        <div className="table-wrap">
          <table className="erp-table">
            <thead>
              <tr>
                <th>Register No</th>
                <th>Name</th>
                <th>Batch</th>
                <th>Year</th>
                <th>Section</th>
                <th>Phone</th>
                <th>Email</th>
                <th>Status</th>
                <th style={{ width: 170 }}>Actions</th>
              </tr>
            </thead>

            <tbody>
              {isLoadingStudents ? (
                <tr>
                  <td colSpan="9" className="no-data">
                    Loading student records...
                  </td>
                </tr>
              ) : students.length ? (
                students.map((student) => (
                  <tr key={student.id}>
                    <td>{student.register_no || '-'}</td>
                    <td>{student.student_name || '-'}</td>
                    <td>{student.batch_name || '-'}</td>
                    <td>{student.year_name || '-'}</td>
                    <td>{student.section_name || '-'}</td>
                    <td>{student.phone || '-'}</td>
                    <td>{student.email || '-'}</td>
                    <td>{student.status || '-'}</td>
                    <td>
                      <div className="table-actions">
                        <button
                          type="button"
                          className="table-btn edit"
                          onClick={() => handleEditStudent(student)}
                        >
                          Edit
                        </button>

                        <button
                          type="button"
                          className="table-btn delete"
                          onClick={() => handleDeleteStudent(student.id)}
                        >
                          Delete
                        </button>
                      </div>
                    </td>
                  </tr>
                ))
              ) : (
                <tr>
                  <td colSpan="9" className="no-data">
                    No student records found.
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