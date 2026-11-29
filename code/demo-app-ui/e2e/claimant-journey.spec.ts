import { LIMITS, MINIMAL_VALID_STEP1, ROUTES, STATUS_LABEL } from './support/constants';
import { expect, test } from './support/fixtures';
import { buildClaim, usd } from './support/test-data';

test.describe('Claimant: submitting a claim', () => {
  test.beforeEach(async ({ app }) => {
    await app.login.loginAs('claimant');
  });

  test('a claim submitted through the wizard is listed as Submitted', async ({ app }) => {
    const claim = buildClaim();
    await app.wizard.open();
    await app.wizard.completeClaim(claim);

    await expect(app.claims.row(claim.amount)).toBeVisible();
    await expect(app.claims.row(claim.amount)).toContainText(STATUS_LABEL.SUBMITTED);
  });

  test('the review step shows exactly what was entered', async ({ app }) => {
    const claim = buildClaim();
    await app.wizard.open();
    await app.wizard.completeStep1(claim);
    await app.wizard.completeStep2(claim.description);

    await expect(app.wizard.review).toContainText(claim.location);
    await expect(app.wizard.review).toContainText(claim.description);
    await expect(app.wizard.review).toContainText(usd(claim.amount));
  });

  test('Back keeps the values already entered', async ({ app }) => {
    const claim = buildClaim();
    await app.wizard.open();
    await app.wizard.completeStep1(claim);

    await app.wizard.back.click();
    await expect(app.wizard.incidentLocation).toHaveValue(claim.location);
  });

  test('the claim detail modal opens and closes', async ({ app }) => {
    const claim = buildClaim();
    await app.wizard.open();
    await app.wizard.completeClaim(claim);

    await app.claims.openDetails(claim.amount);
    await expect(app.claims.detailModal).toBeVisible();
    await expect(app.claims.detailModal).toContainText(claim.location);

    await app.claims.closeDetailButton.click();
    await expect(app.claims.detailModal).toBeHidden();
  });
});

test.describe('Claimant: wizard validation', () => {
  test.beforeEach(async ({ app }) => {
    await app.login.loginAs('claimant');
    await app.wizard.open();
  });

  test('step 1 Next is disabled until the form is valid', async ({ app }) => {
    await expect(app.wizard.next).toBeDisabled();

    const tooShortLocation = 'x'.repeat(LIMITS.minLocationLength - 1);
    await app.wizard.fillStep1({ ...MINIMAL_VALID_STEP1, location: tooShortLocation });
    await expect(app.wizard.next).toBeDisabled();

    await app.wizard.incidentLocation.fill(MINIMAL_VALID_STEP1.location);
    await expect(app.wizard.next).toBeEnabled();
  });

  test('step 1 rejects a claim amount of zero', async ({ app }) => {
    await app.wizard.fillStep1({ ...MINIMAL_VALID_STEP1, amount: 0 });
    await expect(app.wizard.next).toBeDisabled();
  });

  test('step 2 Next is disabled for a description under the minimum length', async ({ app }) => {
    await app.wizard.completeStep1(MINIMAL_VALID_STEP1);

    const tooShort = 'x'.repeat(LIMITS.minDescriptionLength - 1);
    await app.wizard.description.fill(tooShort);
    await expect(app.wizard.next).toBeDisabled();
    await expect(app.page.getByText(`${tooShort.length}/${LIMITS.maxDescriptionLength}`)).toBeVisible();

    await app.wizard.description.fill('x'.repeat(LIMITS.minDescriptionLength));
    await expect(app.wizard.next).toBeEnabled();
  });
});

test.describe('Claimant: cancelling the wizard', () => {
  test.beforeEach(async ({ app }) => {
    await app.login.loginAs('claimant');
    await app.wizard.open();
  });

  // The confirmation only appears once step 1 has been committed with "Next": the wizard store is
  // written only then, and Cancel checks the store. See the F-20 test below.
  test('cancelling after step 1 asks for confirmation and can be resumed', async ({ app }) => {
    await app.wizard.completeStep1(MINIMAL_VALID_STEP1);

    await app.wizard.cancel.click();
    await expect(app.wizard.cancelDialog).toBeVisible();

    await app.wizard.keepEditing.click();
    await expect(app.wizard.cancelDialog).toBeHidden();
    await expect(app.wizard.step2).toBeVisible();
  });

  test('confirming the cancel discards the draft and returns to My Claims', async ({ app }) => {
    await app.wizard.completeStep1(MINIMAL_VALID_STEP1);

    await app.wizard.cancel.click();
    await app.wizard.discardAndLeave.click();
    await expect(app.page).toHaveURL(new RegExp(`${ROUTES.claims}$`));

    // Starting again must show an empty form, not the discarded draft.
    await app.wizard.open();
    await expect(app.wizard.incidentLocation).toHaveValue('');
  });

  // F-20: input typed on step 1 but not yet committed with "Next" lives only in the local form, so
  // Cancel sees an empty store and leaves WITHOUT the "progress will be lost" confirmation. This pins
  // the current behaviour; when the app is fixed to warn, it goes red: flip it to expect the dialog.
  test('F-20: cancelling with unsaved step-1 input leaves silently, with no confirmation', async ({ app }) => {
    test.info().annotations.push({ type: 'finding', description: 'F-20: unsaved step-1 input discarded without warning' });
    await app.wizard.incidentLocation.fill(MINIMAL_VALID_STEP1.location);

    await app.wizard.cancel.click();

    await expect(app.page).toHaveURL(new RegExp(`${ROUTES.claims}$`));
    await expect(app.wizard.cancelDialog).toHaveCount(0);
  });
});

test.describe('Claimant: access control in the UI', () => {
  test('a claimant opening an admin route never gets an admin claims list', async ({ app }) => {
    await app.login.loginAs('claimant');

    // The Next.js middleware only checks that a cookie exists, so this relies on the BFF refusing
    // the data: no status controls and no filter may appear.
    await app.page.goto(ROUTES.adminClaims);
    await expect(app.adminClaims.rowsWithStatusControl).toHaveCount(0);
    await expect(app.adminClaims.statusFilter).toHaveCount(0);
  });
});
