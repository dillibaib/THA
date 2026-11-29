import {
  CLAIM_STATUS,
  LIVE_UPDATE_TIMEOUT_MS,
  SLOW_RESPONSE_MS,
  STATUS_LABEL,
  STATUS_SELECT_PLACEHOLDER,
} from './support/constants';
import { expect, test } from './support/fixtures';
import { markKnownDefect } from './support/known-defects';
import { isUnfilteredAdminListResponse, isUnfilteredAdminListUrl } from './pages/admin-claims.page';
import type { App } from './pages/app';
import type { Page } from '@playwright/test';

/**
 * Let the page apply a just-received response: React commits it within a couple of frames. Without this,
 * "the row is hidden" could be asserted a moment before a stale response is applied, and pass wrongly.
 */
async function settleRendering(page: Page): Promise<void> {
  await page.evaluate(
    () => new Promise<void>((resolve) => requestAnimationFrame(() => requestAnimationFrame(() => resolve()))),
  );
}

/** Log in as admin and open the claims list. Call it after the `claim` fixture so the claim is listed. */
async function openAdminClaims(app: App): Promise<void> {
  await app.login.loginAs('admin');
  await app.adminClaims.open();
}

test.describe('Admin: dashboard', () => {
  test('the dashboard shows the headline totals', async ({ app }) => {
    await app.login.loginAs('admin');
    await expect(app.dashboard.heading).toBeVisible();
    await expect(app.dashboard.totalClaimsCard).toBeVisible();
    await expect(app.dashboard.totalUsersCard).toBeVisible();
  });
});

test.describe('Admin: claims list', () => {
  test('an admin sees a claim a claimant just submitted', async ({ app, claim }) => {
    await openAdminClaims(app);

    await expect(app.adminClaims.row(claim.amount)).toBeVisible();
    await expect(app.adminClaims.row(claim.amount)).toContainText(STATUS_LABEL.SUBMITTED);
  });

  test('a Submitted claim offers only Under Review and Rejected', async ({ app, claim }) => {
    await openAdminClaims(app);

    // toHaveText on a locator waits for the row to render; reading the texts directly would not.
    await expect(app.adminClaims.row(claim.amount)).toBeVisible();
    await expect(app.adminClaims.statusOptions(claim.amount)).toHaveText([
      STATUS_SELECT_PLACEHOLDER,
      STATUS_LABEL.UNDER_REVIEW,
      STATUS_LABEL.REJECTED,
    ]);
  });

  test('filtering by a status the claim does not have hides it', async ({ app, claim }) => {
    await openAdminClaims(app);

    await app.adminClaims.filterByStatus(CLAIM_STATUS.APPROVED);
    await expect(app.adminClaims.row(claim.amount)).toHaveCount(0);
  });

  test('filtering by the claim\'s own status shows it', async ({ app, claim }) => {
    await openAdminClaims(app);

    await app.adminClaims.filterByStatus(CLAIM_STATUS.SUBMITTED);
    await expect(app.adminClaims.row(claim.amount)).toBeVisible();
  });
});

test.describe('Admin: list refresh race (F-23)', () => {
  // F-23: the claims store applies whichever list response arrives LAST, with no check that it belongs
  // to the latest request. If the initial unfiltered load is slower than a filter request, it overwrites
  // the filtered result. Here the initial load is delayed on purpose so the race is deterministic.
  // Expected to fail until the store ignores stale responses; then remove markKnownDefect().
  test('a slow initial load does not overwrite a newer filter result', async ({ app, claim }) => {
    test.info().annotations.push({ type: 'finding', description: 'F-23: stale list response overwrites a newer one' });
    markKnownDefect('F-23: the store applies the last response to arrive, not the response to the latest request');

    await app.page.route(isUnfilteredAdminListUrl, async (route) => {
      await new Promise((resolve) => setTimeout(resolve, SLOW_RESPONSE_MS));
      await route.continue();
    });
    const staleResponse = app.page.waitForResponse(isUnfilteredAdminListResponse);

    await app.login.loginAs('admin');
    await app.header.openAdminClaims(); // not adminClaims.open(): that waits for the initial list
    await expect(app.adminClaims.heading).toBeVisible();

    await app.adminClaims.filterByStatus(CLAIM_STATUS.APPROVED); // answered long before the delayed load
    await staleResponse; // the old, unfiltered list has now arrived
    await settleRendering(app.page);

    // The filter still says "Approved", so the Submitted claim must stay hidden.
    await expect(app.adminClaims.row(claim.amount)).toHaveCount(0);
  });
});

test.describe('Admin: changing a claim status', () => {
  test('an admin moves a claim Submitted, Under Review, Approved, Closed', async ({ app, claim }) => {
    await openAdminClaims(app);

    for (const status of [CLAIM_STATUS.UNDER_REVIEW, CLAIM_STATUS.APPROVED, CLAIM_STATUS.CLOSED]) {
      await app.adminClaims.changeStatus(claim.amount, status);
      await expect(app.adminClaims.row(claim.amount)).toContainText(STATUS_LABEL[status]);
    }

    // CLOSED is terminal: no selector, just the "no transitions" marker.
    await expect(app.adminClaims.statusSelect(claim.amount)).toHaveCount(0);
    await expect(app.adminClaims.noTransitionsMarker(claim.amount)).toBeVisible();
  });

  test('cancelling the confirmation leaves the status unchanged', async ({ app, claim }) => {
    await openAdminClaims(app);

    await app.adminClaims.chooseStatus(claim.amount, CLAIM_STATUS.REJECTED);
    await expect(app.adminClaims.confirmDialog).toContainText(`Change status to ${STATUS_LABEL.REJECTED}?`);
    await app.adminClaims.confirmDialog.getByRole('button', { name: 'Cancel' }).click();

    await expect(app.adminClaims.confirmDialog).toBeHidden();
    await expect(app.adminClaims.row(claim.amount)).toContainText(STATUS_LABEL.SUBMITTED);
  });

  test('Escape dismisses the confirmation without changing anything', async ({ app, claim }) => {
    await openAdminClaims(app);

    await app.adminClaims.chooseStatus(claim.amount, CLAIM_STATUS.UNDER_REVIEW);
    await expect(app.adminClaims.confirmDialog).toBeVisible();
    await app.page.keyboard.press('Escape');

    await expect(app.adminClaims.confirmDialog).toBeHidden();
    await expect(app.adminClaims.row(claim.amount)).toContainText(STATUS_LABEL.SUBMITTED);
  });

  test('a status change persists after a page reload', async ({ app, claim }) => {
    await openAdminClaims(app);
    await app.adminClaims.changeStatus(claim.amount, CLAIM_STATUS.REJECTED);

    await app.page.reload();
    await expect(app.adminClaims.row(claim.amount)).toContainText(STATUS_LABEL.REJECTED);
  });
});

test.describe('Cross-role flow', () => {
  test('a claimant sees the status the admin set', async ({ claim, appAs }) => {
    const admin = await appAs('admin');
    await admin.adminClaims.open();
    await admin.adminClaims.changeStatus(claim.amount, CLAIM_STATUS.UNDER_REVIEW);

    const claimant = await appAs('claimant');
    await expect(claimant.claims.row(claim.amount)).toContainText(STATUS_LABEL.UNDER_REVIEW);
  });

  // Targets finding F-7 (event contract mismatch). If the claimant's open page does NOT update
  // without a reload, this test fails and that failure is the evidence. If it passes, F-7 does not
  // affect the live path in this deployment.
  test('a claimant sees the status change live, without reloading (F-7)', async ({ claim, appAs }) => {
    test.info().annotations.push({ type: 'finding', description: 'F-7: Kafka event routing on userId vs changedBy' });

    const claimant = await appAs('claimant');
    await expect(claimant.claims.row(claim.amount)).toContainText(STATUS_LABEL.SUBMITTED);

    const admin = await appAs('admin');
    await admin.adminClaims.open();
    await admin.adminClaims.changeStatus(claim.amount, CLAIM_STATUS.UNDER_REVIEW);

    // No reload on the claimant page: the WebSocket push must update the row.
    await expect(claimant.claims.row(claim.amount)).toContainText(STATUS_LABEL.UNDER_REVIEW, {
      timeout: LIVE_UPDATE_TIMEOUT_MS,
    });
  });
});
