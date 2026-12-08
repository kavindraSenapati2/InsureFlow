import { useState, FormEvent } from 'react';
import { claimsApi, notificationsApi } from '../api';
import type { Claim, NotificationItem, Policy, UserSummary } from '../types';

interface ClaimsViewProps {
  token: string;
  user: UserSummary;
  policies: Policy[];
  claims: Claim[];
  notifications: NotificationItem[];
  onRefresh: () => Promise<void>;
}

export function ClaimsView({
  token,
  user,
  policies,
  claims,
  notifications,
  onRefresh
}: ClaimsViewProps) {
  const activePolicies = policies.filter((p) => p.status === 'ACTIVE');
  const [selectedPolicyId, setSelectedPolicyId] = useState<string>(
    activePolicies[0] ? String(activePolicies[0].id) : ''
  );
  const [incidentDate, setIncidentDate] = useState(new Date().toISOString().slice(0, 10));
  const [claimAmount, setClaimAmount] = useState('1500');
  const [description, setDescription] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [statusMessage, setStatusMessage] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const canFileClaim = user.role !== 'ADJUSTER';
  const resolvedPolicyId = activePolicies.some((p) => String(p.id) === selectedPolicyId)
    ? selectedPolicyId
    : activePolicies[0]
      ? String(activePolicies[0].id)
      : '';

  async function handleFileClaim(e: FormEvent) {
    e.preventDefault();
    if (!resolvedPolicyId) {
      setError('Select an active policy before submitting a claim.');
      return;
    }
    setError(null);
    setStatusMessage(null);
    setBusy(true);
    try {
      const created = await claimsApi.submit(token, {
        policyId: Number(resolvedPolicyId),
        incidentDate,
        claimAmount: Number(claimAmount),
        description
      });
      setDescription('');
      setStatusMessage(`Claim ${created.claimNumber} filed (${created.verificationNote}).`);
      await onRefresh();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to submit claim');
    } finally {
      setBusy(false);
    }
  }

  async function handleMarkRead(id: number) {
    try {
      await notificationsApi.markRead(token, id);
      await onRefresh();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to update notification');
    }
  }

  return (
    <div className="grid-2">
      <div>
        {canFileClaim && (
          <div className="card" style={{ marginBottom: '1.25rem' }}>
            <h2>File a Claim</h2>
            {error && <div className="alert-error" role="alert">{error}</div>}
            {statusMessage && <div className="alert-info">{statusMessage}</div>}
            <form className="form-grid" onSubmit={handleFileClaim}>
              <label>
                Active Policy
                <select
                  value={resolvedPolicyId}
                  onChange={(e) => setSelectedPolicyId(e.target.value)}
                  required
                >
                  {activePolicies.length === 0 && <option value="">No active policies</option>}
                  {activePolicies.map((p) => (
                    <option key={p.id} value={p.id}>
                      {p.policyNumber} ({p.policyType} · Max ${p.coverageAmount.toLocaleString()})
                    </option>
                  ))}
                </select>
              </label>

              <div className="form-row">
                <label>
                  Incident Date
                  <input
                    type="date"
                    value={incidentDate}
                    max={new Date().toISOString().slice(0, 10)}
                    onChange={(e) => setIncidentDate(e.target.value)}
                    required
                  />
                </label>
                <label>
                  Claim Amount ($)
                  <input
                    type="number"
                    min="1"
                    step="0.01"
                    value={claimAmount}
                    onChange={(e) => setClaimAmount(e.target.value)}
                    required
                  />
                </label>
              </div>

              <label>
                Incident Description
                <textarea
                  rows={3}
                  minLength={10}
                  value={description}
                  onChange={(e) => setDescription(e.target.value)}
                  placeholder="Describe what happened (minimum 10 characters)"
                  required
                />
              </label>

              <button type="submit" className="btn-primary" disabled={busy || activePolicies.length === 0}>
                {busy ? 'Submitting...' : 'Submit Claim'}
              </button>
            </form>
          </div>
        )}

        <div className="card">
          <div className="item-header">
            <h2>Notifications ({notifications.length})</h2>
          </div>
          {notifications.length === 0 ? (
            <p className="meta-line">No notifications delivered yet.</p>
          ) : (
            <div className="list-stack">
              {notifications.map((n) => (
                <div key={n.id} className="item-box">
                  <div className="item-header">
                    <strong>{n.subject}</strong>
                    <span className={`badge ${n.read ? 'badge-active' : 'badge-warning'}`}>
                      {n.read ? 'READ' : n.deliveryStatus}
                    </span>
                  </div>
                  <div className="meta-line">{n.body}</div>
                  {!n.read && (user.role === 'ADMIN' || n.recipientUserId === user.id) && (
                    <div style={{ marginTop: '0.5rem' }}>
                      <button type="button" className="btn-secondary" onClick={() => handleMarkRead(n.id)}>
                        Mark Read
                      </button>
                    </div>
                  )}
                </div>
              ))}
            </div>
          )}
        </div>
      </div>

      <div className="card">
        <div className="item-header">
          <h2>Claim Tracker ({claims.length})</h2>
          <button type="button" className="btn-secondary" onClick={() => onRefresh()} disabled={busy}>
            Refresh
          </button>
        </div>
        {claims.length === 0 ? (
          <p className="meta-line">No claims filed yet.</p>
        ) : (
          <div className="list-stack">
            {claims.map((c) => (
              <div key={c.id} className="item-box">
                <div className="item-header">
                  <strong>{c.claimNumber} · ${c.claimAmount.toLocaleString()}</strong>
                  <div className="btn-row">
                    <span className={`badge badge-${c.status.toLowerCase()}`}>{c.status}</span>
                    <span className={`badge ${c.policyVerified ? 'badge-active' : 'badge-warning'}`}>
                      {c.policyVerified ? 'Policy Verified' : 'Fallback Pending'}
                    </span>
                  </div>
                </div>
                <div className="meta-line">
                  Policy: {c.policyNumber} · Incident: {c.incidentDate}
                </div>
                <p style={{ margin: '0.45rem 0' }}>{c.description}</p>
                {c.reviewNotes && (
                  <div className="meta-line"><strong>Adjuster Note:</strong> {c.reviewNotes}</div>
                )}
                {c.history && c.history.length > 0 && (
                  <ul className="history-list">
                    {c.history.map((h) => (
                      <li key={h.id}>
                        {h.fromStatus ? `${h.fromStatus} → ` : ''}{h.toStatus}
                        {h.notes ? ` (${h.notes})` : ''}
                      </li>
                    ))}
                  </ul>
                )}
              </div>
            ))}
          </div>
        )}
      </div>
    </div>
  );
}
