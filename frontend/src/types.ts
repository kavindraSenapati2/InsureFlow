export type Role = 'CUSTOMER' | 'ADJUSTER' | 'ADMIN';
export type PolicyType = 'AUTO' | 'HOME' | 'HEALTH' | 'LIFE';
export type RiskTier = 'LOW' | 'MEDIUM' | 'HIGH';
export type PolicyStatus = 'ACTIVE' | 'EXPIRED' | 'CANCELLED';
export type ClaimStatus = 'SUBMITTED' | 'UNDER_REVIEW' | 'APPROVED' | 'REJECTED';

export interface UserSummary {
  id: number;
  username: string;
  email: string;
  fullName: string;
  role: Role;
}

export interface AuthResponse {
  accessToken: string;
  tokenType: string;
  expiresInMs: number;
  user: UserSummary;
}

export interface PremiumQuote {
  annualPremium: number;
  monthlyPremium: number;
  baseRate: number;
  ageFactor: number;
  riskMultiplier: number;
  deductibleFactor: number;
}

export interface Policy {
  id: number;
  policyNumber: string;
  customerId: number;
  customerEmail: string;
  holderName: string;
  policyType: PolicyType;
  coverageAmount: number;
  deductible: number;
  holderAge: number;
  riskTier: RiskTier;
  annualPremium: number;
  monthlyPremium: number;
  status: PolicyStatus;
  startDate: string;
  endDate: string;
  createdAt: string;
}

export interface ClaimHistoryItem {
  id: number;
  fromStatus: ClaimStatus | null;
  toStatus: ClaimStatus;
  changedBy: number;
  notes: string | null;
  changedAt: string;
}

export interface Claim {
  id: number;
  claimNumber: string;
  policyId: number;
  policyNumber: string;
  customerId: number;
  customerEmail: string;
  incidentDate: string;
  claimAmount: number;
  description: string;
  status: ClaimStatus;
  policyVerified: boolean;
  verificationNote: string;
  reviewerId: number | null;
  reviewNotes: string | null;
  createdAt: string;
  updatedAt: string;
  history: ClaimHistoryItem[];
}

export interface NotificationItem {
  id: number;
  eventId: string;
  claimId: number;
  claimNumber: string;
  recipientUserId: number;
  recipientEmail: string;
  eventType: string;
  subject: string;
  body: string;
  deliveryStatus: string;
  read: boolean;
  correlationId: string | null;
  createdAt: string;
}
