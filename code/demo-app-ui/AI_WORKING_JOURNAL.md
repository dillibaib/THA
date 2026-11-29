# AI Working Journal

How I used an AI coding assistant (Claude Code) on this assessment: what it proposed, what I accepted,
what I challenged, what I overrode, and what it got wrong.

> **Status of this draft.** The 2026-11-27 session below was drafted from the session transcript. Candidate: review
> it, correct anything that does not match what you remember, and add your own reasoning where the "Why" is thin.
> Work done in earlier sessions (the unit and component tests and the first version of TEST_STRATEGY.md) is **not**
> covered here: add those entries from that transcript before submitting.

## Working rules I settled on

1. **Run it before believing it.** Test results and findings come from real runs on the stack; anything only
   read from source is labelled "code review" in TEST_STRATEGY.md.
2. **Ask for the explanation before the edit** when a change touches code I did not write or am unsure about.
3. **Keep "confirmed" and "inferred" apart** in the findings, and say what could not be checked.
4. **Decide what is not worth time**, and record the decision instead of silently dropping the test.

## Session log: 2026-11-27

Legend: **Accepted** / **Challenged** (I questioned it, outcome in the last column) / **Overrode** (I chose differently
from the AI's lean) / **AI error** (the AI was wrong, found by running or checking).

| # | What happened | Decision | Why / outcome |
|---|---|---|---|
| 1 | AI listed what was left after the unit tests (E2E, Pact, Testcontainers, k6) and recommended starting with Playwright E2E, because the stack was now running. | **Accepted** | Only E2E could be run and verified straight away.|
| 2 | Podman setup on a corporate Windows machine: PowerShell blocked `npx.ps1`; npm and Playwright downloads failed with `UNABLE_TO_GET_ISSUER_CERT_LOCALLY`; Maven missing. | **Accepted** the AI's fixes (`npx.cmd`) | The AI's example `NODE_EXTRA_CA_CERTS=C:\path\company-ca.pem` was a placeholder and I pasted it literally, which left a stale warning on every run. Lesson: placeholders in AI commands need a second look. |
| 3 | The first write of `playwright.config.ts` was rejected by me with "is it new file?". | **Challenged** | I wanted to know whether an existing file was being overwritten before allowing it. The AI confirmed it was new (no config existed) and retried. |
| 4 | First run of the AI's E2E tests: failures from locators matching more than one element (`Next` also matched the Next.js dev-tools button; `Dashboard` matched three controls). | **AI error**, fixed by running | The AI wrote substring locators without checking the live page. Fixed with `exact: true`, scoping, and later page objects. |
| 5 | Two cancel-dialog tests failed. The AI read the wizard store code and explained that the dialog only appears after step 1 is committed with "Next". | **Accepted**, recorded as **F-20** | A real app defect, found because I ran the test rather than trusting the AI's first assumption about how Cancel behaves. |
| 6 | Logout test failed (`/claims` still loads). The AI first said the BFF code looked correct and refused to call it a defect, then wrote a diagnostic that captured the real request. Result: `POST /api/auth/logout` returns **403 with no Set-Cookie** (CSRF). | **Accepted**, recorded as **F-21** (High) | Evidence beat the AI's initial reading of the code. The two logout tests were marked as expected failures so the suite stays green while the defect is open. |
| 7 | Before changing the T-1 test, I interrupted the AI's edit twice ("explain first", "is the change in code? please explain why"). | **Challenged** | The AI explained it was a test-only change (the wrong exception type: `JwtException` vs `BadJwtException`), then I approved. The AI ran the suite on this machine (JDK 17): 15 of 15 pass (was 14 of 15). |
| 9 | API tests found two more defects (F-1 confirmed end to end; F-22: the BFF turns Claims Service 400 and 404 into 500s). | **Accepted** | F-22's root cause is inferred: the folder that would prove it (`adapter/out`) was blocked by a permission rule, so the AI did not read it and the finding says so. |
| 10 | Two API lifecycle tests got a 403 on the second admin status change. The AI's theory (CSRF token reuse) was tested and **ruled out**; it proposed a deeper diagnostic. I asked: "are these important tests, if not we can ignore". | **Overrode** the AI's lean to keep investigating | The AI argued (and I accepted) that the same flow passes in the browser and the transition rules are covered by unit tests, so both tests are skipped with `test.fixme` and a documented reason. The cause is still unknown and the document says so. |
| 12 | Refactor to page objects, constants, fixtures with automatic cleanup, single-purpose tests (53 to 66 tests). | **Accepted** | The refactor suite passed on my machine (62 pass, 1 fail, 2 skipped). |
| 13 | After the refactor, the admin status-filter test failed again. **AI error:** earlier it had called a first failure "not reproduced" and moved on. | **Accepted** the correction | The failure recurred in 2 of 3 runs. The AI read the store code and found the likely cause (a stale list response can overwrite a newer one), wrote a deterministic test that delays the first response, and I ran it: it fails as predicted. Recorded as **F-23** (confirmed). |
| 14 | The AI corrected its own earlier statements in the strategy document ("no existing file has been edited", "Docker is not installed") once they were no longer true. | **Accepted** | Stale claims in a strategy document mislead reviewers. |
| 15 | I asked how the suite could report "all passed" while defects exist. The AI explained the expected-failure convention and admitted its downside: such a test also "passes" if it fails for an unrelated reason, and a green run is easy to misread. | **Challenged**, then **accepted** the AI's proposed fix | Added `SHOW_KNOWN_DEFECTS=1` (`e2e/support/known-defects.ts`): one helper that every expected-failure marker goes through. With the switch on the six defect tests fail with their real errors, so "green" can be shown to mean "as expected". Not yet run on my stack. |

## What the AI got wrong (summary)

- Locators that matched more than one element; tests that assumed UI behaviour it had not checked (F-20).
- A theory about the lifecycle failure (CSRF token reuse) that did not survive testing.
- Dismissing an intermittent failure as "not reproduced" before it was proven to be a race.
- A test ("closed claim cannot be reopened") that passed for the wrong reason, because its setup steps were also
  being refused. Found on review and tightened.
- Stating "I changed no existing files" when it had edited TEST_STRATEGY.md.

## What I did not delegate

- Running the E2E and API suites on my own Podman stack and reporting the results back (the AI could not reach it
  and never claimed a run it had not done). The AI ran the backend Maven tests on this machine.
- Deciding priorities (E2E first), what to skip (the two lifecycle API tests, visual regression), and when to stop.
- Approving or rejecting each change to files before it was made.

## Not covered by AI

- Pact, Testcontainers and k6 are not done (see TEST_STRATEGY.md, Appendix E).
