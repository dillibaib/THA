import { test } from '@playwright/test';

/**
 * Set SHOW_KNOWN_DEFECTS=1 to see the known defects as real failures.
 *
 * Normally a test that asserts the correct behaviour of a known defect is marked as an expected failure,
 * so the suite is green while the defect exists and goes red when it is fixed. That makes "all passed"
 * mean "as expected", not "no bugs". With this switch on, the markers are not applied and each of those
 * tests fails with the real assertion error, which is the evidence behind the finding.
 *
 *   PowerShell:  $env:SHOW_KNOWN_DEFECTS = '1'; npx playwright test
 *   bash:        SHOW_KNOWN_DEFECTS=1 npx playwright test
 */
export const SHOW_KNOWN_DEFECTS = process.env.SHOW_KNOWN_DEFECTS === '1';

/**
 * Call at the top of a test that asserts the correct behaviour of a known defect.
 * @param reason  The finding id and a one-line cause, e.g. "F-21: logout is blocked by CSRF".
 * @param applies Only mark the test when this is true (for parameterised tests where one case is affected).
 */
export function markKnownDefect(reason: string, applies = true): void {
  test.fail(applies && !SHOW_KNOWN_DEFECTS, reason);
}
