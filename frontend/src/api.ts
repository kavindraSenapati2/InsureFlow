import type {
  AuthResponse,
  Claim,
  ClaimStatus,
  NotificationItem,
  Policy,
  PolicyType,
  PremiumQuote,
  RiskTier
} from './types';

const API_BASE = import.meta.env.VITE_API_BASE_URL ?? '';

function nextCorrelationId(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID();
  }
  return `ui-${Date.now()}-${Math.random().toString(16).slice(2)}`;
}

async function request<T>(path: string, options: RequestInit = {}, token?: string | null): Promise<T> {
  const headers = new Headers(options.headers);
  headers.set('X-Correlation-Id', nextCorrelationId());
  if (options.body && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json');
  }
  if (token) {
    headers.set('Authorization', `Bearer ${token}`);
  }

  const response = await fetch(`${API_BASE}${path}`, {
    ...options,
    headers
  });

  if (!response.ok) {
    let message = `Request failed (${response.status})`;
    try {
      const errBody = await response.json();
      if (errBody?.message) {
        message = errBody.message;
      }
      if (errBody?.validationErrors) {
        const details = Object.entries(errBody.validationErrors)
          .map(([field, msg]) => `${field}: ${msg}`)
          .join(', ');
        if (details) {
          message = `${message} (${details})`;
        }
      }
    } catch {
      // ignore non-JSON error body
    }
    throw new Error(message);
  }

  if (response.status === 204) {
    return undefined as T;
  }
  return response.json() as Promise<T>;
}

export const authApi = {
  login(usernameOrEmail: string, password: string): Promise<AuthResponse> {
    return request('/api/auth/login', {
      method: 'POST',
      body: JSON.stringify({ usernameOrEmail, password })
    });
  },
  register(payload: { username: string; email: string; fullName: string; password: string }): Promise<AuthResponse> {
    return request('/api/auth/register', {
      method: 'POST',
      body: JSON.stringify(payload)
    });
  }
};

export const policyApi = {
  list(token: string): Promise<Policy[]> {
    return request('/api/policies', {}, token);
  },
  calculatePremium(
    token: string,
    payload: {
      policyType: PolicyType;
      coverageAmount: number;
      deductible: number;
      holderAge: number;
      riskTier: RiskTier;
    }
  ): Promise<PremiumQuote> {
    return request('/api/policies/calculate-premium', {
      method: 'POST',
      body: JSON.stringify(payload)
    }, token);
  },
  create(
    token: string,
    payload: {
      holderName: string;
      policyType: PolicyType;
      coverageAmount: number;
      deductible: number;
      holderAge: number;
      riskTier: RiskTier;
    }
  ): Promise<Policy> {
    return request('/api/policies', {
      method: 'POST',
      body: JSON.stringify(payload)
    }, token);
  },
  cancel(token: string, id: number): Promise<Policy> {
    return request(`/api/policies/${id}/cancel`, { method: 'PATCH' }, token);
  }
};

export const claimsApi = {
  list(token: string, status?: ClaimStatus | 'ALL'): Promise<Claim[]> {
    const query = status && status !== 'ALL' ? `?status=${status}` : '';
    return request(`/api/claims${query}`, {}, token);
  },
  submit(
    token: string,
    payload: { policyId: number; incidentDate: string; claimAmount: number; description: string }
  ): Promise<Claim> {
    return request('/api/claims', {
      method: 'POST',
      body: JSON.stringify(payload)
    }, token);
  },
  updateStatus(
    token: string,
    id: number,
    payload: { status: ClaimStatus; reviewNotes: string }
  ): Promise<Claim> {
    return request(`/api/claims/${id}/status`, {
      method: 'PATCH',
      body: JSON.stringify(payload)
    }, token);
  }
};

export const notificationsApi = {
  list(token: string): Promise<NotificationItem[]> {
    return request('/api/notifications', {}, token);
  },
  markRead(token: string, id: number): Promise<NotificationItem> {
    return request(`/api/notifications/${id}/read`, { method: 'PATCH' }, token);
  }
};
