import type { Locator, Page } from '@playwright/test';
import { NAV_LABEL } from '../support/constants';

/** The header shown on every authenticated page: navigation and logout. */
export class AppHeader {
  readonly logoutButton: Locator;

  constructor(private readonly page: Page) {
    this.logoutButton = page.getByRole('button', { name: 'Logout' });
  }

  /** A navigation button by its exact label ("Claims" must not match "My Claims"). */
  navButton(label: string): Locator {
    return this.page.getByRole('button', { name: label, exact: true });
  }

  async openNewClaim(): Promise<void> {
    await this.navButton(NAV_LABEL.submitClaim).click();
  }

  async openAdminClaims(): Promise<void> {
    await this.navButton(NAV_LABEL.adminClaims).click();
  }

  async logout(): Promise<void> {
    await this.logoutButton.click();
  }
}
