import { useState, FormEvent } from 'react';
import { authApi } from '../api';
import type { AuthResponse } from '../types';

interface LoginViewProps {
  onAuthenticated: (auth: AuthResponse) => void;
}

const DEMO_ACCOUNTS = [
  { label: 'Customer Demo', username: 'customer1', pass: 'Customer@123', role: 'CUSTOMER' },
  { label: 'Adjuster Demo', username: 'adjuster1', pass: 'Adjuster@123', role: 'ADJUSTER' },
  { label: 'Admin Demo', username: 'admin', pass: 'Admin@123', role: 'ADMIN' }
];

export function LoginView({ onAuthenticated }: LoginViewProps) {
  const [mode, setMode] = useState<'login' | 'register'>('login');
  const [usernameOrEmail, setUsernameOrEmail] = useState('');
  const [email, setEmail] = useState('');
  const [fullName, setFullName] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  async function handleSubmit(e: FormEvent) {
    e.preventDefault();
    setError(null);
    setSubmitting(true);
    try {
      const result =
        mode === 'login'
          ? await authApi.login(usernameOrEmail, password)
          : await authApi.register({ username: usernameOrEmail, email, fullName, password });
      onAuthenticated(result);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Authentication failed');
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <div className="login-shell">
      <div className="card">
        <div className="item-header">
          <h2>{mode === 'login' ? 'Sign in to InsureFlow' : 'Create Customer Account'}</h2>
          <span className="brand-pill">JWT RBAC</span>
        </div>

        {error && <div className="alert-error" role="alert">{error}</div>}

        <form className="form-grid" onSubmit={handleSubmit}>
          <label>
            {mode === 'login' ? 'Username or Email' : 'Username'}
            <input
              type="text"
              value={usernameOrEmail}
              onChange={(e) => setUsernameOrEmail(e.target.value)}
              placeholder="customer1"
              required
            />
          </label>

          {mode === 'register' && (
            <>
              <label>
                Email
                <input
                  type="email"
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                  placeholder="you@example.com"
                  required
                />
              </label>
              <label>
                Full Name
                <input
                  type="text"
                  value={fullName}
                  onChange={(e) => setFullName(e.target.value)}
                  placeholder="Jordan Lee"
                  required
                />
              </label>
            </>
          )}

          <label>
            Password
            <input
              type="password"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              placeholder="Enter password"
              required
            />
          </label>

          <div className="btn-row">
            <button type="submit" className="btn-primary" disabled={submitting}>
              {submitting ? 'Submitting...' : mode === 'login' ? 'Sign In' : 'Register'}
            </button>
            <button
              type="button"
              className="btn-secondary"
              onClick={() => {
                setMode(mode === 'login' ? 'register' : 'login');
                setError(null);
              }}
            >
              {mode === 'login' ? 'New customer? Register' : 'Back to Sign In'}
            </button>
          </div>
        </form>

        {mode === 'login' && (
          <div className="demo-box">
            <div className="meta-line" style={{ marginBottom: '0.5rem' }}>
              Local dev demo accounts (fill credentials):
            </div>
            <div className="btn-row">
              {DEMO_ACCOUNTS.map((acct) => (
                <button
                  key={acct.username}
                  type="button"
                  className="btn-secondary"
                  onClick={() => {
                    setUsernameOrEmail(acct.username);
                    setPassword(acct.pass);
                  }}
                >
                  {acct.label}
                </button>
              ))}
            </div>
          </div>
        )}
      </div>
    </div>
  );
}
