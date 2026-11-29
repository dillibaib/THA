import { expect, type Page } from '@playwright/test';

export const USERS = {
  admin: { email: 'admin@demo.com', password: 'Admin123!', landing: /\/admin\/dashboard/ },
  claimant: { email: 'claimant@demo.com', password: 'Claimant123!', landing: /\/claims$/ },
} as const;

export type Role = keyof typeof USERS;

/** Log in through the real login form and wait for the role's landing page. */
export async function loginAs(page: Page, role: Role): Promise<void> {
  const user = USERS[role];
  await page.goto('/login');
  await page.getByLabel('Email').fill(user.email);
  await page.getByLabel('Password', { exact: true }).fill(user.password);
  await page.getByRole('button', { name: 'Log In' }).click();
  await expect(page).toHaveURL(user.landing);
}

export const usd = (amount: number): string =>
  new Intl.NumberFormat('en-US', { style: 'currency', currency: 'USD' }).format(amount);

/**
 * A claim amount unlikely to collide with any other row, so a test can find "its" claim in a
 * shared list by amount alone (the admin table does not show location or description).
 */
export function uniqueAmount(): number {
  const dollars = 5000 + Math.floor(Math.random() * 4000);
  const cents = 10 + Math.floor(Math.random() * 89);
  return Number(`${dollars}.${cents}`);
}

/** Yesterday as YYYY-MM-DD (avoids the "date not in the future" boundary, see F-18). */
export function yesterday(): string {
  const d = new Date();
  d.setDate(d.getDate() - 1);
  return d.toISOString().split('T')[0];
}

export interface NewClaim {
  amount: number;
  location: string;
  description: string;
}

export function buildClaim(overrides: Partial<NewClaim> = {}): NewClaim {
  return {
    amount: uniqueAmount(),
    location: `E2E Test Street ${Date.now()}`,
    description: 'Automated E2E claim: vehicle damaged in a parking lot collision.',
    ...overrides,
  };
}

/** Drive the 3-step claim wizard from /claims/new through to a successful submit. */
export async function submitClaimViaWizard(page: Page, claim: NewClaim): Promise<void> {
  await page.getByRole('button', { name: 'Submit Claim', exact: true }).click();
  await expect(page).toHaveURL(/\/claims\/new/);

  await page.getByLabel(/When did the incident occur/).fill(yesterday());
  await page.getByLabel(/Where did the incident occur/).fill(claim.location);
  await page.getByLabel(/Claim Amount/).fill(String(claim.amount));
  await page.getByRole('button', { name: 'Next', exact: true }).click();

  await page.getByLabel(/Describe what happened/).fill(claim.description);
  await page.getByRole('button', { name: 'Next', exact: true }).click();

  await expect(page.getByTestId('wizard-step-3')).toBeVisible();
  await page.getByTestId('wizard-step-3').getByRole('button', { name: 'Submit Claim' }).click();
  await expect(page.getByText(/Claim submitted successfully/)).toBeVisible();
  await expect(page).toHaveURL(/\/claims$/);
}

/** A row in either claims table, located by the (unique) amount it shows. */
export function claimRow(page: Page, amount: number) {
  return page.getByRole('row').filter({ hasText: usd(amount) });
}
