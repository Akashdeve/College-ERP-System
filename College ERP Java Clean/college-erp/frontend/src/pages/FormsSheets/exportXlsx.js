import * as XLSX from 'xlsx';
import { formatDateTime } from './shared';

// Builds an .xlsx from a form or sheet detail (one row per student) and asks the
// main process to save it where the user chooses. Returns the save result.
export async function exportResponsesXlsx(detail) {
  const header = [
    'Register No',
    'Student Name',
    ...detail.columns.map((c) => c.label),
    'Status',
    'Submitted'
  ];

  const body = detail.rows.map((row) => [
    row.register_no,
    row.student_name,
    ...detail.columns.map((c) => row.values[c.key] || ''),
    row.filled ? 'Filled' : 'Not filled',
    row.filled ? formatDateTime(row.submitted_at) : ''
  ]);

  const worksheet = XLSX.utils.aoa_to_sheet([header, ...body]);
  const workbook = XLSX.utils.book_new();
  const sheetName = detail.sheet.title.replace(/[\\/?*[\]:]/g, '').slice(0, 31) || 'Sheet1';
  XLSX.utils.book_append_sheet(workbook, worksheet, sheetName);
  const base64 = XLSX.write(workbook, { bookType: 'xlsx', type: 'base64' });

  return window.erpAPI.saveExcelFile({
    suggestedName: `${detail.sheet.title}.xlsx`,
    base64
  });
}
