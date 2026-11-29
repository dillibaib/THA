import { expect, type APIRequestContext, type BrowserContext, type PlaywrightWorkerArgs } from '@playwright/test';
import { ENDPOINTS, SESSION_COOKIES, type ClaimStatus } from './constants';
import { buildClaim, yesterday, type NewClaim } from './test-data';
import { USERS, type Role } from './users';

type Playwright = PlaywrightWorkerArgs['playwright'];

/** The BFF, called directly (no UI, no browser). Override with API_URL. */
export const API_URL = process.env.API_URL ?? 'http://localhost:8090';

export interface ClaimDto {
  claimId: string;
  status: ClaimStatus;
  [key: string]: unknown;
}

/** An unauthenticated client (cookie jar only). Dispose it, or let the `anonymousApi` fixture do so. */
export async function anonymous(playwright: Playwright): Promise<APIRequestContext> {
  return playwright.request.newContext({ baseURL: API_URL });
}

/**
 * A fresh CSRF header for the next state-changing call. The BFF also sets the matching XSRF-TOKEN
 * cookie in the client's jar. Re-read before every call, as the UI does.
 */
export async function csrfHeaders(request: APIRequestContext): Promise<Record<string, string>> {
  const response = await request.get(ENDPOINTS.csrf);
  expect(response.status(), `GET ${ENDPOINTS.csrf}`).toBe(200);
  const { token, headerName } = (await response.json()) as { token: string; headerName?: string };
  return { [headerName ?? 'X-XSRF-TOKEN']: token };
}

/** Log in over the API; the session cookies land in the returned client's jar. */
export async function loginApi(playwright: Playwright, role: Role): Promise<APIRequestContext> {
  const request = await anonymous(playwright);
  const { email, password } = USERS[role];
  const response = await request.post(ENDPOINTS.login, { data: { email, password } });
  expect(response.status(), `login as ${role}`).toBe(200);
  return request;
}

/** The request body the API expects, for a claim built by `buildClaim`. */
export function toApiFields(claim: NewClaim) {
  return {
    incidentDate: yesterday(),
    incidentLocation: claim.location,
    description: claim.description,
    claimAmount: claim.amount,
  };
}

/** A valid submission body; pass overrides to break exactly one rule. */
export function validClaimPayload(overrides: Record<string, unknown> = {}) {
  return { ...toApiFields(buildClaim()), ...overrides };
}

export async function submitClaim(request: APIRequestContext, overrides: Record<string, unknown> = {}): Promise<ClaimDto> {
  const response = await request.post(ENDPOINTS.claims, {
    headers: await csrfHeaders(request),
    data: validClaimPayload(overrides),
  });
  expect(response.status(), `submit claim: ${await response.text()}`).toBe(201);
  return (await response.json()) as ClaimDto;
}

export async function patchStatus(request: APIRequestContext, claimId: string, newStatus: ClaimStatus) {
  return request.patch(ENDPOINTS.adminClaimStatus(claimId), {
    headers: await csrfHeaders(request),
    data: { newStatus },
  });
}

export async function fetchClaim(request: APIRequestContext, claimId: string): Promise<ClaimDto> {
  const response = await request.get(ENDPOINTS.claim(claimId));
  expect(response.status(), `GET ${ENDPOINTS.claim(claimId)}`).toBe(200);
  return (await response.json()) as ClaimDto;
}

export async function listAdminClaims(request: APIRequestContext, status?: ClaimStatus): Promise<ClaimDto[]> {
  const response = await request.get(ENDPOINTS.adminClaims, { params: status ? { status } : {} });
  expect(response.status(), `GET ${ENDPOINTS.adminClaims}`).toBe(200);
  return (await response.json()) as ClaimDto[];
}

/** Of the given cookie names, the ones that carry the session, sorted (a cookie jar has no stable order). */
export function sessionCookiesAmong(cookieNames: string[]): string[] {
  return cookieNames.filter((name) => (SESSION_COOKIES as readonly string[]).includes(name)).sort();
}

export async function apiCookieNames(request: APIRequestContext): Promise<string[]> {
  return (await request.storageState()).cookies.map((cookie) => cookie.name);
}

export async function browserCookieNames(context: BrowserContext): Promise<string[]> {
  return (await context.cookies()).map((cookie) => cookie.name);
}
