import React, { useEffect, useMemo, useRef, useState } from 'react';
import Dashboard from './pages/Dashboard';
import StudentRegistry from './pages/StudentRegistry';
import Attendance from './pages/Attendance';
import StaffDetails from './pages/StaffDetails';
import Timetable from './pages/Timetable';
import ExamModule from './pages/ExamModule';
import ActivityLog from './pages/ActivityLog';
import PendingDues from './pages/PendingDues';
import FormsSheets from './pages/FormsSheets/FormsSheetsPage';
import LoginScreen from './pages/LoginScreen';
import PortalSettings from './components/PortalSettings';
import { PinConfirmProvider } from './components/PinConfirm';
import { WorkingClassProvider, WorkingClassBar } from './context/WorkingClassContext';
import citWatermark from './assets/cit-watermark.jpg';
import citLogo from './assets/cit-logo.jpg';
import './app.css';

const NAV_ICONS = {
  dashboard: '🏠',
  students: '🎓',
  attendance: '🗓️',
  staff: '🧑‍🏫',
  timetable: '📚',
  exams: '📝',
  dues: '💳',
  forms: '🧾',
  settings: '⚙️'
};

function SettingsPage({ settings, onSave, isSaving }) {
  const [form, setForm] = useState({
    college_name: '',
    department_name: '',
    department_code: '',
    periods_per_day: 8,
    student_email_domain: ''
  });
  const [brandMessage, setBrandMessage] = useState('');

  useEffect(() => {
    if (settings) {
      setForm({
        college_name: settings.college_name || '',
        department_name: settings.department_name || '',
        department_code: settings.department_code || '',
        periods_per_day: settings.periods_per_day || 8,
        student_email_domain: settings.student_email_domain || ''
      });
    }
  }, [settings]);

  function handleChange(field, value) {
    setForm((prev) => ({ ...prev, [field]: value }));
  }

  async function handleSubmit(event) {
    event.preventDefault();
    await onSave(form);
  }

  // Picks a logo or background from the PC and saves it. Reset returns to the default image.
  async function changeImage(kind, reset) {
    try {
      setBrandMessage('');
      if (reset) {
        await onSave({ [`${kind}_data_url`]: '' });
        setBrandMessage('Default image restored.');
        return;
      }
      const picked = await window.erpAPI.pickImage(kind);
      if (picked.canceled) return;
      await onSave({ [`${kind}_data_url`]: picked.dataUrl });
      setBrandMessage(kind === 'logo' ? 'Logo saved.' : 'Background saved.');
    } catch (error) {
      setBrandMessage(error.message);
    }
  }

  return (
    <div className="registry-layout">
      <div className="page-card">
        <div className="page-card-header">
          <div>
            <h2>Settings</h2>
            <p>Current college and department configuration</p>
          </div>
        </div>

        <form className="registry-form" onSubmit={handleSubmit}>
          <div className="settings-grid">
            <div className="field-group">
              <label>College Name</label>
              <input
                type="text"
                value={form.college_name}
                onChange={(e) => handleChange('college_name', e.target.value)}
              />
            </div>

            <div className="field-group">
              <label>Department Name</label>
              <input
                type="text"
                value={form.department_name}
                onChange={(e) => handleChange('department_name', e.target.value)}
              />
            </div>

            <div className="field-group">
              <label>Department Code</label>
              <input
                type="text"
                value={form.department_code}
                onChange={(e) => handleChange('department_code', e.target.value)}
              />
            </div>

            <div className="field-group">
              <label>Periods Per Day</label>
              <input
                type="number"
                min="1"
                max="12"
                value={form.periods_per_day}
                onChange={(e) => handleChange('periods_per_day', Number(e.target.value))}
              />
            </div>

            <div className="field-group">
              <label>Student login email ends with</label>
              <input
                type="text"
                placeholder="citchennai.net"
                value={form.student_email_domain}
                onChange={(e) => handleChange('student_email_domain', e.target.value)}
              />
              <small className="field-hint">
                {form.student_email_domain
                  ? `Students sign in only with addresses ending in @${form.student_email_domain}.`
                  : 'Not set yet. Students cannot sign in until you enter it.'}
              </small>
            </div>
          </div>

          <div className="form-submit-row">
            <button type="submit" className="primary-btn" disabled={isSaving}>
              {isSaving ? 'Saving...' : 'Save Settings'}
            </button>
          </div>
        </form>

        <div className="brand-grid">
          <div className="brand-item">
            <strong>College logo</strong>
            <img
              src={settings?.logo_data_url || citLogo}
              alt="College logo preview"
              className="brand-preview logo"
            />
            <div className="brand-actions">
              <button type="button" className="secondary-btn" onClick={() => changeImage('logo', false)} disabled={isSaving}>
                Change logo
              </button>
              {settings?.logo_data_url ? (
                <button type="button" className="secondary-btn" onClick={() => changeImage('logo', true)} disabled={isSaving}>
                  Use default
                </button>
              ) : null}
            </div>
          </div>

          <div className="brand-item">
            <strong>Background image</strong>
            <img
              src={settings?.background_data_url || citWatermark}
              alt="Background preview"
              className="brand-preview"
            />
            <div className="brand-actions">
              <button type="button" className="secondary-btn" onClick={() => changeImage('background', false)} disabled={isSaving}>
                Change background
              </button>
              {settings?.background_data_url ? (
                <button type="button" className="secondary-btn" onClick={() => changeImage('background', true)} disabled={isSaving}>
                  Use default
                </button>
              ) : null}
            </div>
          </div>
        </div>
        {brandMessage ? <p className="portal-message ok" role="status">{brandMessage}</p> : null}
      </div>
    </div>
  );
}

// Pages that work on one class. The class bar is shown above them.
const CLASS_PAGES = ['dashboard', 'students', 'attendance', 'staff', 'timetable', 'exams', 'dues'];

export default function App() {
  const [currentUser, setCurrentUser] = useState(null);
  const [activePage, setActivePage] = useState('dashboard');
  const [settings, setSettings] = useState(null);
  const [isLoading, setIsLoading] = useState(true);
  const [isSavingSettings, setIsSavingSettings] = useState(false);
  const navRef = useRef(null);

  const menuItems = useMemo(
    () => [
      { key: 'dashboard', label: 'Dashboard' },
      { key: 'students', label: 'Student Registry' },
      { key: 'attendance', label: 'Attendance' },
      { key: 'staff', label: 'Staff Details' },
      { key: 'timetable', label: 'Timetable' },
      { key: 'exams', label: 'Exam Module' },
      { key: 'dues', label: 'Pending Dues' },
      { key: 'forms', label: 'Forms & Sheets' },
      { key: 'activity', label: 'Activity Log' },
      { key: 'settings', label: 'Settings' }
    ],
    []
  );

  useEffect(() => {
    async function loadSettings() {
      try {
        setIsLoading(true);
        const response = window?.erpAPI?.getSettings ? await window.erpAPI.getSettings() : {};
        setSettings(response || {});
      } catch (error) {
        console.error('Failed to load settings:', error);
        setSettings({});
      } finally {
        setIsLoading(false);
      }
    }

    loadSettings();
  }, []);

  async function handleSaveSettings(form) {
    try {
      setIsSavingSettings(true);
      const response = await window.erpAPI.saveSettings(form);
      setSettings(response?.data || form);
    } catch (error) {
      console.error('Failed to save settings:', error);
    } finally {
      setIsSavingSettings(false);
    }
  }

  // Up / Down move through the side menu and open each page; Enter opens the focused one.
  function handleNavKeyDown(event) {
    if (event.key !== 'ArrowDown' && event.key !== 'ArrowUp') return;
    const items = Array.from(navRef.current?.querySelectorAll('.nav-item') || []);
    if (!items.length) return;
    event.preventDefault();
    const current = items.indexOf(document.activeElement);
    const step = event.key === 'ArrowDown' ? 1 : -1;
    const next = items[(current + step + items.length) % items.length];
    next.focus();
    setActivePage(next.dataset.key);
  }

  function handleLogout() {
    setCurrentUser(null);
    setActivePage('dashboard');
  }

  function renderPage() {
    switch (activePage) {
      case 'dashboard':
        return <Dashboard />;
      case 'students':
        return <StudentRegistry />;
      case 'attendance':
        return <Attendance />;
      case 'staff':
        return <StaffDetails />;
      case 'timetable':
        return <Timetable />;
      case 'exams':
        return <ExamModule />;
      case 'activity':
        return <ActivityLog />;
      case 'dues':
        return <PendingDues />;
      case 'forms':
        // Rendered below, always mounted, so its tabs keep their state.
        return null;
      case 'settings':
        return (
          <>
            <SettingsPage
              settings={settings}
              onSave={handleSaveSettings}
              isSaving={isSavingSettings}
            />
            <PortalSettings />
          </>
        );
      default:
        return <Dashboard />;
    }
  }

  if (!currentUser) {
    return <LoginScreen onLogin={setCurrentUser} settings={settings} />;
  }

  return (
    <PinConfirmProvider identifier={currentUser.identifier}>
    <WorkingClassProvider>
      <div className={`app-shell ${activePage === 'forms' ? 'app-shell-fill' : ''}`}>
        <div className="watermark-layer" aria-hidden="true">
          <img src={settings?.background_data_url || citWatermark} alt="" className="watermark-image photo" />
        </div>

        <aside className="sidebar">
          <div className="brand-block">
            <div className="brand-logo">
              <img src={settings?.logo_data_url || citLogo} alt={settings?.college_name || "College logo"} />
            </div>

            <div>
              <h1>{settings?.department_code || 'AI&DS'}</h1>
              <p>{settings?.college_name || 'College ERP System'}</p>
            </div>
          </div>

          <div className="sidebar-user">
            <div className="sidebar-user-text">
              <span className="sidebar-user-name">{currentUser.name || currentUser.identifier}</span>
              <span className="sidebar-user-role">{currentUser.role}</span>
            </div>
            <button type="button" className="sidebar-logout" onClick={handleLogout}>
              Logout
            </button>
          </div>

          <nav className="sidebar-nav" ref={navRef} onKeyDown={handleNavKeyDown} aria-label="Main menu">
            {menuItems.map((item) => (
              <button
                key={item.key}
                type="button"
                data-key={item.key}
                className={`nav-item ${activePage === item.key ? 'active' : ''}`}
                onClick={() => setActivePage(item.key)}
              >
                <span className="nav-item-icon" aria-hidden="true">
                  {NAV_ICONS[item.key]}
                </span>
                {item.label}
              </button>
            ))}
          </nav>
        </aside>

        <main className="main-content">
          <section className={`content-area ${activePage === 'forms' ? 'content-area-fill' : ''}`}>
            {isLoading ? (
              <div className="page-card">
                <div className="loading-box">Loading ERP data...</div>
              </div>
            ) : (
              <>
                {CLASS_PAGES.includes(activePage) ? <WorkingClassBar /> : null}
                {renderPage()}
                <FormsSheets hidden={activePage !== 'forms'} />
              </>
            )}
          </section>
        </main>
      </div>
    </WorkingClassProvider>
    </PinConfirmProvider>
  );
}
