/** Builders for claim data. Every test builds its own claim, so tests never depend on each other. */

export interface NewClaim {
  amount: number;
  location: string;
  description: string;
}

export const usd = (amount: number): string =>
  new Intl.NumberFormat('en-US', { style: 'currency', currency: 'USD' }).format(amount);

// Amounts land in $5,000.10 - $8,999.98: high enough to avoid the app's own small seed data and
// wide enough that two tests are very unlikely to pick the same one.
const AMOUNT_RANGE = { minDollars: 5000, dollarSpread: 4000, minCents: 10, centSpread: 89 } as const;

/**
 * A claim amount unlikely to collide with any other row, so a test can find "its" claim in a
 * shared list by amount alone (the admin table does not show location or description).
 */
export function uniqueAmount(): number {
  const dollars = AMOUNT_RANGE.minDollars + Math.floor(Math.random() * AMOUNT_RANGE.dollarSpread);
  const cents = AMOUNT_RANGE.minCents + Math.floor(Math.random() * AMOUNT_RANGE.centSpread);
  return Number(`${dollars}.${cents}`);
}

/** Yesterday as YYYY-MM-DD (avoids the "date not in the future" boundary, see F-18). */
export function yesterday(): string {
  const date = new Date();
  date.setDate(date.getDate() - 1);
  return date.toISOString().split('T')[0];
}

export function buildClaim(overrides: Partial<NewClaim> = {}): NewClaim {
  return {
    amount: uniqueAmount(),
    location: `E2E Test Street ${Date.now()}`,
    description: 'Automated test claim: vehicle damaged in a parking lot collision.',
    ...overrides,
  };
}
