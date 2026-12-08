import { useState } from 'react';
import { claimsApi } from '../api';
import type { Claim, ClaimStatus } from '../types';

interface AdjusterQueueViewProps {
  token: string;
  claims: Claim[];
  onRefresh: () => Promise<void>;
}

const FILTER_OPTIONS: Array<ClaimStatus | 'ALL'> = [
  'ALL',
  'SUBMITTED',
  'UNDER_REVIEW',
  'APPROVED',
  'REJECTED'
];

export function AdjusterQueueView({ token, claims, onRefresh }: AdjusterQueueViewProps) {
  const [statusFilter, setStatusFilter] = useState<ClaimStatus | 'ALL'>('ALL');
  const [notesById, setNotesById] = useState<Record<number, string>>({});
  const [error, setError] = useState<string | null>(null);
  const [busyId, setBusyId] = useState<number | null>(null);

  const visibleClaims = statusFilter === 'ALL'
    ? claims
    : claims.filter((c) => c.status === statusFilter);

  async function handleTransition(claimId: number, targetStatus: ClaimStatus) {
    setError(null);
    setBusyId(claimId);
    try {
      await claimsApi.updateStatus(token, claimId, {
        status: targetStatus,
        reviewNotes: notesById[claimId] ?? `Transitioned to ${targetStatus}`
      });
      await onRefresh();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Status update failed');
    } finally {
      setBusyId(null);
    }
  }

  return (
    <div className="card">
      <div className="item-header">
        <h2>Adjuster Review Queue ({visibleClaims.length})</h2>
        <div className="btn-row">
          {FILTER_OPTIONS.map((opt) => (
            <button
              key={opt}
              type="button"
              className={statusFilter === opt ? 'btn-primary' : 'btn-secondary'}
              onClick={() => setStatusFilter(opt)}
            >
              {opt}
            </button>
          ))}
        </div>
      </div>

      {error && <div className="alert-error" role="alert">{error}</div>}

      {visibleClaims.length === 0 ? (
        <p className="meta-line">No claims match the selected queue filter.</p>
      ) : (
        <div className="list-stack">
          {visibleClaims.map((c) => (
            <div key={c.id} className="item-box">
              <div className="item-header">
                <strong>
                  {c.claimNumber} · {c.policyNumber} · ${c.claimAmount.toLocaleString()}
                </strong>
                <div className="btn-row">
                  <span className={`badge badge-${c.status.toLowerCase()}`}>{c.status}</span>
                  <span className={`badge ${c.policyVerified ? 'badge-active' : 'badge-warning'}`}>
                    {c.policyVerified ? 'Verified' : 'Fallback Unverified'}
                  </span>
                </div>
              </div>

              <div className="meta-line">
                Customer: {c.customerEmail} · Incident Date: {c.incidentDate}
              </div>
              <p style={{ margin: '0.45rem 0' }}>{c.description}</p>

              {(c.status === 'SUBMITTED' || c.status === 'UNDER_REVIEW') && (
                <div className="form-grid" style={{ marginTop: '0.6rem' }}>
                  <input
                    type="text"
                    placeholder="Adjuster review notes..."
                    value={notesById[c.id] ?? ''}
                    onChange={(e) => setNotesById({ ...notesById, [c.id]: e.target.value })}
                  />
                  <div className="btn-row">
                    {c.status === 'SUBMITTED' && (
                      <button
                        type="button"
                        className="btn-primary"
                        disabled={busyId === c.id}
                        onClick={() => handleTransition(c.id, 'UNDER_REVIEW')}
                      >
                        Start Review
                      </button>
                    )}
                    {c.status === 'UNDER_REVIEW' && (
                      <>
                        <button
                          type="button"
                          className="btn-success"
                          disabled={busyId === c.id}
                          onClick={() => handleTransition(c.id, 'APPROVED')}
                        >
                          Approve Claim
                        </button>
                        <button
                          type="button"
                          className="btn-danger"
                          disabled={busyId === c.id}
                          onClick={() => handleTransition(c.id, 'REJECTED')}
                        >
                          Reject Claim
                        </button>
                      </>
                    )}
                  </div>
                </div>
              )}
            </div>
          ))}
        </div>
      )}
    </div>
  );
}
