/**
 * Named values shared by the E2E and API tests, so no spec contains an unexplained string or number.
 * One-off assertion messages (e.g. an error text under test) stay inline in the spec that checks them.
 */

/** Claim lifecycle states as the API spells them. */
export const CLAIM_STATUS = {
  SUBMITTED: 'SUBMITTED',
  UNDER_REVIEW: 'UNDER_REVIEW',
  APPROVED: 'APPROVED',
  REJECTED: 'REJECTED',
  CLOSED: 'CLOSED',
} as const;
export type ClaimStatus = (typeof CLAIM_STATUS)[keyof typeof CLAIM_STATUS];

/** The same states as the UI labels them. */
export const STATUS_LABEL: Record<ClaimStatus, string> = {
  SUBMITTED: 'Submitted',
  UNDER_REVIEW: 'Under Review',
  APPROVED: 'Approved',
  REJECTED: 'Rejected',
  CLOSED: 'Closed',
};

/** A syntactically valid claim id that no claim has. */
export const NIL_UUID = '00000000-0000-4000-8000-000000000000';

export const ROUTES = {
  login: '/login',
  signup: '/signup',
  claims: '/claims',
  newClaim: '/claims/new',
  adminDashboard: '/admin/dashboard',
  adminClaims: '/admin/claims',
} as const;

export const ENDPOINTS = {
  login: '/api/auth/login',
  logout: '/api/auth/logout',
  csrf: '/api/auth/csrf',
  claims: '/api/claims',
  claim: (claimId: string) => `/api/claims/${claimId}`,
  adminClaims: '/api/admin/claims',
  adminUsers: '/api/admin/users',
  adminStats: '/api/admin/dashboard/stats',
  adminClaimStatus: (claimId: string) => `/api/admin/claims/${claimId}/status`,
} as const;

/** Labels of the header navigation buttons. */
export const NAV_LABEL = {
  dashboard: 'Dashboard',
  adminClaims: 'Claims',
  users: 'Users',
  myClaims: 'My Claims',
  submitClaim: 'Submit Claim',
} as const;

/** Placeholder option of the admin status selector. */
export const STATUS_SELECT_PLACEHOLDER = 'Update Status';

/** Cookies that carry the session. */
export const SESSION_COOKIES = ['access_token', 'refresh_token'] as const;

/** Business limits the validation rules enforce (UI schema, API schema and domain). */
export const LIMITS = {
  minLocationLength: 5,
  minDescriptionLength: 10,
  maxDescriptionLength: 1000,
  maxClaimAmount: 1_000_000,
} as const;

/** The smallest input that passes step 1 of the claim wizard. */
export const MINIMAL_VALID_STEP1 = { location: '123 Main Street', amount: 100 } as const;

export const WRONG_PASSWORD = 'definitely-wrong-1A';
export const FUTURE_DATE = '2999-01-01';

/** How long a WebSocket push may take to reach an open page. */
export const LIVE_UPDATE_TIMEOUT_MS = 15_000;

/** An artificial delay used to make a slow response lose a race on purpose. */
export const SLOW_RESPONSE_MS = 3_000;
