import type { Page } from '@playwright/test';
import { AdminClaimsPage } from './admin-claims.page';
import { AdminDashboardPage } from './admin-dashboard.page';
import { AppHeader } from './app-header.page';
import { ClaimWizardPage } from './claim-wizard.page';
import { ClaimsListPage } from './claims-list.page';
import { LoginPage } from './login.page';
import { SignupPage } from './signup.page';

/** Every page object for one browser page. Tests receive it as the `app` fixture. */
export class App {
  readonly login: LoginPage;
  readonly signup: SignupPage;
  readonly header: AppHeader;
  readonly wizard: ClaimWizardPage;
  readonly claims: ClaimsListPage;
  readonly adminClaims: AdminClaimsPage;
  readonly dashboard: AdminDashboardPage;

  constructor(readonly page: Page) {
    this.login = new LoginPage(page);
    this.signup = new SignupPage(page);
    this.header = new AppHeader(page);
    this.wizard = new ClaimWizardPage(page);
    this.claims = new ClaimsListPage(page);
    this.adminClaims = new AdminClaimsPage(page);
    this.dashboard = new AdminDashboardPage(page);
  }
}
