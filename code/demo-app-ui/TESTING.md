# Running the tests

The E2E and API tests run against the application's own Docker Compose stack. Nothing is mocked: they need the
real UI, BFF, Claims Service, Keycloak, Postgres, Redis and Kafka. The unit and component tests need no stack.

## 1. Prerequisites

| Tool | Version | Needed for |
|---|---|---|
| Docker (or Podman with `podman compose`) | Docker 24+ | the stack |
| Java (JDK) and Maven | 21, 3.9+ | building the service JARs; backend unit tests |
| Node.js | 20+ | UI tests, Playwright |

## 2. Start the stack

From this folder (`demo-app`). The scripts are the project's own (see README.md):

```bash
./start-infra.sh    # Postgres, Redis, Kafka, Keycloak, Kafka UI. Wait until the containers are healthy.
./start-app.sh      # builds the two JARs with Maven, then starts Claims Service, BFF and UI
```

First run takes a few minutes (image downloads and Maven). The apps compose file copies `target/*.jar` into the
images, so the JARs must be built first. `start-app.sh` does that. If you start the apps compose file by hand,
build them first:

```bash
mvn package "-Dmaven.test.skip=true" "-Dcheckstyle.skip" "-Dpmd.skip" -f code/claims-service/pom.xml
mvn package "-Dmaven.test.skip=true" "-Dcheckstyle.skip" "-Dpmd.skip" -f code/bff-service/pom.xml
docker compose -f docker-compose.infra.yml up -d
docker compose -f docker-compose.apps.yml up -d --build      # or: podman compose ...
```

Check it is up (the test run also checks this before it starts and says so if not):

| What | URL |
|---|---|
| UI | http://localhost:3001 |
| BFF health | http://localhost:8090/actuator/health (expect `"status":"UP"`) |

The tests log in with the seeded users from the README (`admin@demo.com`, `claimant@demo.com`).

## 3. Run the browser and API tests

```bash
cd code/demo-app-ui
npm ci
npx playwright install chromium      # once
npx playwright test
npx playwright show-report           # optional HTML report
```

**Expected result:** 64 passed, 2 skipped, 0 failed (66 tests). That is the last result I observed on my stack
before adding the stack pre-check and changing the browser default (below); re-run to confirm on yours.

Six of the passes are **expected failures**: tests that assert correct behaviour for a known defect and are marked so
the suite is green while the defect exists. To see those six as real failures:

```bash
SHOW_KNOWN_DEFECTS=1 npx playwright test                # PowerShell: $env:SHOW_KNOWN_DEFECTS = '1'
```

Expect exactly 6 failures (logout twice, illegal transition, future date, unknown claim, stale list overwrite).
They are described in TEST_STRATEGY.md, findings F-1, F-21, F-22 and F-23.

Settings (environment variables, all optional):

| Variable | Default | Purpose |
|---|---|---|
| `BASE_URL` | `http://localhost:3001` | where the UI is |
| `API_URL` | `http://localhost:8090` | where the BFF is (API tests) |
| `BROWSER_CHANNEL` | unset: bundled Chromium | use a browser already installed: `msedge` or `chrome` |
| `SHOW_KNOWN_DEFECTS` | off | `1` shows known defects as real failures |

## 4. Run the unit and component tests (no stack needed)

```bash
cd code/claims-service && mvn test          # add -Djava.version=17 on JDK 17
cd code/bff-service    && mvn test
cd code/demo-app-ui    && npm run generate:api && npm test
```

## 5. Notes and troubleshooting

- **Tests share one database and the seeded users.** Each test creates its own claim and finds it by a unique
  amount, so a non-empty database is fine, but runs leave data behind. For a clean slate: `./stop-app.sh && ./stop-infra.sh -v`.
- **"The application stack is not running"** is the pre-check failing: start the stack (section 2).
- **Behind a corporate proxy that inspects TLS**, `npx playwright install` can fail with
  `UNABLE_TO_GET_ISSUER_CERT_LOCALLY`. Use the Edge or Chrome already on the machine instead:
  `BROWSER_CHANNEL=msedge npx playwright test` (PowerShell: `$env:BROWSER_CHANNEL = 'msedge'`).
- **PowerShell blocks `npx.ps1`:** call `npx.cmd` and `npm.cmd` instead.
- **Podman** works in place of Docker; the tests only need the ports above.
- **Not covered:** Pact, Testcontainers, k6 and visual regression (see TEST_STRATEGY.md).
