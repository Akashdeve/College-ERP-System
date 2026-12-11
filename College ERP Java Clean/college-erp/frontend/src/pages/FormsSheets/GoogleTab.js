import React from 'react';

const GOOGLE_PAGES = [
  { label: 'Google Forms', url: 'https://docs.google.com/forms/u/0/' },
  { label: 'Google Sheets', url: 'https://docs.google.com/spreadsheets/u/0/' }
];

// Google does not allow its pages inside another web page, so they open in a separate browser tab.
export default function GoogleTab() {
  return (
    <div className="page-card">
      <h3>Google</h3>
      <p className="inline-message">
        Google Forms and Sheets open in a separate browser tab, using the Google account already signed in to that browser.
      </p>
      <div className="fs-toolbar fs-group">
        {GOOGLE_PAGES.map((page) => (
          <button
            key={page.label}
            type="button"
            className="ghost-btn"
            onClick={() => window.erpAPI.openExternal(page.url).catch(() => {})}
          >
            {page.label}
          </button>
        ))}
      </div>
    </div>
  );
}
