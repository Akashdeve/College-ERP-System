import React from 'react';

const WHATSAPP_HOME = 'https://web.whatsapp.com/';

// A wa.me link makes WhatsApp Web redirect to its send page. Going straight to the send page skips that.
function toWebLink(url) {
  const match = String(url).match(/^https:\/\/wa\.me\/(\d+)(\?.*)?$/);
  if (!match) return url;
  const query = match[2] ? match[2].slice(1) : '';
  return `https://web.whatsapp.com/send?phone=${match[1]}${query ? `&${query}` : ''}`;
}

// WhatsApp Web cannot be shown inside a web page (WhatsApp blocks it), so it opens in its own
// browser tab. `pendingTarget` is an object like { url } set by the Send on WhatsApp buttons.
export default function WhatsAppTab({ pendingTarget }) {
  const chatUrl = pendingTarget?.url ? toWebLink(pendingTarget.url) : '';

  function open(url) {
    window.erpAPI.openExternal(url).catch(() => {});
  }

  return (
    <div className="page-card">
      <h3>WhatsApp</h3>
      <p className="inline-message">
        WhatsApp Web opens in a separate browser tab. Scan the QR code once with the phone and the browser remembers it.
      </p>
      <div className="fs-toolbar fs-group">
        {chatUrl ? (
          <button type="button" className="primary-btn" onClick={() => open(chatUrl)}>
            Open the chat
          </button>
        ) : null}
        <button type="button" className="ghost-btn" onClick={() => open(WHATSAPP_HOME)}>
          Open WhatsApp Web
        </button>
      </div>
      {chatUrl ? <div className="fs-link-text">{chatUrl}</div> : null}
    </div>
  );
}
