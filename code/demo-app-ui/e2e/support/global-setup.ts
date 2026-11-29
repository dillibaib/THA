/**
 * Runs once before the suite. The E2E and API tests need the Docker Compose stack to be up
 * (docker-compose.infra.yml, then docker-compose.apps.yml); this turns "stack not running" into one
 * clear message instead of dozens of confusing failures.
 */
const BASE_URL = process.env.BASE_URL ?? 'http://localhost:3001';
const API_URL = process.env.API_URL ?? 'http://localhost:8090';
const CHECK_TIMEOUT_MS = 5_000;

const REQUIRED = [
  { name: 'UI', url: BASE_URL, hint: 'the "ui" container (port 3001)' },
  { name: 'BFF health', url: `${API_URL}/actuator/health`, hint: 'the "bff-service" container (port 8090)' },
] as const;

async function reachable(url: string): Promise<string | null> {
  try {
    const response = await fetch(url, { signal: AbortSignal.timeout(CHECK_TIMEOUT_MS) });
    // Any answer below 500 means the service is up; a redirect or 401 is fine for this purpose.
    return response.status < 500 ? null : `answered HTTP ${response.status}`;
  } catch (error) {
    return error instanceof Error ? error.message : String(error);
  }
}

export default async function globalSetup(): Promise<void> {
  const problems: string[] = [];
  for (const { name, url, hint } of REQUIRED) {
    const problem = await reachable(url);
    if (problem) problems.push(`  - ${name} at ${url} is not reachable (${problem}). Check ${hint}.`);
  }

  if (problems.length > 0) {
    throw new Error(
      [
        'The application stack is not running, so the tests cannot start.',
        ...problems,
        'Start it first (see TESTING.md): infra, wait until healthy, then apps.',
      ].join('\n'),
    );
  }
}
