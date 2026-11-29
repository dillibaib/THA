# QA Assessment: Insurance Claims Demo App

Start here. This is the entry point to the QA work added to the demo app (the application's own README is
[README.md](README.md)). No application code was changed; everything added is test code, test configuration and documentation.

## What the application is

A three-tier claims system: a **claimant** submits a claim through a 3-step wizard, an **admin** moves it through a
review workflow (Submitted, Under Review, Approved or Rejected, Closed), and both get live updates over WebSocket.

`Next.js UI (3001)  →  BFF (8090)  →  Claims Service (8080)  →  Postgres`, with Keycloak (login), Redis (dashboard
cache) and Kafka (events). Details: [ARCHITECTURE.md](ARCHITECTURE.md).

## Where to look

| I want to... | Open |
|---|---|
| Run the tests | [TESTING.md](TESTING.md) (start the stack, commands, troubleshooting) |
| Read the assessment: risks, what was tested and left out, every issue found | [TEST_STRATEGY.md](TEST_STRATEGY.md) |
| See how AI was used: what was accepted, challenged and overridden | [AI_WORKING_JOURNAL.md](AI_WORKING_JOURNAL.md) |

## Quick start

```bash
./start-infra.sh && ./start-app.sh            # the provided Docker Compose stack (see TESTING.md)
cd code/demo-app-ui
npm ci && npx playwright install chromium
npx playwright test                           # 66 browser and API tests against the running stack
```

Behind a corporate TLS proxy, use a browser already on the machine: `BROWSER_CHANNEL=msedge`.
Unit tests (no stack needed): `mvn test` in `code/claims-service` and `code/bff-service`, `npm test` in `code/demo-app-ui`.

## What is tested

| Layer | Tests | Where |
|---|---|---|
| Claims Service unit | 105 | `code/claims-service/src/test` |
| BFF unit | 54 | `code/bff-service/src/test` |
| BFF security-chain integration (real Spring Security config) | 15 | `code/bff-service/src/test/.../integration` |
| UI unit and component (Vitest, Testing Library) | 128 | `code/demo-app-ui/src/**/*.test.*`, `tests/` |
| **API integration**: the BFF called directly, through to the database | 30 | `code/demo-app-ui/e2e/api.spec.ts` |
| **Browser E2E**: login, claim wizard, admin workflow, live updates | 36 | `code/demo-app-ui/e2e/*.spec.ts` |

Browser and API tests share page objects (`e2e/pages`), constants and fixtures (`e2e/support`).
Last observed run of the 66: **64 passed, 2 skipped, 0 failed**.

## Why the suite is green but the app has bugs

Six tests assert the **correct** behaviour of a known defect and are marked as expected failures, so the suite is
green while the defect exists and turns red when it is fixed. **Green means "as expected", not "no bugs".**
To see those defects as real failures:

```bash
SHOW_KNOWN_DEFECTS=1 npx playwright test       # PowerShell: $env:SHOW_KNOWN_DEFECTS = '1'
```

## Main findings (23 in total; full list in TEST_STRATEGY.md)

| ID | Severity | Finding | Evidence |
|---|---|---|---|
| F-21 | High | **Logout does not work**: the request is rejected by CSRF protection (403), so session cookies stay valid | Confirmed in browser and API |
| F-1 | High | An illegal status change returns 500 instead of a client error | Confirmed (unit and API) |
| F-22 | Medium | The BFF turns Claims Service 400 and 404 into 500 (future date, unknown claim) | Confirmed (API); cause inferred |
| F-23 | Low-Medium | A slow first list load can overwrite a newer filtered admin list | Confirmed (E2E, deterministic) |
| F-20 | Low-Medium | Cancelling the wizard with unsaved step-1 input discards it silently | Confirmed (E2E) |
| F-14, F-11, F-12, F-7 | High / Medium | Privilege escalation via `POST /api/users`, a shared mutable API client, no JWT issuer check, an event contract mismatch | **Code review only, not run** |

## What was left out, and what is not verified

- **Not done:** Pact contract tests, Testcontainers, k6 load tests, visual regression. Reasons and next steps:
  TEST_STRATEGY.md, Appendix E.
- **Skipped on purpose:** two API lifecycle tests whose cause I did not find (covered elsewhere).
- **Unverified:** code under `adapter/out` (repositories, cache, Kafka producer) could not be read, so findings about
  it are labelled as inferred.
- **Not run:** the 90% coverage gate and mutation testing.
- **Test data:** tests share one database and the seeded users and leave data behind (see TESTING.md).
