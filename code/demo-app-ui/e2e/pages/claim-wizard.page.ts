import { expect, type Locator, type Page } from '@playwright/test';
import { yesterday, type NewClaim } from '../support/test-data';
import { AppHeader } from './app-header.page';

/** What step 1 of the wizard asks for. A `NewClaim` satisfies this. */
export interface StepOneInput {
  location: string;
  amount: number | string;
  /** YYYY-MM-DD. Defaults to yesterday. */
  date?: string;
}

/** The 3-step "Submit New Claim" wizard: incident details, description, review. */
export class ClaimWizardPage {
  readonly incidentDate: Locator;
  readonly incidentLocation: Locator;
  readonly claimAmount: Locator;
  readonly description: Locator;
  /** "Next" must be exact: Next.js dev tools add a button whose name contains "Next". */
  readonly next: Locator;
  readonly back: Locator;
  readonly cancel: Locator;
  readonly step2: Locator;
  /** The review step. */
  readonly review: Locator;
  readonly submit: Locator;
  readonly cancelDialog: Locator;
  readonly keepEditing: Locator;
  readonly discardAndLeave: Locator;
  private readonly header: AppHeader;

  constructor(private readonly page: Page) {
    this.header = new AppHeader(page);
    this.incidentDate = page.getByLabel(/When did the incident occur/);
    this.incidentLocation = page.getByLabel(/Where did the incident occur/);
    this.claimAmount = page.getByLabel(/Claim Amount/);
    this.description = page.getByLabel(/Describe what happened/);
    this.next = page.getByRole('button', { name: 'Next', exact: true });
    this.back = page.getByRole('button', { name: 'Back' });
    this.cancel = page.getByRole('button', { name: 'Cancel' });
    this.step2 = page.getByTestId('wizard-step-2');
    this.review = page.getByTestId('wizard-step-3');
    // Scoped to the review step: the header also has a "Submit Claim" button.
    this.submit = this.review.getByRole('button', { name: 'Submit Claim' });
    this.cancelDialog = page.getByRole('dialog', { name: 'Cancel Claim Submission?' });
    this.keepEditing = this.cancelDialog.getByRole('button', { name: 'Keep Editing' });
    this.discardAndLeave = this.cancelDialog.getByRole('button', { name: 'Discard & Leave' });
  }

  /** Open the wizard from the header navigation. */
  async open(): Promise<void> {
    await this.header.openNewClaim();
    await expect(this.page).toHaveURL(/\/claims\/new/);
  }

  async fillStep1({ date = yesterday(), location, amount }: StepOneInput): Promise<void> {
    await this.incidentDate.fill(date);
    await this.incidentLocation.fill(location);
    await this.claimAmount.fill(String(amount));
  }

  /** Fill step 1 and continue to step 2. */
  async completeStep1(input: StepOneInput): Promise<void> {
    await this.fillStep1(input);
    await this.next.click();
    await expect(this.step2).toBeVisible();
  }

  /** Fill step 2 and continue to the review step. */
  async completeStep2(description: string): Promise<void> {
    await this.description.fill(description);
    await this.next.click();
    await expect(this.review).toBeVisible();
  }

  /** Run the whole wizard and submit; ends back on the claims list with the success toast seen. */
  async completeClaim(claim: NewClaim): Promise<void> {
    await this.completeStep1(claim);
    await this.completeStep2(claim.description);
    await this.submit.click();
    await expect(this.page.getByText(/Claim submitted successfully/)).toBeVisible();
    await expect(this.page).toHaveURL(/\/claims$/);
  }
}
