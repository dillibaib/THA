import { faker } from '@faker-js/faker';

export const ONE_DAY_MS = 24 * 60 * 60 * 1000;

export const MIN_LOCATION_LENGTH = 5;
export const MAX_LOCATION_LENGTH = 200;
export const MIN_DESCRIPTION_LENGTH = 10;
export const MAX_DESCRIPTION_LENGTH = 1000;
export const MIN_CLAIM_AMOUNT = 0.01;
export const MAX_CLAIM_AMOUNT = 1_000_000;

export const textOfLength = (length: number, character = 'x'): string =>
  character.repeat(length);

export const daysFromNow = (days: number): Date =>
  new Date(Date.now() + days * ONE_DAY_MS);

/** A claim form payload that satisfies every validation rule; override one field per test. */
export const aValidClaimForm = (overrides: Record<string, unknown> = {}) => ({
  incidentDate: daysFromNow(-1),
  incidentLocation: '123 Main Street, Springfield',
  claimAmount: 2500,
  description: 'Rear-ended at a traffic light',
  ...overrides,
});

export const aClaimSummary = (overrides: Record<string, unknown> = {}) => ({
  claimId: faker.string.uuid(),
  incidentDate: daysFromNow(-3),
  description: faker.lorem.sentence(),
  claimAmount: faker.number.int({ min: 100, max: 5000 }),
  status: 'SUBMITTED',
  createdAt: daysFromNow(-1),
  ...overrides,
});
