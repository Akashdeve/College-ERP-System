import React, { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react';

// One class selection for the whole ERP. Staff pick Batch, Year and Section once
// in the top bar, and every page uses that class until they change it.
// The choice is remembered on this PC.
const CLASS_KEY = 'erp.workingClass';
const OLD_CLASS_KEY = 'erp.forms.workingClass';
const EMPTY_CLASS = { batch_id: '', study_year_id: '', section_id: '' };

function readSavedClass() {
  try {
    const raw = window.localStorage.getItem(CLASS_KEY) || window.localStorage.getItem(OLD_CLASS_KEY);
    const saved = JSON.parse(raw || 'null');
    return saved && saved.batch_id ? { ...EMPTY_CLASS, ...saved } : EMPTY_CLASS;
  } catch {
    return EMPTY_CLASS;
  }
}

const WorkingClassContext = createContext(null);

export function WorkingClassProvider({ children }) {
  const [structure, setStructure] = useState([]);
  const [filters, setFilters] = useState(readSavedClass);

  const reloadStructure = useCallback(async () => {
    try {
      const response = await window.erpAPI.getAcademicStructure();
      setStructure(Array.isArray(response) ? response : []);
    } catch (error) {
      console.error('Failed to load academic structure:', error);
      setStructure([]);
    }
  }, []);

  useEffect(() => {
    reloadStructure();
  }, [reloadStructure]);

  useEffect(() => {
    try {
      window.localStorage.setItem(CLASS_KEY, JSON.stringify(filters));
    } catch {
      // Storage can be unavailable; the class is then simply not remembered.
    }
  }, [filters]);

  const batch = structure.find((item) => String(item.id) === String(filters.batch_id));
  const years = batch?.years || [];
  const year = years.find((item) => String(item.id) === String(filters.study_year_id));
  const sections = year?.sections || [];

  const update = useCallback((field, value) => {
    setFilters((prev) => {
      if (field === 'batch_id') return { batch_id: value, study_year_id: '', section_id: '' };
      if (field === 'study_year_id') return { ...prev, study_year_id: value, section_id: '' };
      return { ...prev, [field]: value };
    });
  }, []);

  const ready = Boolean(filters.batch_id && filters.study_year_id && filters.section_id);

  const ids = useMemo(
    () => ({
      batch_id: Number(filters.batch_id) || null,
      study_year_id: Number(filters.study_year_id) || null,
      section_id: Number(filters.section_id) || null
    }),
    [filters]
  );

  const value = useMemo(
    () => ({
      structure,
      batch,
      years,
      year,
      sections,
      filters,
      update,
      ready,
      ids,
      reloadStructure
    }),
    [structure, batch, years, year, sections, filters, update, ready, ids, reloadStructure]
  );

  return <WorkingClassContext.Provider value={value}>{children}</WorkingClassContext.Provider>;
}

export function useWorkingClass() {
  const context = useContext(WorkingClassContext);
  if (!context) {
    throw new Error('useWorkingClass must be used inside WorkingClassProvider');
  }
  return context;
}

// The top bar: pick the class once for every page.
export function WorkingClassBar() {
  const { structure, years, year, sections, filters, update, ready } = useWorkingClass();

  return (
    <div className="working-class-bar">
      <div className="working-class-label">
        <strong>Working class</strong>
        <span>
          {ready ? classLabel(structure, filters) : 'Choose once here. All pages use this class.'}
        </span>
      </div>

      <div className="working-class-selects">
        <select value={filters.batch_id} onChange={(e) => update('batch_id', e.target.value)} aria-label="Batch">
          <option value="">Batch</option>
          {structure.map((item) => (
            <option key={item.id} value={item.id}>
              {item.name}
            </option>
          ))}
        </select>

        <select
          value={filters.study_year_id}
          onChange={(e) => update('study_year_id', e.target.value)}
          disabled={!years.length}
          aria-label="Year"
        >
          <option value="">Year</option>
          {years.map((item) => (
            <option key={item.id} value={item.id}>
              {item.name}
            </option>
          ))}
        </select>

        <select
          value={filters.section_id}
          onChange={(e) => update('section_id', e.target.value)}
          disabled={!year}
          aria-label="Section"
        >
          <option value="">Section</option>
          {sections.map((item) => (
            <option key={item.id} value={item.id}>
              {item.name}
            </option>
          ))}
        </select>
      </div>
    </div>
  );
}

// "2026-2027 · Second Year · A" for a class, or '' when it is incomplete.
export function classLabel(structure, ids) {
  const batch = structure.find((item) => String(item.id) === String(ids.batch_id));
  const year = batch?.years?.find((item) => String(item.id) === String(ids.study_year_id));
  const section = year?.sections?.find((item) => String(item.id) === String(ids.section_id));
  if (!batch || !year || !section) return '';
  return `${batch.name} · ${year.name} · ${section.name}`;
}
