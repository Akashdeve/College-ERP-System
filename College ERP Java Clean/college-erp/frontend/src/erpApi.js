// Replaces the old Electron preload bridge. The screens still call window.erpAPI.something(),
// and each call now goes to the Java (Spring Boot) REST API on the same address.

let signedIn = false;

// Drops empty values so they are not sent as filters ("", 0, null, false).
function toQuery(filters) {
  const params = new URLSearchParams();
  Object.entries(filters || {}).forEach(([key, value]) => {
    if (value === undefined || value === null || value === '' || value === 0 || value === false) return;
    params.append(key, String(value));
  });
  const text = params.toString();
  return text ? `?${text}` : '';
}

async function call(method, url, body) {
  const options = { method, credentials: 'same-origin', headers: {} };
  if (body !== undefined) {
    options.headers['Content-Type'] = 'application/json';
    options.body = JSON.stringify(body);
  }

  let response;
  try {
    response = await fetch(url, options);
  } catch {
    throw new Error('Cannot reach the ERP server. Check that it is still running.');
  }

  const data = await response.json().catch(() => null);

  if (response.status === 401 && signedIn) {
    // The server restarted or the session expired: go back to the sign-in screen.
    signedIn = false;
    window.location.reload();
  }
  if (data && typeof data === 'object' && data.success === false && data.error) {
    throw new Error(data.error);
  }
  if (!response.ok) {
    throw new Error(`The request failed (${response.status}).`);
  }
  return data;
}

const get = (url, filters) => call('GET', url + toQuery(filters));
const post = (url, body) => call('POST', url, body === undefined ? {} : body);
const put = (url, body) => call('PUT', url, body);
const del = (url) => call('DELETE', url);
const id = (value) => encodeURIComponent(value);

/* ------------------------- things only a browser can do ------------------------ */

// Only these sites may be opened from the ERP (same list as the desktop app).
const OPENABLE = [
  'https://wa.me/',
  'https://web.whatsapp.com/',
  'https://docs.google.com/',
  'https://accounts.google.com/'
];

async function openExternal(url) {
  if (!OPENABLE.some((prefix) => String(url).startsWith(prefix))) {
    throw new Error('This link is not allowed');
  }
  const opened = window.open(String(url), '_blank', 'noopener,noreferrer');
  if (!opened) throw new Error('The browser blocked the new tab. Allow pop-ups for this site and try again.');
  return { success: true };
}

// Lets the person choose a logo or background image from their computer (max 1.5 MB).
function pickImage(kind) {
  return new Promise((resolve, reject) => {
    const input = document.createElement('input');
    input.type = 'file';
    input.accept = 'image/png,image/jpeg,image/webp';
    input.addEventListener('cancel', () => resolve({ canceled: true }));
    input.addEventListener('change', () => {
      const file = input.files && input.files[0];
      if (!file) {
        resolve({ canceled: true });
        return;
      }
      if (file.size > 1.5 * 1024 * 1024) {
        reject(new Error('Choose an image smaller than 1.5 MB. Resize it and try again.'));
        return;
      }
      const reader = new FileReader();
      reader.onload = () => resolve({ canceled: false, dataUrl: String(reader.result), kind });
      reader.onerror = () => reject(new Error('Could not read that image.'));
      reader.readAsDataURL(file);
    });
    input.click();
  });
}

// Downloads an .xlsx built in the page (the browser asks where to save it).
async function saveExcelFile({ suggestedName, base64 }) {
  const bytes = Uint8Array.from(atob(String(base64)), (c) => c.charCodeAt(0));
  const blob = new Blob([bytes], {
    type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'
  });
  const link = document.createElement('a');
  link.href = URL.createObjectURL(blob);
  link.download = String(suggestedName || 'sheet.xlsx');
  document.body.appendChild(link);
  link.click();
  link.remove();
  setTimeout(() => URL.revokeObjectURL(link.href), 10000);
  return { success: true, saved: true };
}

// Google sign-in: the server returns Google's page, the browser opens it, then the server
// waits until Google sends the person back and stores the sign-in.
async function connectGoogle() {
  // The tab is opened first, inside the click, so pop-up blockers allow it.
  const tab = window.open('', '_blank');
  if (!tab) throw new Error('The browser blocked the sign-in tab. Allow pop-ups for this site and try again.');
  try {
    const { authUrl } = await post('/api/google/connect');
    tab.location.href = authUrl;
  } catch (error) {
    tab.close();
    throw error;
  }
  return post('/api/google/connect/wait');
}

/* ------------------------------------ the API ----------------------------------- */

window.erpAPI = {
  // Auth
  login: async (payload) => {
    const result = await post('/api/auth/login', payload);
    signedIn = true;
    return result;
  },
  verifyPin: (payload) => post('/api/auth/verify-pin', payload),
  resetLoginPin: (payload) => post('/api/auth/reset-pin', payload),

  // Settings / dashboard
  getSettings: () => get('/api/settings'),
  saveSettings: (payload) => put('/api/settings', payload),
  getDashboardSummary: (filters) => get('/api/dashboard', filters),

  // Academic structure
  getAcademicStructure: () => get('/api/academic/structure'),
  createBatch: (payload) => post('/api/academic/batches', payload),
  createStudyYear: (payload) => post('/api/academic/years', payload),
  createSection: (payload) => post('/api/academic/sections', payload),

  // Students
  listStudents: (filters) => get('/api/students', filters),
  addStudent: (payload) => post('/api/students', payload),
  updateStudent: (payload) => put('/api/students', payload),
  deleteStudent: (studentId) => del(`/api/students/${id(studentId)}`),
  bulkImportStudents: (payload) => post('/api/students/bulk-import', payload),

  // Staff
  listStaff: (filters) => get('/api/staff', filters),
  addStaff: (payload) => post('/api/staff', payload),
  updateStaff: (payload) => put('/api/staff', payload),
  deleteStaff: (staffId) => del(`/api/staff/${id(staffId)}`),

  // Attendance
  getAttendanceStudentList: (filters) => get('/api/attendance', filters),
  saveAttendance: (payload) => post('/api/attendance', payload),

  // Timetable
  getTimetable: (filters) => get('/api/timetable', filters),
  saveTimetable: (payload) => put('/api/timetable', payload),

  // Exams
  getExamSubjects: (filters) => get('/api/exams/subjects', filters),
  getExamEntries: (filters) => get('/api/exams/entries', filters),
  saveExamEntries: (payload) => post('/api/exams/entries', payload),
  addExamSubject: (payload) => post('/api/exams/subjects', payload),
  getAuditLog: (filters) => get('/api/audit', filters),

  // Dues
  getPendingDueEntries: (filters) => get('/api/dues', filters),
  getDueTitles: (filters) => get('/api/dues/titles', filters),
  createPendingDue: (payload) => post('/api/dues', payload),
  savePendingDuePayments: (payload) => post('/api/dues/payments', payload),
  deleteDueList: (payload) => post('/api/dues/delete-list', payload),

  // Google, Forms & Sheets
  getGoogleStatus: () => get('/api/google/status'),
  connectGoogle,
  disconnectGoogle: () => post('/api/google/disconnect'),
  cancelGoogleConnect: () => post('/api/google/cancel'),
  openExternal,
  listForms: (filters) => get('/api/forms', filters),
  getFormDetail: (formId) => get(`/api/forms/${id(formId)}`),
  createForm: (payload) => post('/api/forms', payload),
  syncForm: (formId) => post(`/api/forms/${id(formId)}/sync`),
  importForm: (payload) => post('/api/forms/import', payload),
  deleteFormRecord: (formId) => del(`/api/forms/${id(formId)}`),
  listSheets: (filters) => get('/api/sheets', filters),
  getSheetDetail: (sheetId) => get(`/api/sheets/${id(sheetId)}`),
  createSheet: (payload) => post('/api/sheets', payload),
  saveExcelFile,

  // Student portal
  portalGet: () => get('/api/portal'),
  portalProbe: (url) => post('/api/portal/probe', { url }),
  portalSave: (payload) => put('/api/portal', payload),
  portalSyncNow: () => post('/api/portal/sync'),
  portalClear: () => del('/api/portal'),

  // Branding images
  pickImage,

  // The desktop app told the WhatsApp tab when a download finished; a browser handles downloads itself.
  onWhatsAppDownload: () => () => {}
};
