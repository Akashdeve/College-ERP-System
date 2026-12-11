import React, { useEffect, useState } from 'react';

// Student portal set-up card (Settings page). Only the HOD should change these.
export default function PortalSettings() {
  const [status, setStatus] = useState(null);
  const [url, setUrl] = useState('https://192.168.43.1:8443');
  const [syncKey, setSyncKey] = useState('');
  const [probe, setProbe] = useState(null);
  const [message, setMessage] = useState({ text: '', ok: false });
  const [busy, setBusy] = useState(false);

  async function refresh() {
    try {
      const s = await window.erpAPI.portalGet();
      setStatus(s);
      if (s.url) setUrl(s.url);
    } catch (err) {
      setMessage({ text: err.message, ok: false });
    }
  }

  useEffect(() => { refresh(); }, []);

  function say(text, ok) {
    setMessage({ text, ok: !!ok });
  }

  async function checkCertificate() {
    setProbe(null);
    setBusy(true);
    say('Connecting to the server...', true);
    try {
      const result = await window.erpAPI.portalProbe(url);
      setProbe(result);
      if (result.publicCertificate) {
        say('This is a domain address with a trusted certificate. Enter the sync key and save.', true);
      } else {
        say('Compare this fingerprint with the one the server window shows, then trust it.', true);
      }
    } catch (err) {
      say(err.message, false);
    } finally {
      setBusy(false);
    }
  }

  async function trustAndSave() {
    if (!probe) return;
    if (!probe.publicCertificate && !probe.fingerprint) {
      say('Check the certificate again before saving.', false);
      return;
    }
    if (syncKey.trim().length < 32) {
      say('Paste the sync key from the server config (at least 32 characters).', false);
      return;
    }
    setBusy(true);
    say('Saving and sending the data...', true);
    try {
      const result = await window.erpAPI.portalSave({
        url: probe.url,
        syncKey,
        fingerprint: probe.fingerprint
      });
      setSyncKey('');
      setProbe(null);
      setStatus(result.status);
      if (result.success === false) {
        say(result.error, false);
      } else {
        say(`Connected. ${result.counts.students} students sent.`, true);
      }
    } catch (err) {
      say(err.message, false);
    } finally {
      setBusy(false);
    }
  }

  async function syncNow() {
    setBusy(true);
    say('Sending the latest data...', true);
    try {
      const result = await window.erpAPI.portalSyncNow();
      say(`Sent ${result.counts.students} students, ${result.counts.attendance} attendance rows, ${result.counts.marks} marks, ${result.counts.dues} dues.`, true);
      refresh();
    } catch (err) {
      say(err.message, false);
      refresh();
    } finally {
      setBusy(false);
    }
  }

  async function disconnect() {
    setBusy(true);
    try {
      await window.erpAPI.portalClear();
      setProbe(null);
      say('Student portal disconnected on this PC.', true);
      refresh();
    } catch (err) {
      say(err.message, false);
    } finally {
      setBusy(false);
    }
  }

  const connected = status && status.configured;

  return (
    <div className="page-card portal-card">
      <div className="page-card-head">
        <h2>Student portal</h2>
        <span className={`portal-pill ${connected ? 'on' : ''}`}>
          {connected ? 'Connected' : 'Not connected'}
        </span>
      </div>
      <p className="muted">
        Students sign in on their phones with their Gmail. Every save here sends the latest data to the
        student server on the laptop, over the same hotspot or Wi-Fi.
      </p>

      <div className="portal-grid">
        <label>
          Server address
          <input value={url} onChange={(e) => setUrl(e.target.value)} placeholder="https://192.168.43.1:8443" />
        </label>
        <button type="button" className="secondary-btn" onClick={checkCertificate} disabled={busy}>
          Check certificate
        </button>
      </div>

      {probe ? (
        <div className="portal-trust">
          {probe.publicCertificate ? null : (
            <p>
              <strong>Server fingerprint:</strong>
              <code className="portal-fp">{probe.fingerprint}</code>
            </p>
          )}
          <label>
            Sync key (from the server's config.json)
            <input
              type="password"
              value={syncKey}
              onChange={(e) => setSyncKey(e.target.value)}
              autoComplete="off"
            />
          </label>
          <button type="button" className="primary-btn" onClick={trustAndSave} disabled={busy}>
            {probe.publicCertificate ? 'Save' : 'Trust this server and save'}
          </button>
        </div>
      ) : null}

      {connected ? (
        <div className="portal-actions">
          <button type="button" className="secondary-btn" onClick={syncNow} disabled={busy}>
            Send data now
          </button>
          <button type="button" className="danger-btn" onClick={disconnect} disabled={busy}>
            Disconnect
          </button>
        </div>
      ) : null}

      <div className="portal-status">
        {status?.lastSyncAt ? <span>Last sent: {new Date(status.lastSyncAt).toLocaleString()}</span> : null}
        {status?.lastError ? <span className="portal-error">Last error: {status.lastError}</span> : null}
      </div>

      {message.text ? (
        <p className={`portal-message ${message.ok ? 'ok' : 'bad'}`} role="status">{message.text}</p>
      ) : null}
    </div>
  );
}
