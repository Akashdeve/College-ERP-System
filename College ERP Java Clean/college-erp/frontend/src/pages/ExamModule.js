import React, { useEffect, useState } from 'react';
import { onGridKeyDown, onGridWheel } from '../utils/gridNav';
import { useWorkingClass } from '../context/WorkingClassContext';
import StatBar from '../components/StatBar';

const examTypeOptions = [
  'IA-1',
  'IA-2',
  'IA-3',
  'Semester'
];

export default function ExamModule() {
  // The class is chosen once in the top bar and used here.
  const { filters: classSel, update: updateClass, ready: classReady } = useWorkingClass();

  const [subjectOptions, setSubjectOptions] = useState([]);
  const [examRows, setExamRows] = useState([]);
  const [examSearch, setExamSearch] = useState('');
  const [failLimitInput, setFailLimitInput] = useState('');
  const [customSubject, setCustomSubject] = useState('');
  const [statusMessage, setStatusMessage] = useState('');
  const [isLoadingSubjects, setIsLoadingSubjects] = useState(false);
  const [isLoadingRows, setIsLoadingRows] = useState(false);
  const [isSaving, setIsSaving] = useState(false);

  const [pageFilters, setPageFilters] = useState({
    exam_type: 'IA-1',
    subject_name: ''
  });

  const filters = { ...pageFilters, ...classSel };

  // Subjects come from Staff Details and saved exam subjects, so load them on open
  // (no class needed); reload when the class changes too.
  useEffect(() => {
    loadSubjects();
  }, [classSel.batch_id, classSel.study_year_id, classSel.section_id]);

  useEffect(() => {
    if (!classReady) {
      setPageFilters((prev) => ({ ...prev, subject_name: '' }));
    }
  }, [classReady]);

  // Saves a typed subject so it stays in the list, then selects it.
  async function handleAddSubject() {
    const name = customSubject.trim();
    if (!name) return;
    try {
      await window.erpAPI.addExamSubject({ name });
      await loadSubjects();
      setCustomSubject('');
      handleFilterChange('subject_name', name);
      setStatusMessage(`"${name}" added to the subject list.`);
    } catch (error) {
      setStatusMessage(error?.message || 'Could not add the subject.');
    }
  }

  async function loadSubjects() {
    try {
      setIsLoadingSubjects(true);

      const response = await window.erpAPI.getExamSubjects({
        batch_id: Number(filters.batch_id),
        study_year_id: Number(filters.study_year_id),
        section_id: Number(filters.section_id)
      });

      const subjects = Array.isArray(response) ? response : [];
      setSubjectOptions(subjects);

      // Keep the current choice (even a typed subject); only pick the first when none is set.
      setPageFilters((prev) => ({
        ...prev,
        subject_name: prev.subject_name || subjects[0] || ''
      }));
    } catch (error) {
      console.error('Failed to load subjects:', error);
      setStatusMessage(error?.message || 'Failed to load subjects.');
      setSubjectOptions([]);
    } finally {
      setIsLoadingSubjects(false);
    }
  }

  function handleFilterChange(field, value) {
    if (field === 'batch_id' || field === 'study_year_id' || field === 'section_id') {
      updateClass(field, value);
      setPageFilters((prev) => ({ ...prev, subject_name: '' }));
      return;
    }
    setPageFilters((prev) => ({ ...prev, [field]: value }));
  }

  function is50MarkPattern(examType) {
    return examType === 'IA-1' || examType === 'IA-2';
  }

  function is100MarkPattern(examType) {
    return examType === 'IA-3';
  }

  function isGradePattern(examType) {
    return examType === 'Semester';
  }

  async function handleLoadExamRows() {
    if (
      !filters.batch_id ||
      !filters.study_year_id ||
      !filters.section_id ||
      !filters.exam_type ||
      !filters.subject_name
    ) {
      setStatusMessage('Select batch, year, section, exam type, and subject first.');
      return;
    }

    try {
      setIsLoadingRows(true);

      const response = await window.erpAPI.getExamEntries({
        batch_id: Number(filters.batch_id),
        study_year_id: Number(filters.study_year_id),
        section_id: Number(filters.section_id),
        exam_type: filters.exam_type,
        subject_name: filters.subject_name
      });

      const rows = Array.isArray(response)
        ? response.map((student) => ({
            id: student.id,
            student_id: student.student_id || student.id,
            register_no: student.register_no || '',
            student_name: student.student_name || '',
            mark_50: student.mark_50 ?? '',
            mark_100: student.mark_100 ?? '',
            grade: student.grade || ''
          }))
        : [];

      setExamRows(rows);
      setStatusMessage('Exam records loaded successfully.');
    } catch (error) {
      console.error('Failed to load exam rows:', error);
      setStatusMessage(error?.message || 'Failed to load exam entries.');
    } finally {
      setIsLoadingRows(false);
    }
  }

  function handleMark50Change(rowId, value) {
    const cleaned = value === '' ? '' : Number(value);

    setExamRows((prev) =>
      prev.map((row) => {
        if (row.id !== rowId) return row;

        if (value === '') {
          return {
            ...row,
            mark_50: '',
            mark_100: ''
          };
        }

        return {
          ...row,
          mark_50: cleaned,
          mark_100: cleaned * 2
        };
      })
    );
  }

  function handleMark100Change(rowId, value) {
    const cleaned = value === '' ? '' : Number(value);

    setExamRows((prev) =>
      prev.map((row) =>
        row.id === rowId
          ? {
              ...row,
              mark_100: cleaned
            }
          : row
      )
    );
  }

  function handleGradeChange(rowId, value) {
    setExamRows((prev) =>
      prev.map((row) =>
        row.id === rowId
          ? {
              ...row,
              grade: value.toUpperCase()
            }
          : row
      )
    );
  }

  async function handleSaveExamRows() {
    if (!examRows.length) {
      setStatusMessage('No exam rows available to save.');
      return;
    }

    if (
      !filters.batch_id ||
      !filters.study_year_id ||
      !filters.section_id ||
      !filters.exam_type ||
      !filters.subject_name
    ) {
      setStatusMessage('Missing required exam filters.');
      return;
    }

    if (is50MarkPattern(filters.exam_type)) {
      const invalidRow = examRows.find(
        (row) =>
          row.mark_50 !== '' &&
          (Number(row.mark_50) < 0 || Number(row.mark_50) > 50)
      );

      if (invalidRow) {
        setStatusMessage(`50 mark entry must be between 0 and 50 for ${invalidRow.student_name}.`);
        return;
      }
    }

    if (is100MarkPattern(filters.exam_type)) {
      const invalidRow = examRows.find(
        (row) =>
          row.mark_100 !== '' &&
          (Number(row.mark_100) < 0 || Number(row.mark_100) > 100)
      );

      if (invalidRow) {
        setStatusMessage(`100 mark entry must be between 0 and 100 for ${invalidRow.student_name}.`);
        return;
      }
    }

    if (isGradePattern(filters.exam_type)) {
      const invalidGradeRow = examRows.find(
        (row) => !String(row.grade || '').trim()
      );

      if (invalidGradeRow) {
        setStatusMessage(`Grade is required for ${invalidGradeRow.student_name}.`);
        return;
      }
    }

    const payload = {
      batch_id: Number(filters.batch_id),
      study_year_id: Number(filters.study_year_id),
      section_id: Number(filters.section_id),
      exam_type: filters.exam_type,
      subject_name: filters.subject_name,
      entries: examRows.map((row) => ({
        student_id: row.student_id,
        register_no: row.register_no,
        student_name: row.student_name,
        mark_50: is50MarkPattern(filters.exam_type)
          ? row.mark_50 === '' ? null : Number(row.mark_50)
          : null,
        mark_100:
          is50MarkPattern(filters.exam_type) || is100MarkPattern(filters.exam_type)
            ? row.mark_100 === '' ? null : Number(row.mark_100)
            : null,
        grade: isGradePattern(filters.exam_type)
          ? String(row.grade || '').trim().toUpperCase()
          : null
      }))
    };

    try {
      setIsSaving(true);
      await window.erpAPI.saveExamEntries(payload);
      setStatusMessage('Exam records saved successfully.');
    } catch (error) {
      console.error('Failed to save exam rows:', error);
      setStatusMessage(error?.message || 'Failed to save exam records.');
    } finally {
      setIsSaving(false);
    }
  }

  // Pass / fail is shown on screen only. A mark at or below the limit is a fail.
  const failLimit = failLimitInput.trim() === '' ? null : Number(failLimitInput);
  const gradeMode = isGradePattern(filters.exam_type);
  const FAIL_GRADES = ['F', 'RA', 'U'];

  function resultOf(row) {
    if (gradeMode) {
      const grade = String(row.grade || '').trim().toUpperCase();
      if (!grade) return 'pending';
      return FAIL_GRADES.includes(grade) ? 'fail' : 'pass';
    }
    if (row.mark_100 === '' || row.mark_100 === null || row.mark_100 === undefined) return 'pending';
    const mark = Number(row.mark_100);
    if (Number.isNaN(mark)) return 'pending';
    if (failLimit === null || Number.isNaN(failLimit)) return 'entered';
    return mark <= failLimit ? 'fail' : 'pass';
  }

  const resultCounts = examRows.reduce(
    (acc, row) => {
      acc[resultOf(row)] += 1;
      return acc;
    },
    { pass: 0, fail: 0, entered: 0, pending: 0 }
  );
  const canShowPassFail = gradeMode || (failLimit !== null && !Number.isNaN(failLimit));

  // Search by name or register no. The saved list is never changed by search.
  const examSearchTerm = examSearch.trim().toLowerCase();
  const visibleExamRows = examSearchTerm
    ? examRows.filter(
        (row) =>
          String(row.register_no || '').toLowerCase().includes(examSearchTerm) ||
          String(row.student_name || '').toLowerCase().includes(examSearchTerm)
      )
    : examRows;

  return (
    <div className="registry-layout">
      <div className="page-card">
        <div className="page-card-header">
          <div>
            <h2>Exam Entry</h2>
            <p>Pick the exam and subject. The class is chosen at the top of the page.</p>
          </div>
        </div>

        {statusMessage ? <div className="inline-message">{statusMessage}</div> : null}

        <div className="registry-toolbar two">
          <div className="field-group">
            <label>Exam Type</label>
            <select
              value={filters.exam_type}
              onChange={(e) => handleFilterChange('exam_type', e.target.value)}
            >
              {examTypeOptions.map((examType) => (
                <option key={examType} value={examType}>
                  {examType}
                </option>
              ))}
            </select>
          </div>

          <div className="field-group">
            <label>Subject</label>
            <select
              value={subjectOptions.includes(filters.subject_name) ? filters.subject_name : ''}
              onChange={(e) => {
                setCustomSubject('');
                handleFilterChange('subject_name', e.target.value);
              }}
            >
              <option value="">
                {subjectOptions.length ? 'Choose a subject' : isLoadingSubjects ? 'Loading subjects...' : 'No subjects yet'}
              </option>
              {subjectOptions.map((subject) => (
                <option key={subject} value={subject}>
                  {subject}
                </option>
              ))}
            </select>
            <div className="subject-add-row">
              <input
                type="text"
                className="subject-custom"
                value={customSubject}
                placeholder="Or type a subject not listed"
                onChange={(e) => {
                  setCustomSubject(e.target.value);
                  handleFilterChange('subject_name', e.target.value);
                }}
              />
              <button
                type="button"
                className="secondary-btn"
                onClick={handleAddSubject}
                disabled={!customSubject.trim()}
              >
                Add subject
              </button>
            </div>
          </div>
        </div>

        <div className="bulk-toolbar">
          <button
            type="button"
            className="primary-btn"
            onClick={handleLoadExamRows}
            disabled={isLoadingRows || isLoadingSubjects}
          >
            {isLoadingRows ? 'Loading...' : 'Load Exam Register'}
          </button>

          <button
            type="button"
            className="primary-btn"
            onClick={handleSaveExamRows}
            disabled={isSaving || !examRows.length}
          >
            {isSaving ? 'Saving...' : 'Save Exam Records'}
          </button>
        </div>
      </div>

      <div className="page-card">
        <div className="page-card-header">
          <div>
            <h2>Exam Entry Register</h2>
            <p>
              IA-1 and IA-2 use 50 to 100 conversion, IA-3 uses direct 100 marks,
              and Semester uses grade entry.
            </p>
          </div>
        </div>

        <div className="search-row">
          <div className="field-group">
            <label>Search by name or register no</label>
            <input
              type="text"
              value={examSearch}
              onChange={(e) => setExamSearch(e.target.value)}
              placeholder="e.g. 23AD045 or Kishore"
            />
          </div>
          <div className="field-group threshold">
            <label>Fail if mark is at or below</label>
            <input
              type="number"
              min="0"
              max="100"
              className="reason-input"
              value={failLimitInput}
              onChange={(e) => setFailLimitInput(e.target.value)}
              placeholder="e.g. 39"
              disabled={gradeMode}
            />
          </div>
          <span className="search-count">
            {visibleExamRows.length} of {examRows.length} shown
          </span>
        </div>

        <StatBar
          title={canShowPassFail ? 'Result' : 'Marks entered'}
          total={examRows.length}
          segments={
            canShowPassFail
              ? [
                  { label: 'Pass', value: resultCounts.pass, tone: 'good' },
                  { label: 'Fail', value: resultCounts.fail, tone: 'bad' },
                  { label: 'Pending', value: resultCounts.pending, tone: 'neutral' }
                ]
              : [
                  { label: 'Entered', value: examRows.length - resultCounts.pending, tone: 'info' },
                  { label: 'Pending', value: resultCounts.pending, tone: 'neutral' }
                ]
          }
          note={
            canShowPassFail && examRows.length - resultCounts.pending
              ? `Pass rate ${Math.round((resultCounts.pass / (resultCounts.pass + resultCounts.fail || 1)) * 1000) / 10}%`
              : null
          }
        />

        <div className="table-wrap">
          <table className="erp-table exam-grid" onKeyDown={onGridKeyDown} onWheel={onGridWheel}>
            <thead>
              <tr>
                <th>Register No</th>
                <th>Student Name</th>
                {is50MarkPattern(filters.exam_type) ? (
                  <>
                    <th>Mark Out of 50</th>
                    <th>Mark Out of 100</th>
                  </>
                ) : null}

                {is100MarkPattern(filters.exam_type) ? (
                  <th>Mark Out of 100</th>
                ) : null}

                {isGradePattern(filters.exam_type) ? (
                  <th>Grade</th>
                ) : null}
                <th>Result</th>
              </tr>
            </thead>

            <tbody>
              {isLoadingRows ? (
                <tr>
                  <td
                    colSpan={is50MarkPattern(filters.exam_type) ? 5 : 4}
                    className="no-data"
                  >
                    Loading exam register...
                  </td>
                </tr>
              ) : visibleExamRows.length ? (
                visibleExamRows.map((row, rowIndex) => (
                  <tr key={row.id}>
                    <td>{row.register_no || '-'}</td>
                    <td>{row.student_name || '-'}</td>

                    {is50MarkPattern(filters.exam_type) ? (
                      <>
                        <td>
                          <input
                            type="number"
                            min="0"
                            max="50"
                            className="reason-input"
                            value={row.mark_50}
                            onChange={(e) => handleMark50Change(row.id, e.target.value)}
                            onFocus={(e) => e.target.select()}
                            placeholder="0 - 50"
                            data-nav
                            data-row={rowIndex}
                            data-col="mark50"
                          />
                        </td>
                        <td>
                          <input
                            type="number"
                            className="reason-input"
                            value={row.mark_100}
                            readOnly
                            placeholder="Auto"
                          />
                        </td>
                      </>
                    ) : null}

                    {is100MarkPattern(filters.exam_type) ? (
                      <td>
                        <input
                          type="number"
                          min="0"
                          max="100"
                          className="reason-input"
                          value={row.mark_100}
                          onChange={(e) => handleMark100Change(row.id, e.target.value)}
                          onFocus={(e) => e.target.select()}
                          placeholder="0 - 100"
                          data-nav
                          data-row={rowIndex}
                          data-col="mark100"
                        />
                      </td>
                    ) : null}

                    {isGradePattern(filters.exam_type) ? (
                      <td>
                        <input
                          type="text"
                          className="reason-input"
                          value={row.grade}
                          onChange={(e) => handleGradeChange(row.id, e.target.value)}
                          onFocus={(e) => e.target.select()}
                          placeholder="O / A+ / A / B+"
                          data-nav
                          data-row={rowIndex}
                          data-col="grade"
                        />
                      </td>
                    ) : null}

                    <td>
                      {(() => {
                        const result = resultOf(row);
                        if (result === 'pass') return <span className="result-badge pass">Pass</span>;
                        if (result === 'fail') return <span className="result-badge fail">Fail</span>;
                        return <span className="result-badge none">{result === 'entered' ? 'Entered' : '—'}</span>;
                      })()}
                    </td>
                  </tr>
                ))
              ) : (
                <tr>
                  <td
                    colSpan={is50MarkPattern(filters.exam_type) ? 5 : 4}
                    className="no-data"
                  >
                    No exam register loaded.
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