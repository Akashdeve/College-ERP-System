import React, { createContext, useCallback, useContext, useState } from 'react';

// Asks the signed-in staff member for their PIN before a delete. The PIN is
// checked by the database, so a wrong guess counts toward the same lockout as login.
const PinContext = createContext(null);

function PinDialog({ message, identifier, onDone }) {
  const [pin, setPin] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  async function handleSubmit(event) {
    event.preventDefault();
    if (!/^\d{4}$/.test(pin)) {
      setError('Enter your 4-digit PIN.');
      return;
    }
    try {
      setBusy(true);
      await window.erpAPI.verifyPin({ identifier, pin });
      onDone(true);
    } catch (err) {
      setError(err?.message || 'PIN not accepted.');
      setPin('');
      setBusy(false);
    }
  }

  return (
    <div
      className="pin-overlay"
      onKeyDown={(event) => {
        if (event.key === 'Escape') onDone(false);
      }}
    >
      <form className="pin-dialog" role="dialog" aria-modal="true" aria-labelledby="pin-dialog-title" onSubmit={handleSubmit}>
        <h3 id="pin-dialog-title">Confirm with your PIN</h3>
        <p>{message}</p>

        <input
          type="password"
          inputMode="numeric"
          autoComplete="off"
          maxLength={4}
          className="pin-input"
          autoFocus
          value={pin}
          placeholder="4 digits"
          onChange={(event) => setPin(event.target.value.replace(/\D/g, '').slice(0, 4))}
        />

        {error ? <div className="inline-message">{error}</div> : null}

        <div className="pin-actions">
          <button type="button" className="ghost-btn" onClick={() => onDone(false)} disabled={busy}>
            Cancel
          </button>
          <button type="submit" className="danger-btn" disabled={busy}>
            {busy ? 'Checking...' : 'Confirm'}
          </button>
        </div>
      </form>
    </div>
  );
}

export function PinConfirmProvider({ identifier, children }) {
  const [request, setRequest] = useState(null);

  // Returns a promise that resolves true when the PIN is confirmed, false otherwise.
  const requestPin = useCallback(
    (message) =>
      new Promise((resolve) => {
        setRequest({ message, resolve });
      }),
    []
  );

  function finish(ok) {
    if (request) request.resolve(ok);
    setRequest(null);
  }

  return (
    <PinContext.Provider value={requestPin}>
      {children}
      {request ? <PinDialog message={request.message} identifier={identifier} onDone={finish} /> : null}
    </PinContext.Provider>
  );
}

export function usePinConfirm() {
  const requestPin = useContext(PinContext);
  if (!requestPin) throw new Error('usePinConfirm must be used inside PinConfirmProvider');
  return requestPin;
}
