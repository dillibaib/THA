import type { Locator, Page } from '@playwright/test';
import { ROUTES } from '../support/constants';

export class SignupPage {
  readonly password: Locator;
  readonly submit: Locator;

  constructor(private readonly page: Page) {
    this.password = page.getByLabel('Password', { exact: true });
    this.submit = page.getByRole('button', { name: /sign up/i });
  }

  async goto(): Promise<void> {
    await this.page.goto(ROUTES.signup);
  }
}
