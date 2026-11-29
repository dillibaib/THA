import { expect, type Locator, type Page } from '@playwright/test';
import { ROUTES } from '../support/constants';
import { USERS, type Role } from '../support/users';

export class LoginPage {
  readonly heading: Locator;
  readonly email: Locator;
  readonly password: Locator;
  readonly submit: Locator;
  readonly signUpLink: Locator;
  readonly showPasswordButton: Locator;
  readonly hidePasswordButton: Locator;

  constructor(private readonly page: Page) {
    this.heading = page.getByRole('heading', { name: 'Log In' });
    this.email = page.getByLabel('Email');
    // exact: the "Show password" toggle also contains the word "password".
    this.password = page.getByLabel('Password', { exact: true });
    this.submit = page.getByRole('button', { name: 'Log In' });
    this.signUpLink = page.getByRole('link', { name: 'Sign up' });
    this.showPasswordButton = page.getByRole('button', { name: 'Show password' });
    this.hidePasswordButton = page.getByRole('button', { name: 'Hide password' });
  }

  async goto(): Promise<void> {
    await this.page.goto(ROUTES.login);
  }

  /** Fill the form and submit it. Omit the password to leave that field empty. */
  async submitCredentials(email: string, password?: string): Promise<void> {
    await this.email.fill(email);
    if (password !== undefined) await this.password.fill(password);
    await this.submit.click();
  }

  /** Log in through the real form and wait for the role's landing page. */
  async loginAs(role: Role): Promise<void> {
    const { email, password, landing } = USERS[role];
    await this.goto();
    await this.submitCredentials(email, password);
    await expect(this.page).toHaveURL(landing);
  }

  errorAlert(text: string): Locator {
    return this.page.getByRole('alert').filter({ hasText: text });
  }
}
