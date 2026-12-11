import React from 'react';

// A compact progress bar with its numbers. Each segment is a share of `total`.
// segments: [{ label, value, tone: 'good' | 'bad' | 'info' | 'neutral' }]
function percent(part, total) {
  if (!total) return 0;
  return Math.round((part / total) * 1000) / 10;
}

export default function StatBar({ title, total, segments, note }) {
  return (
    <div className="statbar">
      <div className="statbar-head">
        <span className="statbar-title">{title}</span>
        <span className="statbar-total">{total} total</span>
      </div>

      <div className="statbar-track" role="img" aria-label={segments.map((s) => `${s.label} ${s.value}`).join(', ')}>
        {segments.map((segment) => (
          <div
            key={segment.label}
            className={`statbar-seg ${segment.tone}`}
            style={{ width: `${percent(segment.value, total)}%` }}
            title={`${segment.label}: ${segment.value}`}
          />
        ))}
      </div>

      <div className="statbar-legend">
        {segments.map((segment) => (
          <span key={segment.label}>
            <i className={`statbar-dot ${segment.tone}`} />
            {segment.label} <b>{segment.value}</b>
            <em>{percent(segment.value, total)}%</em>
          </span>
        ))}
        {note ? <span className="statbar-note">{note}</span> : null}
      </div>
    </div>
  );
}
