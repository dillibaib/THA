import { test as base, expect, type APIRequestContext, type BrowserContext } from '@playwright/test';
import { App } from '../pages/app';
import { anonymous, loginApi, submitClaim, toApiFields } from './api';
import { buildClaim, type NewClaim } from './test-data';
import type { Role } from './users';

/** A claim that already exists in the system, owned by the seeded claimant. */
export interface ExistingClaim extends NewClaim {
  claimId: string;
}

interface Fixtures {
  /** Page objects for the test's own browser page (not logged in). */
  app: App;
  /** Opens another logged-in browser session, e.g. an admin next to a claimant. Closed automatically. */
  appAs: (role: Role) => Promise<App>;
  /** BFF clients, disposed automatically. The logged-in ones carry session cookies. */
  anonymousApi: APIRequestContext;
  claimantApi: APIRequestContext;
  adminApi: APIRequestContext;
  /** A claim created through the API as the claimant: arrange via the API, act via the UI. */
  claim: ExistingClaim;
}

export const test = base.extend<Fixtures>({
  app: async ({ page }, use) => {
    await use(new App(page));
  },

  appAs: async ({ browser }, use) => {
    const contexts: BrowserContext[] = [];
    await use(async (role) => {
      const context = await browser.newContext();
      contexts.push(context);
      const app = new App(await context.newPage());
      await app.login.loginAs(role);
      return app;
    });
    await Promise.all(contexts.map((context) => context.close()));
  },

  anonymousApi: async ({ playwright }, use) => {
    const api = await anonymous(playwright);
    await use(api);
    await api.dispose();
  },

  claimantApi: async ({ playwright }, use) => {
    const api = await loginApi(playwright, 'claimant');
    await use(api);
    await api.dispose();
  },

  adminApi: async ({ playwright }, use) => {
    const api = await loginApi(playwright, 'admin');
    await use(api);
    await api.dispose();
  },

  claim: async ({ claimantApi }, use) => {
    const claim = buildClaim();
    const created = await submitClaim(claimantApi, toApiFields(claim));
    await use({ ...claim, claimId: created.claimId });
  },
});

export { expect };
