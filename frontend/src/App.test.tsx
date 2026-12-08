import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { App } from './App';

function jsonResponse(data: unknown, status = 200) {
  return Promise.resolve(
    new Response(JSON.stringify(data), {
      status,
      headers: { 'Content-Type': 'application/json' }
    })
  );
}

describe('InsureFlow React UI', () => {
  beforeEach(() => {
    sessionStorage.clear();
    vi.restoreAllMocks();
  });

  it('logs in as customer, previews premium, and hides adjuster queue', async () => {
    const user = userEvent.setup();
    const fetchMock = vi.spyOn(globalThis, 'fetch').mockImplementation((input, init) => {
      const url = String(input);
      if (url.endsWith('/api/auth/login')) {
        return jsonResponse({
          accessToken: 'jwt-cust',
          tokenType: 'Bearer',
          expiresInMs: 3600000,
          user: { id: 3, username: 'customer1', email: 'c1@insureflow.io', fullName: 'Alex Rivera', role: 'CUSTOMER' }
        });
      }
      if (url.endsWith('/api/policies')) {
        return jsonResponse([
          {
            id: 1,
            policyNumber: 'POL-2026-AUTO01',
            customerId: 3,
            customerEmail: 'c1@insureflow.io',
            holderName: 'Alex Rivera',
            policyType: 'AUTO',
            coverageAmount: 50000,
            deductible: 1000,
            holderAge: 34,
            riskTier: 'LOW',
            annualPremium: 979.2,
            monthlyPremium: 81.6,
            status: 'ACTIVE',
            startDate: '2026-01-01',
            endDate: '2027-01-01',
            createdAt: '2026-01-01T00:00:00Z'
          }
        ]);
      }
      if (url.endsWith('/api/policies/calculate-premium')) {
        expect(init?.method).toBe('POST');
        return jsonResponse({
          annualPremium: 979.2,
          monthlyPremium: 81.6,
          baseRate: 0.024,
          ageFactor: 1.0,
          riskMultiplier: 0.85,
          deductibleFactor: 0.96
        });
      }
      if (url.endsWith('/api/claims')) {
        return jsonResponse([]);
      }
      if (url.endsWith('/api/notifications')) {
        return jsonResponse([]);
      }
      return jsonResponse({}, 404);
    });

    render(<App />);
    await user.click(screen.getByRole('button', { name: 'Customer Demo' }));
    await user.click(screen.getByRole('button', { name: 'Sign In' }));

    expect(await screen.findByText('POL-2026-AUTO01 (AUTO)')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Adjuster Queue' })).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Calculate Premium' }));
    expect(await screen.findByText(/Estimated Quote:/)).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalled();
  });

  it('logs in as adjuster and transitions a submitted claim to under review', async () => {
    const user = userEvent.setup();
    let claimStatus = 'SUBMITTED';

    vi.spyOn(globalThis, 'fetch').mockImplementation((input, init) => {
      const url = String(input);
      if (url.endsWith('/api/auth/login')) {
        return jsonResponse({
          accessToken: 'jwt-adj',
          tokenType: 'Bearer',
          expiresInMs: 3600000,
          user: { id: 2, username: 'adjuster1', email: 'adj@insureflow.io', fullName: 'Maya Patel', role: 'ADJUSTER' }
        });
      }
      if (url.endsWith('/api/policies')) {
        return jsonResponse([]);
      }
      if (url.endsWith('/api/notifications')) {
        return jsonResponse([]);
      }
      if (url.endsWith('/api/claims/10/status') && init?.method === 'PATCH') {
        claimStatus = 'UNDER_REVIEW';
        return jsonResponse({
          id: 10,
          claimNumber: 'CLM-2026-9999',
          policyId: 1,
          policyNumber: 'POL-2026-AUTO01',
          customerId: 3,
          customerEmail: 'c1@insureflow.io',
          incidentDate: '2026-11-20',
          claimAmount: 2400,
          description: 'Windshield replacement',
          status: claimStatus,
          policyVerified: true,
          verificationNote: 'VERIFIED',
          reviewerId: 2,
          reviewNotes: 'Started review',
          createdAt: '2026-11-21T00:00:00Z',
          updatedAt: '2026-11-21T01:00:00Z',
          history: []
        });
      }
      if (url.endsWith('/api/claims')) {
        return jsonResponse([
          {
            id: 10,
            claimNumber: 'CLM-2026-9999',
            policyId: 1,
            policyNumber: 'POL-2026-AUTO01',
            customerId: 3,
            customerEmail: 'c1@insureflow.io',
            incidentDate: '2026-11-20',
            claimAmount: 2400,
            description: 'Windshield replacement',
            status: claimStatus,
            policyVerified: true,
            verificationNote: 'VERIFIED',
            reviewerId: null,
            reviewNotes: null,
            createdAt: '2026-11-21T00:00:00Z',
            updatedAt: '2026-11-21T00:00:00Z',
            history: []
          }
        ]);
      }
      return jsonResponse({}, 404);
    });

    render(<App />);
    await user.click(screen.getByRole('button', { name: 'Adjuster Demo' }));
    await user.click(screen.getByRole('button', { name: 'Sign In' }));

    expect(await screen.findByText(/Adjuster Review Queue/)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Start Review' }));

    await waitFor(() => {
      expect(screen.getByRole('button', { name: 'Approve Claim' })).toBeInTheDocument();
    });
  });

  it('files a claim and marks a notification as read on Claims & Alerts tab', async () => {
    const user = userEvent.setup();
    let claimsList: unknown[] = [];
    let notifRead = false;

    vi.spyOn(globalThis, 'fetch').mockImplementation((input, init) => {
      const url = String(input);
      if (url.endsWith('/api/auth/login')) {
        return jsonResponse({
          accessToken: 'jwt-cust',
          tokenType: 'Bearer',
          expiresInMs: 3600000,
          user: { id: 3, username: 'customer1', email: 'c1@insureflow.io', fullName: 'Alex Rivera', role: 'CUSTOMER' }
        });
      }
      if (url.endsWith('/api/policies')) {
        return jsonResponse([
          {
            id: 1,
            policyNumber: 'POL-2026-AUTO01',
            customerId: 3,
            customerEmail: 'c1@insureflow.io',
            holderName: 'Alex Rivera',
            policyType: 'AUTO',
            coverageAmount: 50000,
            deductible: 1000,
            holderAge: 34,
            riskTier: 'LOW',
            annualPremium: 979.2,
            monthlyPremium: 81.6,
            status: 'ACTIVE',
            startDate: '2026-01-01',
            endDate: '2027-01-01',
            createdAt: '2026-01-01T00:00:00Z'
          }
        ]);
      }
      if (url.endsWith('/api/claims') && init?.method === 'POST') {
        const created = {
          id: 55,
          claimNumber: 'CLM-2026-0055',
          policyId: 1,
          policyNumber: 'POL-2026-AUTO01',
          customerId: 3,
          customerEmail: 'c1@insureflow.io',
          incidentDate: '2026-11-25',
          claimAmount: 1500,
          description: 'Rear fender dent in parking garage',
          status: 'SUBMITTED',
          policyVerified: true,
          verificationNote: 'VERIFIED',
          reviewerId: null,
          reviewNotes: null,
          createdAt: '2026-11-25T00:00:00Z',
          updatedAt: '2026-11-25T00:00:00Z',
          history: []
        };
        claimsList = [created];
        return jsonResponse(created, 201);
      }
      if (url.endsWith('/api/claims')) {
        return jsonResponse(claimsList);
      }
      if (url.endsWith('/api/notifications/7/read') && init?.method === 'PATCH') {
        notifRead = true;
        return jsonResponse({
          id: 7,
          eventId: 'evt-1',
          claimId: 55,
          claimNumber: 'CLM-2026-0055',
          recipientUserId: 3,
          recipientEmail: 'c1@insureflow.io',
          eventType: 'CLAIM_CREATED',
          subject: 'Claim CLM-2026-0055 Submitted',
          body: 'Your claim was received.',
          deliveryStatus: 'SENT_MOCK',
          read: true,
          correlationId: 'corr-1',
          createdAt: '2026-11-25T00:00:00Z'
        });
      }
      if (url.endsWith('/api/notifications')) {
        return jsonResponse([
          {
            id: 7,
            eventId: 'evt-1',
            claimId: 55,
            claimNumber: 'CLM-2026-0055',
            recipientUserId: 3,
            recipientEmail: 'c1@insureflow.io',
            eventType: 'CLAIM_CREATED',
            subject: 'Claim CLM-2026-0055 Submitted',
            body: 'Your claim was received.',
            deliveryStatus: 'SENT_MOCK',
            read: notifRead,
            correlationId: 'corr-1',
            createdAt: '2026-11-25T00:00:00Z'
          }
        ]);
      }
      return jsonResponse({}, 404);
    });

    render(<App />);
    await user.click(screen.getByRole('button', { name: 'Customer Demo' }));
    await user.click(screen.getByRole('button', { name: 'Sign In' }));

    await user.click(await screen.findByRole('button', { name: 'Claims & Alerts' }));
    await user.type(
      screen.getByPlaceholderText(/Describe what happened/),
      'Rear fender dent in parking garage'
    );
    await user.click(screen.getByRole('button', { name: 'Submit Claim' }));

    expect(await screen.findByText(/CLM-2026-0055 · \$1,500/)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Mark Read' }));
    expect(await screen.findByText('READ')).toBeInTheDocument();
  });
});
