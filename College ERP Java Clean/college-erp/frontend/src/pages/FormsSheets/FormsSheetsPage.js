import React, { useCallback, useEffect, useState } from 'react';
import FormsTab from './FormsTab';
import SheetsTab from './SheetsTab';
import WhatsAppTab from './WhatsAppTab';
import GoogleTab from './GoogleTab';
import { useWorkingClass, WorkingClassBar } from '../../context/WorkingClassContext';
import './formsSheets.css';

// Stays mounted while other pages are open (App hides it with `hidden`),
// so the WhatsApp session and the tab state are kept like browser tabs.
export default function FormsSheets({ hidden = false }) {
  const [tab, setTab] = useState('forms');
  const [message, setMessage] = useState('');
  const [google, setGoogle] = useState({ configured: false, connected: false });
  const [isConnecting, setIsConnecting] = useState(false);
  const [waTarget, setWaTarget] = useState(null);

  // The class comes from the top bar, shared with every other page.
  const { ready: classReady, ids: classFilters } = useWorkingClass();

  const refreshGoogle = useCallback(async () => {
    try {
      setGoogle(await window.erpAPI.getGoogleStatus());
    } catch {
      setGoogle({ configured: false, connected: false });
    }
  }, []);

  useEffect(() => {
    refreshGoogle();
  }, [refreshGoogle]);

  // Send on WhatsApp buttons open the chat inside the WhatsApp tab.
  const openInWhatsApp = useCallback((url) => {
    setWaTarget({ url });
    setTab('whatsapp');
  }, []);

  async function handleConnect() {
    setIsConnecting(true);
    setMessage('Google sign-in opened in your browser. Finish signing in there, or click Cancel Sign-in.');
    try {
      await window.erpAPI.connectGoogle();
      setMessage('Google account connected.');
    } catch (error) {
      setMessage(error.message);
    } finally {
      setIsConnecting(false);
      refreshGoogle();
    }
  }

  async function handleCancelConnect() {
    try {
      await window.erpAPI.cancelGoogleConnect();
      setMessage('Google sign-in cancelled. Click Connect Google to try again.');
    } catch (error) {
      setMessage(error.message);
    }
  }

  async function handleDisconnect() {
    try {
      await window.erpAPI.disconnectGoogle();
      setMessage('Google account disconnected. Click Connect Google to sign in again.');
    } catch (error) {
      setMessage(error.message);
    }
    refreshGoogle();
  }

  const isWhatsApp = tab === 'whatsapp';
  const isGoogleWeb = tab === 'google';
  // WhatsApp and Google Web fill the whole area below the tab row; the other
  // tabs fill it too and scroll inside it when their content is longer.
  const isFullHeight = isWhatsApp || isGoogleWeb;

  const tabRow = (
    <div className="login-role-tabs fs-tabs" role="tablist" aria-label="Forms, sheets, Google and WhatsApp">
      {[
        ['forms', 'Google Forms'],
        ['sheets', 'Excel Sheets'],
        ['google', 'Google Web'],
        ['whatsapp', 'WhatsApp']
      ].map(([key, label]) => (
        <button
          key={key}
          type="button"
          role="tab"
          aria-selected={tab === key}
          className={`login-role-tab ${tab === key ? 'active' : ''}`}
          onClick={() => setTab(key)}
        >
          {label}
        </button>
      ))}
    </div>
  );

  return (
    <div className="registry-layout fs-root" hidden={hidden}>
      <div className="page-card fs-topbar">
        {tabRow}
        <div className="fs-topbar-actions">
          {google.connected ? (
            <button type="button" className="ghost-btn" onClick={handleDisconnect}>
              Disconnect Google
            </button>
          ) : isConnecting ? (
            <button type="button" className="ghost-btn" onClick={handleCancelConnect}>
              Cancel Sign-in
            </button>
          ) : (
            <button type="button" className="secondary-btn" onClick={handleConnect} disabled={!google.configured}>
              Connect Google
            </button>
          )}
        </div>
      </div>

      {!google.configured ? (
        <div className="inline-message">
          Google is not set up yet. Add the client ID and secret in config/application.properties and restart the ERP to create Google Forms.
          Excel sheets work without it.
        </div>
      ) : null}

      {message ? <div className="inline-message">{message}</div> : null}

      <div className={`fs-body ${isFullHeight ? '' : 'fs-body-scroll'}`}>
        {/* Kept mounted so the WhatsApp and Google sessions are not reloaded when switching tabs. */}
        <div className="fs-hide" hidden={!isWhatsApp}>
          <WhatsAppTab active={isWhatsApp} pendingTarget={waTarget} />
        </div>

        <div className="fs-hide" hidden={!isGoogleWeb}>
          <GoogleTab active={isGoogleWeb} />
        </div>

        {isFullHeight ? null : (
          <>
            <WorkingClassBar />

            {!classReady ? (
              <div className="page-card">
                <div className="empty-state">
                  <div>
                    <h3>Choose a class</h3>
                    <p>Pick batch, year and section in the bar above to see its forms and sheets.</p>
                  </div>
                </div>
              </div>
            ) : tab === 'forms' ? (
              <FormsTab
                classFilters={classFilters}
                googleConnected={google.connected}
                onMessage={setMessage}
                onOpenWhatsApp={openInWhatsApp}
              />
            ) : (
              <SheetsTab
                classFilters={classFilters}
                googleConnected={google.connected}
                onMessage={setMessage}
              />
            )}
          </>
        )}
      </div>
    </div>
  );
}
