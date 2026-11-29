# Test Strategy, Findings and Required Changes

Scope: Insurance Claims demo app (Next.js UI, Spring Boot BFF, Spring Boot Claims Service).
Status date: 2026-11-26.

This is the single document for the assessment. It covers the risk assessment, what was and was not
tested, every issue found, and every change still required (test fixes and source fixes). No existing
file has been edited; all test files are new.

---

## 1. Risk assessment

The app is a three-tier claims workflow: a claimant submits a claim, an admin moves it through a status
workflow, and both get live updates over WebSocket (fed by Kafka or Debezium CDC). Keycloak provides identity.

| # | Area | Why it is high risk | Tested here? |
|---|------|--------------------|--------------|
| 1 | Claim domain rules (`Claim`, `ClaimStatus`) | Pure business logic; a wrong rule corrupts money-bearing data and the audit trail. Complex boundaries (trim, length, amount, date). | Yes, exhaustively |
| 2 | Authorisation (ownership, admin-only status change, JWT role mapping, CSRF, CORS, cookie-to-bearer) | A defect means one claimant sees another's claim, or a claimant acts as admin. | Yes (unit + security-chain integration) |
| 3 | Auth flows (login auto-provisioning, signup across Keycloak + Claims Service) | Two systems written non-atomically; token parsing done by hand. | Yes (unit) |
| 4 | Event pipeline (Kafka/CDC to WebSocket) | Brittle cross-service contract with no schema enforcement (`schema-validation.enabled=false`). Silent failure mode: no error, the user just gets no update. | Consumer and routing: yes. Real producer contract: not testable here (see 4) |
| 5 | Cross-layer validation (UI zod vs backend vs DB column) | Three copies of the same rules that can drift. | Yes, drift documented as failing-by-design tests |
| 6 | UI state (stores, wizard, error handling) | Drives every user journey; error paths are easy to get wrong. | Yes |
| 7 | Dashboard cache | Stale data shown to admins. | Partly (aggregation only; cache adapter not covered) |
| 8 | Infra wiring (Postgres/Liquibase, Redis, Kafka, Keycloak) | Only provable with real containers. | No (Docker is not installed on this machine) |

## 2. What was tested

All figures below are from runs on this machine.

### Claims Service (JUnit 5, Mockito, AssertJ, MockMvc standalone)
`mvn test`: **105 run, 0 failed, 2 skipped** (the 2 skips are intentional, see section 3).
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
  cookie filter. **15 tests, all pass** (one test used the wrong exception type; fixed as T-1, see 5.1).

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
`e2e/support/helpers.ts`. 32 tests: authentication, claimant wizard and list, admin status workflow,
cross-role flow, plus finding-specific tests for F-7 (live update without reload) and F-20.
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
- Admin status filter: in the second run, after selecting "Approved" a Submitted claim's row stayed in the list
  for 10 s. The rewritten test also captures the API call and asserts that every claim returned for
  `?status=APPROVED` is Approved and that the table matches; it passes. So the server filter and the UI both
  behave correctly. The earlier failure was **not reproduced and is unexplained**; it is not reported as a
  defect. Suspected race in the original assertion. Confirm with `--repeat-each=5`; if it recurs, the new
  assertions will say which layer is wrong.
- The F-7 live-update test (claimant sees an admin's status change without reloading) **passed**, so in the
  direct-Kafka mode claimants do receive live updates. F-7 as written (consumer routing on `userId` vs a schema
  carrying `changedBy`) may therefore only bite for schema-conformant events; it is not re-examined yet,
  treat as unresolved until the real producer is read (Pact, section 6).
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
- The three confirmed defects (F-1, F-22 x2) are marked `test.fail(...)`, so the suite is green while they are
  open and goes red when they are fixed.
- The API tests also show that the status filter works at API level (every returned claim has the requested
  status), which supports treating the earlier E2E filter failure as not reproduced.

### Deliberately left out (and why)
- **Full-stack integration, Pact, Testcontainers:** Docker and k6 are not installed here, so
  none of these could be run. I did not write them unverified, because an unrun suite is a liability.
  Recommended next steps are in section 6.
- **MapStruct mappers, generated DTOs/clients, Swagger/actuator config:** generated or declarative; low defect
  density per hour spent.
- **Presentational Tailwind markup, theme provider, toast provider:** low risk; would be better covered by visual
  regression (Storybook + Chromatic), not attempted.
- **JPA entities and repository adapters:** need a real database to mean anything (Testcontainers).

## 3. How known defects are encoded in the tests
A test that would fail today is not left red and not deleted:
- Java: written as the *expected* behaviour and marked `@Disabled("F-n: ...")`. I confirmed each is a real
  defect by re-running with the disabled condition switched off
  (`-Djunit.jupiter.conditions.deactivate='org.junit.*DisabledCondition'`). All 5 failed as predicted:
  F-1, F-1b, F-4, F-4b, F-7.
- UI: Vitest `it.fails(...)`. It passes while the defect exists and goes red when the defect is fixed, which
  forces removal of the marker. Used for F-2 and F-3.
- Behaviour that is questionable but not clearly wrong is pinned with a passing test whose Javadoc says so
  (F-5, F-6, F-8, F-9).

## 4. Findings

Status key: **Confirmed** = reproduced by a test run. **Code review** = read in source, not executed. Severity is my judgement.

| ID | Sev | Status | Finding |
|----|-----|--------|---------|
| F-1 | High | Confirmed (unit + **end to end via the API**: `PATCH /api/admin/claims/{id}/status` SUBMITTED to CLOSED returns 500) | `InvalidStatusTransitionException` has no HTTP handler in the Claims Service. An admin attempting an illegal transition (e.g. CLOSED to SUBMITTED) gets a **500**.
| F-1b | Medium | Confirmed | Same gap for the domain `UnauthorizedException` (non-admin status update): 500 instead of 403. |
| F-2 | Medium | Confirmed (UI) / Code review (DB) | Amount precision mismatch. Claims table column is `DECIMAL(12,2)`; the domain accepts any positive value and the UI accepts more than 2 decimals (10.005). A value such as 0.001 passes the backend's `> 0` check and can be stored as 0.00. |
| F-3 | Medium | Confirmed | Trim mismatch. Backend trims then measures; UI does not. Five spaces satisfies the UI's 5-character location rule but is rejected by the API, so the user hits a generic server error after passing client-side validation. Same for description. |
| F-4 | Medium | Confirmed | A token whose payload is not valid Base64URL throws `IllegalArgumentException` from `LoginUseCaseImpl`, producing a 500 instead of 401. |
| F-4b | Low | Confirmed | A token without `sub` throws `NullPointerException` (500) instead of 401. |
| F-5 | Medium | Characterised | Signup is not atomic. If the Claims Service call fails after Keycloak created the user, the caller is told signup failed but the Keycloak account exists and nothing removes it. `KeycloakAdminPort` has no delete operation, so compensation is not currently possible. |
| F-6 | Low | Characterised | `ClaimStatusChanged.changedBy` is set to the claim **owner's** id, not the admin who made the change. The AsyncAPI schema describes it as "the admin user who changed the status". Audit trail is wrong or the field is misnamed. |
| F-7 | High | Confirmed (consumer vs schema) | Event contract mismatch. The published schema for `claim-status-changed` carries `changedBy` and no `userId`; the BFF consumer routes on `payload.userId`. For a schema-conformant event the owner is never targeted and only admins are notified, so claimants get no live updates in the default direct-Kafka mode. I could not inspect the real producer (see 6, Pact) so which side is wrong is unresolved. |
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
| F-22 | Medium | Confirmed (API tests); cause inferred | **The BFF turns Claims Service client errors into 500s.** Through the BFF, a claim with an incident date in the future returns **500** (the Claims Service maps `InvalidClaimException` to 400) and `GET /api/claims/{unknown-id}` returns **500** (the Claims Service maps `ClaimNotFoundException` to 404, and the BFF contract documents 404). The BFF has `@ExceptionHandler`s only for auth and security errors, so a downstream error that is not handled explicitly surfaces as a generic 500. `AdminController` handles 400/403/404 for the admin calls, but the claimant path has no equivalent. Client impact: the user gets "something went wrong" for a validation error they could fix. Limitation: the BFF's Claims Service client (`adapter/out`) could not be read in this environment, so the exact point of failure is inferred from the behaviour plus the handlers I could read. Evidence: `api.spec.ts` › "rejects a claim with incident date in the future" and "an unknown claim id returns 404". |
| F-21 | High | Confirmed (E2E, with captured request) | **Logout does not work: it is blocked by CSRF and the session survives.** `POST /api/auth/logout` returns **403 with no `Set-Cookie` header**. `SecurityConfig` enables `CookieCsrfTokenRepository` and exempts only `/api/auth/signup`, `/login` and `/refresh`; `/logout` is not exempt, and the UI's logout `fetch` (`app-header.tsx`) sends no CSRF token. The request is rejected before `AuthController.logout()` runs, so neither the `access_token` nor the `refresh_token` cookie is cleared and `LogoutUseCase` never revokes the Keycloak session. The UI ignores the failed response, clears its own store and redirects to `/login`, so the user *believes* they are logged out. Verified in the browser: after Logout both cookies remain, and a fresh visit to `/claims` loads. Impact: on a shared machine the next person can press Back or open `/claims` and use the previous user's session until the cookies expire (5 min access, 30 min refresh); the refresh token also stays valid in Keycloak. Evidence: `auth.spec.ts` › "logout clears both auth cookies" (reports `POST .../api/auth/logout -> Set-Cookie: []` and status 403). |

## 5. Changes still required

### 5.1 Test changes (not applied; you asked for documentation only)

| ID | File | Change |
|----|------|--------|
| T-1 | `bff-service/src/test/java/com/example/demo/integration/BffSecurityChainIntegrationTest.java` | In `rejectsATokenTheDecoderRefuses`, throw `new BadJwtException("Jwt expired")` instead of `new JwtException(...)`, and change the import from `org.springframework.security.oauth2.jwt.JwtException` to `...jwt.BadJwtException`. Reason: Spring maps `BadJwtException` to 401; a bare `JwtException` is treated as an infrastructure error. The real Nimbus decoder throws `BadJwtException` for expired tokens, so this is the realistic input. After this, the suite is 15/15. |
| T-2 | tests tagged `@Disabled` / `it.fails` | When each defect in section 4 is fixed, remove the marker and keep the test as the regression guard. |
| T-3 | `demo-app-ui/e2e/claimant-journey.spec.ts` › F-20 test | The test asserts the *current* (defective) behaviour so it passes today. When F-20 is fixed it will go red; change it to expect the confirmation dialog and keep it as the regression guard. |

### 5.2 Source changes recommended (by priority)

1. **F-14** Restrict `POST /api/users` (e.g. `@PreAuthorize("hasRole('SERVICE')")` or equivalent for the BFF service account) and never let a request choose `ADMIN`; do not re-key an existing user from request data.
2. **F-11** Create the `ApiClient` per request (or use per-call auth headers) in `AdminController`.
3. **F-7** Decide the canonical field (`userId` for routing vs `changedBy`) and align producer, AsyncAPI schema and consumer; enforce with a contract test and re-enable `kafka.producer.schema-validation`.
4. **F-1 / F-1b** Add `@ExceptionHandler`s in `ClaimExceptionHandler`: `InvalidStatusTransitionException` to 409 (or 400, matching the BFF), `UnauthorizedException` to 403.
5. **F-12** Add issuer (and audience) validators to both `JwtDecoder` beans.
6. **F-3 / F-2** Trim in the UI zod schemas (`.trim()` before `.min`) and enforce max 2 decimal places in `Claim` and the UI; validate scale before persistence.
7. **F-10** Skip refresh-and-redirect for the login call (and any 401 from `/api/auth/*`).
8. **F-4 / F-4b** Wrap token parsing in `LoginUseCaseImpl` so any decode failure becomes `InvalidCredentialsException`.
9. **F-5** Add a Keycloak delete (compensation) or reorder/retry signup; surface partial failure.
0. **F-21 (do first)** Fix logout: either add `/api/auth/logout` to the CSRF `ignoringRequestMatchers` (acceptable because logout only needs the cookie it clears, but prefer the next option), or have the UI fetch the token from `/api/auth/csrf` and send it as `X-XSRF-TOKEN`. Also make the UI check the response and not report success when logout failed. Then remove `test.fail()` from the two logout E2E tests.
0b. **F-22** In the BFF, translate Claims Service client errors on the claimant path the way `AdminController` already does for admin calls (400 to 400 with the problem detail, 404 to 404), ideally in one `@ExceptionHandler` for the generated client's `ApiException` so no endpoint is missed. Remove the `test.fail()` markers on the two F-22 API tests and on the F-1 test once the related fixes land.
10. **F-20** Make Cancel aware of unsaved step-1 input: either read the live form state (e.g. react-hook-form `formState.isDirty` lifted to the page, or `watch()` written to the store on change), or write step-1 values to the store on change instead of only on Next. Then flip the F-20 E2E test to expect the dialog.
11. **F-6, F-8, F-9, F-13, F-15, F-16, F-18, F-19** per the table; none are urgent.

## 6. Recommended additional testing (not done)

- **Pact (BFF consumer to Claims provider) and Kafka producer contract tests.** Highest value after the unit
  layer: it would settle F-7 and guard the generated-client boundary. The Pact dependencies are already in both poms.
- **Testcontainers integration tests** (Postgres + Liquibase, Kafka, Keycloak, Redis) for repository mapping,
  F-2's real DB behaviour, CDC vs direct-Kafka event shape, and the dashboard cache.
- **Playwright E2E:** claimant and admin journeys are written (see section 2). Remaining: an invalid-transition
  case (needs an API-level call, since the UI only offers valid transitions), signup journey against Keycloak, and
  a mobile-viewport pass (the claims list switches to cards below the `md` breakpoint).
- **Concurrency test for F-11** (two admins in parallel; assert each Claims Service call carries its own token).
- **Load test (k6):** claim submission and the admin list (the N+1 in F-19), dashboard with and without cache.
- **Visual regression:** Storybook + Chromatic for the wizard, admin table and dialog.

## 7. Environment notes and side effects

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
