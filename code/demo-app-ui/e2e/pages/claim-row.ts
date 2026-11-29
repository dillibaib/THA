import type { Locator, Page } from '@playwright/test';
import { usd } from '../support/test-data';

/**
 * A row in either claims table (claimant or admin), located by the unique amount it shows.
 * The tables show no other field that a test can know in advance.
 */
export function claimRow(page: Page, amount: number): Locator {
  return page.getByRole('row').filter({ hasText: usd(amount) });
}
