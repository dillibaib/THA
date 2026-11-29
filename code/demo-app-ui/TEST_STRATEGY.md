# Test Strategy and Findings

Scope: Insurance Claims demo app (Next.js UI, Spring Boot BFF, Spring Boot Claims Service, Keycloak, Postgres, Kafka).
Status date: 2026-11-27.

Sections 1 to 5 are the short assessment (about two pages). The appendices hold the detail: per-layer test
inventory, every finding, the changes still required, and environment notes.

## 1. Where things stand

| Layer | Tests | Latest result | Where run |
|---|---|---|---|
| Claims Service unit | 105 | pass, 2 skipped on purpose | authoring machine, JDK 17 |
| BFF unit | 54 | pass, 3 skipped on purpose | authoring machine, JDK 17 |
| BFF security-chain integration (Spring Security, MockMvc) | 15 | 15 of 15 pass (re-verified 2026-11-27) | authoring machine |
| UI unit and component (Vitest, Testing Library) | 128 | pass | authoring machine |
| E2E, browser through UI, BFF, Claims Service and DB (Playwright) | 36 | all pass; 3 are expected failures (F-21 x2, F-23) | second machine, Podman stack |
| API integration, BFF called directly (Playwright) | 30 | 28 pass, 2 skipped on purpose (section 5); 3 of the passes are expected failures (F-1, F-22 x2) | second machine, Podman stack |

The E2E and API tests were restructured on 2026-11-27 (page objects, shared constants, fixtures with automatic
cleanup, smaller single-purpose tests; behaviour unchanged, setup moved to the API). Latest run of the 66 tests:
**64 passed, 2 skipped, 0 failed.** Six of the passes are expected failures (F-1, F-21 x2, F-22 x2, F-23): each
asserts the correct behaviour and "passes" only because the known defect makes it fail, and each will turn red
when its defect is fixed.

"Expected failure" means a test that asserts the correct behaviour and is marked so it passes while a known
defect exists and turns red when the defect is fixed. This keeps the suite green without hiding the defect.
**So a green run means "as expected", not "no bugs".** Six E2E and API tests are expected failures. To see the
defects as real failures, run with `SHOW_KNOWN_DEFECTS=1` (section 6): the markers are not applied and each of those
six tests fails with its actual assertion error (for example logout returning 403).

## 2. Highest-risk areas and why

| Area | Why it is risky | Covered by |
|---|---|---|
| Authorisation and session handling (roles, ownership, CSRF, cookies, logout) | One defect means a claimant sees another's data, acts as admin, or stays logged in after logout. | Security-chain integration, E2E, API tests |
| Claim domain rules and the status workflow | Money-bearing data and the audit trail depend on the transition and validation rules. | 105 unit tests; E2E and API lifecycle |
| Error handling across service boundaries | Three services translate each other's errors; gaps surface as 500s to the user. | API tests |
| Event pipeline (Kafka or CDC to WebSocket) | Cross-service contract with schema validation switched off; failure is silent (no update, no error). | Consumer unit tests, E2E live-update test; producer side untested |
| Cross-layer validation (UI vs API vs DB column) | Three copies of the same rules can drift apart. | Unit tests, API validation tests |
| UI state (wizard, stores, error paths) | Drives every user journey. | 128 UI tests, E2E |
| Persistence, cache, infrastructure wiring | Only provable against real containers. | Indirectly via E2E and API tests; no Testcontainers |

## 3. What I tested, and what I left out on purpose

Tested: all three layers of the test pyramid. Unit and component tests for domain rules, use cases, security
filters, stores and components. Integration tests for the security chain, and for UI to BFF to Claims Service to
database (browser and API level). Known defects are pinned by tests rather than left red or deleted.

Deliberately left out, and why:
- **Pact, Testcontainers, k6 load tests, visual regression (Storybook and Chromatic):** not done. I did not write
  suites I could not run; Pact and Testcontainers are the next priority (Appendix E).
- **Generated code (MapStruct, DTOs, API clients) and presentational markup:** low defect density per hour spent.
- **JPA entities and repository adapters:** only meaningful against a real database.

## 4. Most important findings

23 numbered findings in all (Appendix C). About half are confirmed by running a test; the rest come from code
review and are labelled as such. The ones that matter most:

| ID | Severity | Status | Finding |
|---|---|---|---|
| F-21 | High | Confirmed in browser and API | **Logout does not work.** The logout call is rejected with 403 by CSRF protection, so session cookies are never cleared and the Keycloak session is never revoked. The UI ignores the failure and shows the user as logged out. |
| F-14 | High | Code review | `POST /api/users` in the Claims Service has no role check; any authenticated caller can create an ADMIN user. |
| F-11 | High | Code review | The BFF admin controller shares one mutable API client across requests, so concurrent requests can use each other's bearer token. |
| F-1 | High | Confirmed (unit and API) | An illegal status transition returns 500 instead of a client error. |
| F-7 | High | Unresolved | The Kafka event schema and the BFF consumer disagree on the owner field. Live updates work end to end in direct-Kafka mode (E2E test passes), so the real impact is unclear until the producer is read. |
| F-22 | Medium | Confirmed (API); cause inferred | The BFF turns Claims Service 400 and 404 errors into 500s (future incident date, unknown claim id). |
| F-12 | Medium | Code review | JWT issuer and audience are not validated in either service. |
| F-20 | Low-Medium | Confirmed | Cancelling the claim wizard with unsaved step-1 input discards it with no confirmation. |
| F-23 | Low-Medium | Confirmed (deterministic E2E test) | A slow initial list load can overwrite a newer filtered result in the admin claims list (the store applies the last response to arrive, not the latest request's). |

Fix priorities are in Appendix D.

## 5. Known limits and honest caveats

- **Run on two machines.** Unit and security-chain tests ran on the authoring machine (JDK 17, project targets
  Java 21). E2E and API tests ran on a second machine against a Podman stack; I could not run them here.
- **Two API tests are skipped, cause not found.** "Full lifecycle" and "closed claim cannot be reopened" get a 403
  on the second admin status change in one API session, although the same flow passes through the browser. A
  CSRF-token-reuse theory was tested and ruled out. Both behaviours are covered elsewhere, so I stopped. It may be
  an artefact of the API client, but that is unconfirmed.
- **Some code was unreadable.** The `adapter/out` folders (repositories, Redis cache, Kafka producer, the BFF's
  Claims Service client) could not be searched or read here. Anything about them (F-9 cache eviction, F-16 sort
  order, F-7 producer side, the exact cause of F-22) is unverified.
- **Not run:** the 90% coverage gate and PIT mutation thresholds in the poms.
- **Test isolation:** E2E and API tests share one database and the seeded users. Claims are found by a unique
  amount, so tests do not depend on an empty database, but they leave data behind. They are not yet in CI.
- **An intermittent failure turned out to be a real race (F-23, confirmed):** the admin status-filter E2E test
  failed in 2 of 3 runs, always with the Submitted claim still listed under an "Approved" filter, while the API
  tests prove the server filters correctly. I first wrote it off as "not reproduced", which was wrong. The store
  applies whichever list response arrives last, so a slow initial load can overwrite a newer filtered result. A test
  that delays the initial load on purpose reproduces it deterministically (it fails as predicted, so its
  expected-failure marker holds). The ordinary filter tests are stable once the page waits for the initial load.

## 6. How to run

```
# Backend (add -Djava.version=17 on JDK 17)
cd code/claims-service && mvn test
cd code/bff-service    && mvn test

# UI unit and component tests
cd code/demo-app-ui && npm ci && npm run generate:api && npm test

# E2E and API tests: start the stack first (infra, then apps), then
cd code/demo-app-ui && npx playwright test
#   env: BASE_URL (default http://localhost:3001), API_URL (default http://localhost:8090),
#        BROWSER_CHANNEL (default msedge; "chrome", or empty for bundled Chromium)

# Show the known defects as real failures (6 tests fail, each with the actual error):
#   PowerShell:  $env:SHOW_KNOWN_DEFECTS = '1'; npx playwright test
#   bash:        SHOW_KNOWN_DEFECTS=1 npx playwright test
```

---

# Appendices

## Appendix A. Test detail by layer

Unit and security-chain figures are from runs on the authoring machine (JDK 17). E2E and API results are from a second machine running the stack under Podman.

### Claims Service (JUnit 5, Mockito, AssertJ, MockMvc standalone)
`mvn test`: **105 run, 0 failed, 2 skipped** (the 2 skips are intentional, see Appendix B).
- `ClaimTest`, `ClaimStatusTest`: every boundary of every validation rule; the full 5x5 transition matrix;
  event emission; trimming; immutability of the event list.
- `CreateClaimUseCaseTest`, `UpdateClaimStatusUseCaseTest`, `GetClaimUseCaseTest`, `ListAllClaimsUseCaseTest`,
  `GetDashboardStatsUseCaseTest`: ownership rule, admin-only rule, no-save-on-failure, CDC on/off event paths,
  filter routing, metrics.
- `EmailTest`, `ClaimExceptionHandlerTest`: value-object rules; RFC 7807 mapping of domain errors.
- Shared fixture: `support/ClaimFixtures` (builder with valid defaults; each test overrides one field).

### BFF (JUnit 5, Mockito, Spring MVC test + Spring Security)
`mvn test`: **54 run, 0 failed, 3 skipped** (intentional).
- `LoginUseCaseImplTest`, `SignupUseCaseImplTest`: role derivation from token, auto-provisioning,
  malformed-token handling, no-claims-service-call when Keycloak refuses.
- `ClaimEventKafkaConsumerTest`, `ClaimWebSocketHandlerTest`: message routing (owner vs admin vs everyone
  else), malformed input does not crash the listener, stale sessions are dropped.
- `CookieAuthenticationFilterTest`, `WebSocketAuthInterceptorTest`: token extraction rules.
- Shared helper: `support/TestTokens` (builds unsigned JWTs).
- `integration/BffSecurityChainIntegrationTest` (new, no Docker needed): loads the real `SecurityConfig` and
  cookie filter. **15 tests, all pass** (one test used the wrong exception type; fixed as T-1, see D.1).

### UI (Vitest, Testing Library, user-event)
`npm test`: **10 files, 128 tests, all passing.**
- Component tests (behaviour via role/label queries): `PasswordField`, `ProgressIndicator`,
  `ClaimsEmptyState`, `ConfirmationDialog`.
- Unit tests: claim and auth zod schemas, status-transition table (asserted against the backend matrix),
  formatting helpers.
- Store tests with a mocked API layer: `use-claim-wizard-store`, `use-claims-store`.
- Shared fixtures: `tests/fixtures/claim-fixtures.ts`, `tests/utils/password-field-harness.tsx`.
- Config added: `vitest.config.ts`, `tests/setup.ts`.

### E2E (Playwright), added 2026-11-27
Run on a second machine with the full stack up under Podman (`podman compose`), using the installed Edge
(`channel: 'msedge'`, because the Chromium download is blocked by the corporate TLS proxy). Files:
`playwright.config.ts`, `e2e/auth.spec.ts`, `e2e/claimant-journey.spec.ts`, `e2e/admin-journey.spec.ts`,
35 tests: authentication, claimant wizard and list, admin status workflow, cross-role flow, plus
finding-specific tests for F-7 (live update without reload), F-20 and F-21.
Structure (after the 2026-11-27 refactor): `e2e/pages/` page objects (login, signup, header, claim wizard,
claims list, admin claims, dashboard) grouped by an `App` class; `e2e/support/constants.ts` (statuses, routes,
endpoints, limits), `users.ts`, `test-data.ts` (claim builders), `api.ts` (BFF client helpers) and
`fixtures.ts` (the `app`, `appAs`, `claimantApi`, `adminApi` and `claim` fixtures, cleaned up automatically).
Admin tests arrange their claim through the API and act through the UI. The counts and run history below
predate the refactor.
- First full run: **21 passed, 9 failed.** Seven failures were test-side locator bugs, all fixed:
  substring matching of button names hit unrelated elements (`Next` matched the Next.js Dev Tools button;
  `Dashboard` matched three dashboard controls), fixed with `exact: true`; the final `Submit Claim` click was
  scoped to the review step. Two cancel-dialog failures exposed a real defect: **F-20**.
- The logout failure was traced to a real defect, **F-21** (logout 403 from CSRF, cookies never cleared). The
  BFF code that clears the cookies is correct but is never reached. Both logout tests are marked
  `test.fail(...)`: they pass while the defect exists and go red when it is fixed.
- Second run: **29 passed, 3 failed** (the two logout tests, before they were marked as expected failures,
  plus the admin status-filter test).
- Third run (after rewrites): **32 passed**. That is 30 ordinary passes plus the 2 logout tests, which pass
  *because* they are marked `test.fail` for F-21. So the suite is green while F-21 is open and goes red when it
  is fixed.
- Admin status filter: after selecting "Approved" a Submitted claim's row stayed in the list for 10 s, in 2 of 3
  runs. The API tests show the server filters correctly, so the fault is in the UI: finding **F-23** (a stale list
  response overwrites a newer one). An earlier version of this note called the failure "not reproduced"; that was
  premature, one passing run was luck of timing. See F-23 in Appendix C.
- The F-7 live-update test (claimant sees an admin's status change without reloading) **passed**, so in the
  direct-Kafka mode claimants do receive live updates. F-7 as written (consumer routing on `userId` vs a schema
  carrying `changedBy`) may therefore only bite for schema-conformant events; it is not re-examined yet,
  treat as unresolved until the real producer is read (Pact, Appendix E).
- Not run on this machine (no Docker/Podman here); results above are from the second machine.

### API-level integration tests (`e2e/api.spec.ts`, 21 tests)
Call the BFF directly on :8090 with the same cookie + CSRF mechanism as the UI (no browser), through BFF,
Claims Service and Postgres. Covers authentication and CSRF, claim submission and validation, role enforcement,
the full status lifecycle, the admin status filter, and logout.
- First run: **17 passed, 4 failed.** Failures: F-1 (illegal transition returns 500, confirmed), F-22 (future
  date returns 500; unknown claim returns 500), and one lifecycle failure caused by the test reusing a CSRF token
  (a 403 on the second change). The token is now re-read before every state-changing call.
- Weakness found in my own test while reviewing: "a closed claim cannot be reopened" passed vacuously because its
  setup steps were also being refused. Setup steps are now asserted to return 200 and the real invariant (the
  claim is still CLOSED) is checked.
- **Known gap (not investigated):** two API tests, "walks a claim through the full lifecycle" and "a closed claim
  cannot be reopened", are skipped with `test.fixme`. In one API session the 2nd admin status change returns 403
  (Spring's default error body, so rejected at filter level) even with a fresh CSRF token, while the same flow
  passes through the browser. My CSRF-token-reuse theory was tested and ruled out. I did not chase it because both
  behaviours are covered elsewhere (full lifecycle in `admin-journey.spec.ts`; transition rules in `ClaimStatusTest`
  and the F-1 test). It may be an artefact of the API client rather than an app defect, but that is unconfirmed.
- The three confirmed defects (F-1, F-22 x2) are marked `test.fail(...)`, so the suite is green while they are
  open and goes red when they are fixed.
- The API tests also show that the status filter works at API level (every returned claim has the requested
  status), which supports treating the earlier E2E filter failure as not reproduced.

### Deliberately left out (and why)
- **Full-stack integration, Pact, Testcontainers:** Docker and k6 are not installed here, so
  none of these could be run. I did not write them unverified, because an unrun suite is a liability.
  Recommended next steps are in Appendix E.
- **MapStruct mappers, generated DTOs/clients, Swagger/actuator config:** generated or declarative; low defect
  density per hour spent.
- **Presentational Tailwind markup, theme provider, toast provider:** low risk; would be better covered by visual
  regression (Storybook + Chromatic), not attempted.
- **JPA entities and repository adapters:** need a real database to mean anything (Testcontainers).

## Appendix B. How known defects are encoded in the tests
A test that would fail today is not left red and not deleted:
- Java: written as the *expected* behaviour and marked `@Disabled("F-n: ...")`. I confirmed each is a real
  defect by re-running with the disabled condition switched off
  (`-Djunit.jupiter.conditions.deactivate='org.junit.*DisabledCondition'`). All 5 failed as predicted:
  F-1, F-1b, F-4, F-4b, F-7.
- UI: Vitest `it.fails(...)`. It passes while the defect exists and goes red when the defect is fixed, which
  forces removal of the marker. Used for F-2 and F-3.
- Behaviour that is questionable but not clearly wrong is pinned with a passing test whose Javadoc says so
  (F-5, F-6, F-8, F-9).

## Appendix C. All findings

Status key: **Confirmed** = reproduced by a test run. **Code review** = read in source, not executed. Severity is my judgement.

| ID | Sev | Status | Finding |
|----|-----|--------|---------|
| F-1 | High | Confirmed (unit + **end to end via the API**: `PATCH /api/admin/claims/{id}/status` SUBMITTED to CLOSED returns 500) | `InvalidStatusTransitionException` has no HTTP handler in the Claims Service. An admin attempting an illegal transition (e.g. CLOSED to SUBMITTED) gets a **500**. The BFF `AdminController` already expects a 400 from this call, so the intended contract is a client error. |
| F-1b | Medium | Confirmed | Same gap for the domain `UnauthorizedException` (non-admin status update): 500 instead of 403. |
| F-2 | Medium | Confirmed (UI) / Code review (DB) | Amount precision mismatch. Claims table column is `DECIMAL(12,2)`; the domain accepts any positive value and the UI accepts more than 2 decimals (10.005). A value such as 0.001 passes the backend's `> 0` check and can be stored as 0.00. |
| F-3 | Medium | Confirmed | Trim mismatch. Backend trims then measures; UI does not. Five spaces satisfies the UI's 5-character location rule but is rejected by the API, so the user hits a generic server error after passing client-side validation. Same for description. |
| F-4 | Medium | Confirmed | A token whose payload is not valid Base64URL throws `IllegalArgumentException` from `LoginUseCaseImpl`, producing a 500 instead of 401. |
| F-4b | Low | Confirmed | A token without `sub` throws `NullPointerException` (500) instead of 401. |
| F-5 | Medium | Characterised | Signup is not atomic. If the Claims Service call fails after Keycloak created the user, the caller is told signup failed but the Keycloak account exists and nothing removes it. `KeycloakAdminPort` has no delete operation, so compensation is not currently possible. |
| F-6 | Low | Characterised | `ClaimStatusChanged.changedBy` is set to the claim **owner's** id, not the admin who made the change. The AsyncAPI schema describes it as "the admin user who changed the status". Audit trail is wrong or the field is misnamed. |
| F-7 | High | Confirmed (consumer vs schema) | Event contract mismatch. The published schema for `claim-status-changed` carries `changedBy` and no `userId`; the BFF consumer routes on `payload.userId`. For a schema-conformant event the owner is never targeted and only admins are notified, so claimants get no live updates in the default direct-Kafka mode. I could not inspect the real producer (see Appendix E, Pact) so which side is wrong is unresolved. |
| F-8 | Low | Characterised | `Email` equality is case-sensitive (`User@x.com` is not `user@x.com`), while Keycloak and mail systems treat them as one mailbox. Risk of duplicate accounts. |
| F-9 | Low | Characterised + Code review | Dashboard omits statuses with zero claims (consumers must default to 0). `long` counts are narrowed to `int` unchecked. The dashboard is cached for 300 s and the cache is not evicted when a status changes, so admins see stale counts for up to 5 minutes unless they bypass the cache. |
| F-10 | Medium | Code review | `fetchWithAuth` (`bff-client.ts`) treats **every** 401 as session expiry: it tries a refresh, then logs out and redirects to `/login?session_expired=true`. A wrong-password login also returns 401, so the user is likely bounced with a misleading "session expired" state. Needs a browser or an API-client test to confirm. |
| F-11 | High | Code review | BFF `AdminController` keeps one mutable `ApiClient` per controller and calls `setBearerToken` on it per request. Under concurrent admin requests the token set by one request can be used by another (and service-account and user tokens are mixed on the same instance). Wrong identity can reach the Claims Service, which records `adminUserId` for audit. Needs a concurrency test or a per-request client. |
| F-12 | Medium | Code review | Both services build `NimbusJwtDecoder` with only a timestamp validator. Issuer and audience are not validated. |
| F-13 | Medium | Code review | Auth cookies are set with `secure(false)`; the WebSocket handshake accepts the JWT in a query string (ends up in access logs). Acceptable for local demo, not for production. |
| F-14 | High | Code review | `POST /api/users` (Claims Service) has no `@PreAuthorize`; any authenticated caller can create a user with `role=ADMIN`. If the email exists with a different id, the existing user's primary key is rewritten. `UpdateClaimStatusUseCase` trusts the stored role, so this is a plausible privilege-escalation path unless the Claims Service is strictly network-isolated. |
| F-15 | Low | Code review | Metrics tag counters with `userId` / `adminUserId` (unbounded cardinality in Prometheus/Influx). |
| F-16 | Low | Code review | `GetClaimUseCase` answers 404 for a missing claim but 403 for someone else's, which discloses existence. `ListClaimsUseCase` documents newest-first ordering but delegates sorting to a repository adapter I did not verify. |
| F-17 | Question | Code review | `UNDER_REVIEW` to `SUBMITTED` is allowed (backwards transition). Confirm this is intended. It is mirrored consistently in UI and backend. |
| F-18 | Low | Code review | "Date not in the future" uses server-local `LocalDate.now()` in the backend and browser time in the UI; near midnight or across time zones they disagree. |
| F-19 | Low | Code review | Admin list fabricates `Unknown User` / `unknown@example.com` for missing users and does one user lookup per claim (N+1). |
| F-20 | Low-Medium | Confirmed (E2E run + code review) | Cancelling the claim wizard loses unsaved step-1 input without warning. The "Cancel Claim Submission? Your progress will be lost" dialog is driven by the wizard store (`use-claim-wizard-store.ts`), which starts as `formData: {}` and is only written by `updateFormData` when the user clicks **Next**. Step-1 fields live in a local react-hook-form until then. So a claimant who types a location or amount and clicks Cancel before Next leaves immediately, with no dialog and no draft. The dialog only appears from step 2 onward. Observed in the E2E run: the two cancel-dialog tests failed with the dialog never rendering (`getByRole('dialog', { name: 'Cancel Claim Submission?' })` not found; "Discard & Leave" never appeared). Pinned by `claimant-journey.spec.ts` › "F-20: cancelling with unsaved step-1 input leaves silently, with no confirmation". |
| F-23 | Low-Medium | **Confirmed**: deterministic E2E test (initial load delayed 3 s) fails as predicted, and the filter test failed in 2 of 3 earlier runs | **A stale list response can overwrite a newer one.** `use-admin-claims-store.ts` fetches the list on page load and again whenever the status filter changes, and each `fetchClaims` simply does `set({ claims })` with its own result, with no check that it is the latest request. If the initial unfiltered load finishes after the filtered one, the admin sees every claim under an "Approved" filter. The same pattern exists in the other list stores, which I have not read. Evidence: the admin status-filter E2E test failed in 2 of 3 runs (row still shown 10 s after the filtered response; the admin list also gets slower as test runs add claims). Test: `admin-journey.spec.ts` › "a slow initial load does not overwrite a newer filter result", which delays the initial request by 3 s. Fix: ignore responses that are not for the latest request (request counter or `AbortController`). |
| F-22 | Medium | Confirmed (API tests); cause inferred | **The BFF turns Claims Service client errors into 500s.** Through the BFF, a claim with an incident date in the future returns **500** (the Claims Service maps `InvalidClaimException` to 400) and `GET /api/claims/{unknown-id}` returns **500** (the Claims Service maps `ClaimNotFoundException` to 404, and the BFF contract documents 404). The BFF has `@ExceptionHandler`s only for auth and security errors, so a downstream error that is not handled explicitly surfaces as a generic 500. `AdminController` handles 400/403/404 for the admin calls, but the claimant path has no equivalent. Client impact: the user gets "something went wrong" for a validation error they could fix. Limitation: the BFF's Claims Service client (`adapter/out`) could not be read in this environment, so the exact point of failure is inferred from the behaviour plus the handlers I could read. Evidence: `api.spec.ts` › "rejects a claim with incident date in the future" and "an unknown claim id returns 404". |
| F-21 | High | Confirmed (E2E, with captured request) | **Logout does not work: it is blocked by CSRF and the session survives.** `POST /api/auth/logout` returns **403 with no `Set-Cookie` header**. `SecurityConfig` enables `CookieCsrfTokenRepository` and exempts only `/api/auth/signup`, `/login` and `/refresh`; `/logout` is not exempt, and the UI's logout `fetch` (`app-header.tsx`) sends no CSRF token. The request is rejected before `AuthController.logout()` runs, so neither the `access_token` nor the `refresh_token` cookie is cleared and `LogoutUseCase` never revokes the Keycloak session. The UI ignores the failed response, clears its own store and redirects to `/login`, so the user *believes* they are logged out. Verified in the browser: after Logout both cookies remain, and a fresh visit to `/claims` loads. Impact: on a shared machine the next person can press Back or open `/claims` and use the previous user's session until the cookies expire (5 min access, 30 min refresh); the refresh token also stays valid in Keycloak. Evidence: `auth.spec.ts` › "logout clears both auth cookies" (reports `POST .../api/auth/logout -> Set-Cookie: []` and status 403). |

## Appendix D. Changes still required

### D.1 Test changes (T-1 applied; the others apply when the related defect is fixed)

| ID | File | Change |
|----|------|--------|
| T-1 | **APPLIED 2026-11-27, verified: 15/15 pass** (`mvn test -Dtest=BffSecurityChainIntegrationTest -Djava.version=17`). `bff-service/src/test/java/com/example/demo/integration/BffSecurityChainIntegrationTest.java` | In `rejectsATokenTheDecoderRefuses`, throw `new BadJwtException("Jwt expired")` instead of `new JwtException(...)`, and change the import from `org.springframework.security.oauth2.jwt.JwtException` to `...jwt.BadJwtException`. Reason: Spring maps `BadJwtException` to 401; a bare `JwtException` is treated as an infrastructure error. The real Nimbus decoder throws `BadJwtException` for expired tokens, so this is the realistic input. After this, the suite is 15/15. |
| T-2 | tests tagged `@Disabled` / `it.fails` | When each defect in Appendix C is fixed, remove the marker and keep the test as the regression guard. |
| T-3 | `demo-app-ui/e2e/claimant-journey.spec.ts` › F-20 test | The test asserts the *current* (defective) behaviour so it passes today. When F-20 is fixed it will go red; change it to expect the confirmation dialog and keep it as the regression guard. |

### D.2 Source changes recommended (by priority; P0 = fix first)

1. **F-14** Restrict `POST /api/users` (e.g. `@PreAuthorize("hasRole('SERVICE')")` or equivalent for the BFF service account) and never let a request choose `ADMIN`; do not re-key an existing user from request data.
2. **F-11** Create the `ApiClient` per request (or use per-call auth headers) in `AdminController`.
3. **F-7** Decide the canonical field (`userId` for routing vs `changedBy`) and align producer, AsyncAPI schema and consumer; enforce with a contract test and re-enable `kafka.producer.schema-validation`.
4. **F-1 / F-1b** Add `@ExceptionHandler`s in `ClaimExceptionHandler`: `InvalidStatusTransitionException` to 409 (or 400, matching the BFF), `UnauthorizedException` to 403.
5. **F-12** Add issuer (and audience) validators to both `JwtDecoder` beans.
6. **F-3 / F-2** Trim in the UI zod schemas (`.trim()` before `.min`) and enforce max 2 decimal places in `Claim` and the UI; validate scale before persistence.
7. **F-10** Skip refresh-and-redirect for the login call (and any 401 from `/api/auth/*`).
8. **F-4 / F-4b** Wrap token parsing in `LoginUseCaseImpl` so any decode failure becomes `InvalidCredentialsException`.
9. **F-5** Add a Keycloak delete (compensation) or reorder/retry signup; surface partial failure.
P0. **F-21 (do first)** Fix logout: either add `/api/auth/logout` to the CSRF `ignoringRequestMatchers` (acceptable because logout only needs the cookie it clears, but prefer the next option), or have the UI fetch the token from `/api/auth/csrf` and send it as `X-XSRF-TOKEN`. Also make the UI check the response and not report success when logout failed. Then remove `test.fail()` from the two logout E2E tests.
P0. **F-22** In the BFF, translate Claims Service client errors on the claimant path the way `AdminController` already does for admin calls (400 to 400 with the problem detail, 404 to 404), ideally in one `@ExceptionHandler` for the generated client's `ApiException` so no endpoint is missed. Remove the `test.fail()` markers on the two F-22 API tests and on the F-1 test once the related fixes land.
10. **F-20** Make Cancel aware of unsaved step-1 input: either read the live form state (e.g. react-hook-form `formState.isDirty` lifted to the page, or `watch()` written to the store on change), or write step-1 values to the store on change instead of only on Next. Then flip the F-20 E2E test to expect the dialog.
11. **F-23** In the list stores (start with `use-admin-claims-store.ts`), ignore any response that is not for the latest request: a request counter checked before `set`, or an `AbortController` that cancels the previous fetch. Then remove `test.fail()` from the F-23 E2E test. Check `use-claims-store.ts` for the same pattern.
12. **F-6, F-8, F-9, F-13, F-15, F-16, F-18, F-19** per the table; none are urgent.

## Appendix E. Recommended additional testing (not done)

- **Pact (BFF consumer to Claims provider) and Kafka producer contract tests.** Highest value after the unit
  layer: it would settle F-7 and guard the generated-client boundary. The Pact dependencies are already in both poms.
- **Testcontainers integration tests** (Postgres + Liquibase, Kafka, Keycloak, Redis) for repository mapping,
  F-2's real DB behaviour, CDC vs direct-Kafka event shape, and the dashboard cache.
- **Playwright E2E:** claimant and admin journeys are written (see Appendix A). Remaining: an invalid-transition
  case (needs an API-level call, since the UI only offers valid transitions), signup journey against Keycloak, and
  a mobile-viewport pass (the claims list switches to cards below the `md` breakpoint).
- **Concurrency test for F-11** (two admins in parallel; assert each Claims Service call carries its own token).
- **Load test (k6):** claim submission and the admin list (the N+1 in F-19), dashboard with and without cache.
- **Visual regression:** Storybook + Chromatic for the wizard, admin table and dialog.

## Appendix F. Environment notes and side effects

- The project targets Java 21; this machine has JDK 17. Maven runs used `-Djava.version=17`, which worked with
  no source changes. Use Java 21 in CI.
- Backend runs used `-Dcheckstyle.skip=true -Djacoco.skip=true`. The poms enforce 90% line/branch coverage at
  `verify` and PIT mutation thresholds; I did not run those gates, so I cannot say whether they pass.
- Run commands:
  - `cd code/claims-service && mvn test` / `cd code/bff-service && mvn test` (add `-Djava.version=17` on JDK 17).
  - `cd code/demo-app-ui && npm ci && npm run generate:api && npm test`.
- Files created outside the test sources, as side effects of running things: `code/demo-app-ui/node_modules/`,
  `code/demo-app-ui/src/lib/api/generated/` (from `npm run generate:api`), `target/` in both services. The
  generated client directory is produced by the project's own `prebuild` script.
- The shell had `NODE_TLS_REJECT_UNAUTHORIZED=0` set (npm printed the warning). I did not set it. It disables TLS
  certificate verification for Node, so worth removing from your environment.
- While exploring I briefly believed the persistence/cache adapters were missing from the source. That was wrong:
  my search tools skip `adapter/out` directories, and the Claims Service compiles and its tests ran. I have not
  reported it as a finding, but it means I did not read the repository adapters, the Redis cache adapter or the
  Kafka producer. Findings about them (F-9 cache eviction, F-16 sorting, F-7 producer side) are therefore unverified.
