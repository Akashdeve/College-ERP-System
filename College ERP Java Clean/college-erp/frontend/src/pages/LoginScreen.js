import React, { useState } from 'react';
import citWatermark from '../assets/cit-watermark.jpg';
import citLogo from '../assets/cit-logo.jpg';

// Only staff and HOD sign in. Students do not use the ERP.
const ROLES = [
  { key: 'staff', label: 'Staff', idLabel: 'Staff ID' },
  { key: 'hod', label: 'HOD', idLabel: 'Staff ID' }
];

// Returned by the database when this account has no PIN yet.
const PIN_SETUP_REQUIRED = 'PIN_SETUP_REQUIRED';
const SETUP_NOTICE = 'First time here? Confirm your date of birth and create a 4-digit PIN.';

// Keeps only digits and stops at 4 characters.
function digitsOnly(value) {
  return value.replace(/\D/g, '').slice(0, 4);
}

function PinInput({ label, value, onChange, autoFocus }) {
  return (
    <div className="field-group">
      <label>{label}</label>
      <input
        type="password"
        inputMode="numeric"
        autoComplete="off"
        maxLength={4}
        value={value}
        autoFocus={autoFocus}
        placeholder="4 digits"
        className="pin-input"
        onChange={(e) => onChange(digitsOnly(e.target.value))}
      />
    </div>
  );
}

export default function LoginScreen({ onLogin, settings }) {
  const [role, setRole] = useState('staff');
  const [identifier, setIdentifier] = useState('');
  const [pin, setPin] = useState('');
  const [needsSetup, setNeedsSetup] = useState(false);
  const [dob, setDob] = useState('');
  const [newPin, setNewPin] = useState('');
  const [confirmPin, setConfirmPin] = useState('');
  const [error, setError] = useState('');
  const [isSubmitting, setIsSubmitting] = useState(false);

  const activeRole = ROLES.find((item) => item.key === role) || ROLES[0];
  // Staff and HOD sign in with Staff ID and PIN.
  const usesPin = true;

  function resetForm(nextRole) {
    setRole(nextRole);
    setPin('');
    setNeedsSetup(false);
    setDob('');
    setNewPin('');
    setConfirmPin('');
    setError('');
  }

  async function handleSubmit(event) {
    event.preventDefault();
    setError('');

    if (!identifier.trim()) {
      setError(`Enter your ${activeRole.idLabel}.`);
      return;
    }

    if (usesPin && needsSetup) {
      if (!dob) {
        setError('Enter your date of birth to set up your PIN.');
        return;
      }
      if (!/^\d{4}$/.test(newPin)) {
        setError('Your PIN must be exactly 4 digits.');
        return;
      }
      if (newPin !== confirmPin) {
        setError('The two PINs do not match.');
        return;
      }
    } else if (usesPin && !/^\d{4}$/.test(pin)) {
      setError('Enter your 4-digit PIN.');
      return;
    }

    try {
      setIsSubmitting(true);
      const response = await window.erpAPI.login({
        role,
        identifier: identifier.trim(),
        pin: usesPin && !needsSetup ? pin : '',
        dob: usesPin ? dob : '',
        newPin: usesPin ? newPin : ''
      });

      if (response?.user) {
        onLogin(response.user);
      } else {
        setError('Login failed. Please try again.');
      }
    } catch (err) {
      const message = err?.message || '';
      if (message.includes(PIN_SETUP_REQUIRED)) {
        // First login for this account: ask for date of birth and a new PIN.
        setNeedsSetup(true);
        setPin('');
        setError(SETUP_NOTICE);
      } else {
        setError(message || 'Login failed. Please check your details and try again.');
      }
    } finally {
      setIsSubmitting(false);
    }
  }

  return (
    <div className="login-shell">
      <div className="watermark-layer" aria-hidden="true">
        <img src={settings?.background_data_url || citWatermark} alt="" className="watermark-image photo" />
      </div>

      <div className="login-card">
        <div className="login-brand">
          <img src={settings?.logo_data_url || citLogo} alt={settings?.college_name || "College logo"} className="login-logo" />
          <div>
            <h1>{settings?.department_code || "AI&DS"} Department ERP</h1>
            <p>{settings?.college_name || "College ERP System"}</p>
          </div>
        </div>

        <div className="login-role-tabs">
          {ROLES.map((item) => (
            <button
              key={item.key}
              type="button"
              className={`login-role-tab ${role === item.key ? 'active' : ''}`}
              onClick={() => resetForm(item.key)}
            >
              {item.label}
            </button>
          ))}
        </div>

        {error ? <div className={`inline-message ${error === SETUP_NOTICE ? '' : 'error'}`}>{error}</div> : null}

        <form className="registry-form" onSubmit={handleSubmit}>
          <div className="field-group">
            <label>{activeRole.idLabel}</label>
            <input
              type="text"
              value={identifier}
              onChange={(e) => setIdentifier(e.target.value)}
              placeholder={`Enter your ${activeRole.idLabel}`}
              autoComplete="off"
              disabled={needsSetup}
            />
          </div>

          {!usesPin ? null : needsSetup ? (
            <>
              <div className="field-group">
                <label>Date of Birth</label>
                <input type="date" value={dob} onChange={(e) => setDob(e.target.value)} />
              </div>
              <PinInput label="Create PIN" value={newPin} onChange={setNewPin} autoFocus />
              <PinInput label="Confirm PIN" value={confirmPin} onChange={setConfirmPin} />
            </>
          ) : (
            <PinInput label="PIN" value={pin} onChange={setPin} autoFocus />
          )}

          <div className="form-submit-row">
            {usesPin && needsSetup ? (
              <button type="button" className="ghost-btn" onClick={() => resetForm(role)} disabled={isSubmitting}>
                Back
              </button>
            ) : null}
            <button type="submit" className="primary-btn" disabled={isSubmitting}>
              {isSubmitting ? 'Signing in...' : usesPin && needsSetup ? 'Save PIN and Login' : 'Login'}
            </button>
          </div>
        </form>

        <p className="login-hint">
          {!usesPin
            ? 'Use your Register No to log in.'
            : needsSetup
            ? 'This is needed only once. Next time, use your ID and PIN.'
            : `Use your ${activeRole.idLabel.toLowerCase()} and the 4-digit PIN you created. Forgot it? Ask the HOD to reset it.`}
        </p>
      </div>
    </div>
  );
}
