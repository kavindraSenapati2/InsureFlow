import { useState, FormEvent } from 'react';
import { policyApi } from '../api';
import type { Policy, PolicyType, PremiumQuote, RiskTier, UserSummary } from '../types';

interface PoliciesViewProps {
  token: string;
  user: UserSummary;
  policies: Policy[];
  onRefresh: () => Promise<void>;
}

export function PoliciesView({ token, user, policies, onRefresh }: PoliciesViewProps) {
  const [holderName, setHolderName] = useState(user.fullName);
  const [policyType, setPolicyType] = useState<PolicyType>('AUTO');
  const [coverageAmount, setCoverageAmount] = useState('50000');
  const [deductible, setDeductible] = useState('1000');
  const [holderAge, setHolderAge] = useState('32');
  const [riskTier, setRiskTier] = useState<RiskTier>('LOW');
  const [quote, setQuote] = useState<PremiumQuote | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const canOriginate = user.role !== 'ADJUSTER';

  async function handleQuote() {
    setError(null);
    setBusy(true);
    try {
      const q = await policyApi.calculatePremium(token, {
        policyType,
        coverageAmount: Number(coverageAmount),
        deductible: Number(deductible),
        holderAge: Number(holderAge),
        riskTier
      });
      setQuote(q);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to calculate premium');
    } finally {
      setBusy(false);
    }
  }

  async function handleCreate(e: FormEvent) {
    e.preventDefault();
    setError(null);
    setBusy(true);
    try {
      await policyApi.create(token, {
        holderName,
        policyType,
        coverageAmount: Number(coverageAmount),
        deductible: Number(deductible),
        holderAge: Number(holderAge),
        riskTier
      });
      setQuote(null);
      await onRefresh();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to create policy');
    } finally {
      setBusy(false);
    }
  }

  async function handleCancel(id: number) {
    setError(null);
    setBusy(true);
    try {
      await policyApi.cancel(token, id);
      await onRefresh();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to cancel policy');
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="grid-2">
      <div className="card">
        <div className="item-header">
          <h2>Policies ({policies.length})</h2>
          <button type="button" className="btn-secondary" onClick={() => onRefresh()} disabled={busy}>
            Refresh
          </button>
        </div>
        {error && <div className="alert-error" role="alert">{error}</div>}
        {policies.length === 0 ? (
          <p className="meta-line">No policies found.</p>
        ) : (
          <div className="list-stack">
            {policies.map((p) => (
              <div key={p.id} className="item-box">
                <div className="item-header">
                  <strong>{p.policyNumber} ({p.policyType})</strong>
                  <span className={`badge badge-${p.status.toLowerCase()}`}>{p.status}</span>
                </div>
                <div className="meta-line">
                  Holder: {p.holderName} · Coverage: ${p.coverageAmount.toLocaleString()} · Deductible: ${p.deductible.toLocaleString()}
                </div>
                <div className="meta-line">
                  Premium: ${p.annualPremium}/yr (${p.monthlyPremium}/mo) · Risk: {p.riskTier}
                </div>
                {p.status === 'ACTIVE' && (user.role === 'ADMIN' || p.customerId === user.id) && (
                  <div className="btn-row" style={{ marginTop: '0.6rem' }}>
                    <button
                      type="button"
                      className="btn-danger"
                      onClick={() => handleCancel(p.id)}
                      disabled={busy}
                    >
                      Cancel Policy
                    </button>
                  </div>
                )}
              </div>
            ))}
          </div>
        )}
      </div>

      {canOriginate && (
        <div className="card">
          <h2>Quote &amp; Create Policy</h2>
          <form className="form-grid" onSubmit={handleCreate}>
            <label>
              Holder Name
              <input value={holderName} onChange={(e) => setHolderName(e.target.value)} required />
            </label>
            <div className="form-row">
              <label>
                Policy Type
                <select value={policyType} onChange={(e) => setPolicyType(e.target.value as PolicyType)}>
                  <option value="AUTO">AUTO</option>
                  <option value="HOME">HOME</option>
                  <option value="HEALTH">HEALTH</option>
                  <option value="LIFE">LIFE</option>
                </select>
              </label>
              <label>
                Risk Tier
                <select value={riskTier} onChange={(e) => setRiskTier(e.target.value as RiskTier)}>
                  <option value="LOW">LOW</option>
                  <option value="MEDIUM">MEDIUM</option>
                  <option value="HIGH">HIGH</option>
                </select>
              </label>
            </div>
            <div className="form-row">
              <label>
                Coverage ($)
                <input
                  type="number"
                  min="1000"
                  step="500"
                  value={coverageAmount}
                  onChange={(e) => setCoverageAmount(e.target.value)}
                  required
                />
              </label>
              <label>
                Deductible ($)
                <input
                  type="number"
                  min="0"
                  step="100"
                  value={deductible}
                  onChange={(e) => setDeductible(e.target.value)}
                  required
                />
              </label>
              <label>
                Holder Age
                <input
                  type="number"
                  min="18"
                  max="100"
                  value={holderAge}
                  onChange={(e) => setHolderAge(e.target.value)}
                  required
                />
              </label>
            </div>

            {quote && (
              <div className="quote-box">
                <strong>Estimated Quote:</strong> ${quote.annualPremium}/year (${quote.monthlyPremium}/month)
                <div className="meta-line">
                  Base rate {(quote.baseRate * 100).toFixed(2)}% · Age x{quote.ageFactor} · Risk x{quote.riskMultiplier} · Deductible x{quote.deductibleFactor}
                </div>
              </div>
            )}

            <div className="btn-row">
              <button type="button" className="btn-secondary" onClick={handleQuote} disabled={busy}>
                Calculate Premium
              </button>
              <button type="submit" className="btn-primary" disabled={busy}>
                Issue Policy
              </button>
            </div>
          </form>
        </div>
      )}
    </div>
  );
}
