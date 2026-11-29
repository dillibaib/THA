import { expect, type Locator, type Page, type Response } from '@playwright/test';
import { ENDPOINTS, STATUS_LABEL, STATUS_SELECT_PLACEHOLDER, type ClaimStatus } from '../support/constants';
import { AppHeader } from './app-header.page';
import { claimRow } from './claim-row';

/** The admin list request the page makes on load: no status filter. */
export const isUnfilteredAdminListUrl = (url: URL): boolean =>
  url.pathname === ENDPOINTS.adminClaims && !url.searchParams.has('status');

export const isUnfilteredAdminListResponse = (response: Response): boolean =>
  response.request().method() === 'GET' && isUnfilteredAdminListUrl(new URL(response.url()));

/** "Claims Management": every claim, a status filter, and per-row status changes. */
export class AdminClaimsPage {
  readonly heading: Locator;
  readonly statusFilter: Locator;
  readonly confirmDialog: Locator;
  /** Rows that offer a status selector (an admin-only control). */
  readonly rowsWithStatusControl: Locator;
  private readonly header: AppHeader;

  constructor(private readonly page: Page) {
    this.header = new AppHeader(page);
    this.heading = page.getByRole('heading', { name: 'Claims Management' });
    this.statusFilter = page.getByLabel('Filter claims by status');
    this.confirmDialog = page.getByRole('dialog', { name: 'Confirm Status Change' });
    this.rowsWithStatusControl = page.getByRole('row').filter({ hasText: STATUS_SELECT_PLACEHOLDER });
  }

  /**
   * Open the page from the header navigation (the admin must already be logged in) and wait until the
   * initial list has loaded. Without that wait, a later filter request can race the initial one (F-23).
   */
  async open(): Promise<void> {
    const initialList = this.page.waitForResponse(isUnfilteredAdminListResponse);
    await this.header.openAdminClaims();
    await expect(this.page).toHaveURL(/\/admin\/claims/);
    await expect(this.heading).toBeVisible();
    await initialList;
  }

  row(amount: number): Locator {
    return claimRow(this.page, amount);
  }

  statusSelect(amount: number): Locator {
    return this.row(amount).getByRole('combobox');
  }

  /** The options of a row's status selector, including the placeholder. */
  statusOptions(amount: number): Locator {
    return this.statusSelect(amount).locator('option');
  }

  /** Shown instead of a selector when no transition is possible (CLOSED). */
  noTransitionsMarker(amount: number): Locator {
    return this.row(amount).getByLabel('No status transitions available');
  }

  /** Pick a status in the row's selector; this opens the confirmation dialog. */
  async chooseStatus(amount: number, status: ClaimStatus): Promise<void> {
    await this.statusSelect(amount).selectOption({ label: STATUS_LABEL[status] });
  }

  /** Choose a status, confirm, and wait for the success toast. */
  async changeStatus(amount: number, status: ClaimStatus): Promise<void> {
    await this.chooseStatus(amount, status);
    await this.confirmDialog.getByRole('button', { name: 'Confirm' }).click();
    await expect(this.page.getByText(`Claim status updated to ${STATUS_LABEL[status]}`)).toBeVisible();
  }

  /** Filter by status and wait for the list to be re-fetched (the filter is applied by the server). */
  async filterByStatus(status: ClaimStatus): Promise<void> {
    const refetched = this.page.waitForResponse(
      (response) => response.request().method() === 'GET' && response.url().includes(`status=${status}`),
    );
    await this.statusFilter.selectOption({ label: STATUS_LABEL[status] });
    await refetched;
  }
}
