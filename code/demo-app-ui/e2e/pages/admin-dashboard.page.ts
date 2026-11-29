import type { Locator, Page } from '@playwright/test';

export class AdminDashboardPage {
  readonly heading: Locator;
  readonly totalClaimsCard: Locator;
  readonly totalUsersCard: Locator;

  constructor(page: Page) {
    this.heading = page.getByRole('heading', { name: 'Admin Dashboard' });
    this.totalClaimsCard = page.getByText('Total Claims');
    this.totalUsersCard = page.getByText('Total Users');
  }
}
