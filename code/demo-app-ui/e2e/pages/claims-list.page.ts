import type { Locator, Page } from '@playwright/test';
import { claimRow } from './claim-row';

/** "My Claims": the claimant's own list and the claim detail modal. */
export class ClaimsListPage {
  readonly heading: Locator;
  readonly detailModal: Locator;
  readonly closeDetailButton: Locator;

  constructor(private readonly page: Page) {
    this.heading = page.getByRole('heading', { name: 'My Claims' });
    this.detailModal = page.getByRole('dialog');
    this.closeDetailButton = this.detailModal.getByRole('button', { name: 'Close' });
  }

  row(amount: number): Locator {
    return claimRow(this.page, amount);
  }

  async openDetails(amount: number): Promise<void> {
    await this.row(amount).getByTestId('view-details-button').click();
  }
}
