import { useCallback, useEffect, useState } from 'react';
import { claimsApi, notificationsApi, policyApi } from './api';
import { AdjusterQueueView } from './components/AdjusterQueueView';
import { ClaimsView } from './components/ClaimsView';
import { LoginView } from './components/LoginView';
import { PoliciesView } from './components/PoliciesView';
import type { AuthResponse, Claim, NotificationItem, Policy } from './types';

type Tab = 'policies' | 'claims' | 'adjuster';

const SESSION_KEY = 'insureflow_auth';

function loadSavedAuth(): AuthResponse | null {
  try {
    const raw = sessionStorage.getItem(SESSION_KEY);
    return raw ? (JSON.parse(raw) as AuthResponse) : null;
  } catch {
    return null;
  }
}

export function App() {
  const [auth, setAuth] = useState<AuthResponse | null>(() => loadSavedAuth());
  const [activeTab, setActiveTab] = useState<Tab>('policies');
  const [policies, setPolicies] = useState<Policy[]>([]);
  const [claims, setClaims] = useState<Claim[]>([]);
  const [notifications, setNotifications] = useState<NotificationItem[]>([]);
  const [loadError, setLoadError] = useState<string | null>(null);

  const isStaff = auth?.user.role === 'ADJUSTER' || auth?.user.role === 'ADMIN';

  const refreshData = useCallback(async () => {
    if (!auth) {
      return;
    }
    setLoadError(null);
    const results = await Promise.allSettled([
      policyApi.list(auth.accessToken),
      claimsApi.list(auth.accessToken),
      notificationsApi.list(auth.accessToken)
    ]);

    const errors: string[] = [];
    if (results[0].status === 'fulfilled') {
      setPolicies(results[0].value);
    } else {
      errors.push(`Policy Service: ${results[0].reason?.message ?? 'unavailable'}`);
    }
    if (results[1].status === 'fulfilled') {
      setClaims(results[1].value);
    } else {
      errors.push(`Claims Service: ${results[1].reason?.message ?? 'unavailable'}`);
    }
    if (results[2].status === 'fulfilled') {
      setNotifications(results[2].value);
    } else {
      errors.push(`Notification Service: ${results[2].reason?.message ?? 'unavailable'}`);
    }

    if (errors.length > 0) {
      setLoadError(errors.join(' | '));
    }
  }, [auth]);

  useEffect(() => {
    if (auth) {
      void refreshData();
    }
  }, [auth, refreshData]);

  function handleAuthenticated(nextAuth: AuthResponse) {
    sessionStorage.setItem(SESSION_KEY, JSON.stringify(nextAuth));
    setAuth(nextAuth);
    setActiveTab(nextAuth.user.role === 'ADJUSTER' ? 'adjuster' : 'policies');
  }

  function handleLogout() {
    sessionStorage.removeItem(SESSION_KEY);
    setAuth(null);
    setPolicies([]);
    setClaims([]);
    setNotifications([]);
    setLoadError(null);
  }

  if (!auth) {
    return <LoginView onAuthenticated={handleAuthenticated} />;
  }

  return (
    <div>
      <header className="topbar">
        <div className="brand">
          <span>InsureFlow</span>
          <span className="brand-pill">Claims Platform</span>
        </div>

        <nav className="nav-tabs" aria-label="Primary Navigation">
          <button
            type="button"
            className={`nav-tab ${activeTab === 'policies' ? 'active' : ''}`}
            onClick={() => setActiveTab('policies')}
          >
            Policies
          </button>
          <button
            type="button"
            className={`nav-tab ${activeTab === 'claims' ? 'active' : ''}`}
            onClick={() => setActiveTab('claims')}
          >
            Claims &amp; Alerts
          </button>
          {isStaff && (
            <button
              type="button"
              className={`nav-tab ${activeTab === 'adjuster' ? 'active' : ''}`}
              onClick={() => setActiveTab('adjuster')}
            >
              Adjuster Queue
            </button>
          )}
        </nav>

        <div className="user-area">
          <span>{auth.user.fullName}</span>
          <span className="brand-pill">{auth.user.role}</span>
          <button type="button" className="btn-secondary" onClick={handleLogout}>
            Sign Out
          </button>
        </div>
      </header>

      <main className="container">
        {loadError && <div className="alert-error" role="alert">{loadError}</div>}

        {activeTab === 'policies' && (
          <PoliciesView
            token={auth.accessToken}
            user={auth.user}
            policies={policies}
            onRefresh={refreshData}
          />
        )}

        {activeTab === 'claims' && (
          <ClaimsView
            token={auth.accessToken}
            user={auth.user}
            policies={policies}
            claims={claims}
            notifications={notifications}
            onRefresh={refreshData}
          />
        )}

        {activeTab === 'adjuster' && isStaff && (
          <AdjusterQueueView
            token={auth.accessToken}
            claims={claims}
            onRefresh={refreshData}
          />
        )}
      </main>
    </div>
  );
}

export default App;
