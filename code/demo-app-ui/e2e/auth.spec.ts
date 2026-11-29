import { browserCookieNames, sessionCookiesAmong } from './support/api';
import { ENDPOINTS, NAV_LABEL, ROUTES, SESSION_COOKIES, WRONG_PASSWORD } from './support/constants';
import { expect, test } from './support/fixtures';
import { markKnownDefect } from './support/known-defects';
import { USERS } from './support/users';

const F21_REASON = 'F-21: logout is blocked by CSRF (403), so the session cookies survive';

/** The login URL the middleware sends an unauthenticated visitor to. */
const loginRedirectFor = (route: string) => new RegExp(`${ROUTES.login}\\?redirect=${encodeURIComponent(route)}`);

test.describe('Login page', () => {
  test('renders the form and a sign-up link', async ({ app }) => {
    await app.login.goto();
    await expect(app.login.heading).toBeVisible();
    await expect(app.login.email).toBeVisible();
    await expect(app.login.password).toBeVisible();
    await expect(app.login.signUpLink).toBeVisible();
  });

  test('a wrong password shows an inline error and stays on the login page', async ({ app }) => {
    await app.login.goto();
    await app.login.submitCredentials(USERS.claimant.email, WRONG_PASSWORD);

    await expect(app.login.errorAlert('Invalid email or password')).toBeVisible();
    await expect(app.page).toHaveURL(new RegExp(ROUTES.login));
  });

  test('a malformed email is rejected client-side before any request is sent', async ({ app }) => {
    let loginRequests = 0;
    await app.page.route(`**${ENDPOINTS.login}`, (route) => {
      loginRequests += 1;
      return route.continue();
    });

    await app.login.goto();
    await app.login.submitCredentials('not-an-email', 'whatever');

    await expect(app.page.getByText('Invalid email format')).toBeVisible();
    expect(loginRequests).toBe(0);
  });

  test('an empty password is rejected client-side', async ({ app }) => {
    await app.login.goto();
    await app.login.submitCredentials(USERS.claimant.email);
    await expect(app.page.getByText('Password is required')).toBeVisible();
  });

  test('the password can be revealed and hidden again', async ({ app }) => {
    await app.login.goto();
    await app.login.password.fill('Secret123!');
    await expect(app.login.password).toHaveAttribute('type', 'password');

    await app.login.showPasswordButton.click();
    await expect(app.login.password).toHaveAttribute('type', 'text');

    await app.login.hidePasswordButton.click();
    await expect(app.login.password).toHaveAttribute('type', 'password');
  });
});

test.describe('Role-based landing and navigation', () => {
  test('a claimant lands on My Claims', async ({ app }) => {
    await app.login.loginAs('claimant');
    await expect(app.claims.heading).toBeVisible();
  });

  test('a claimant sees claimant navigation and no admin navigation', async ({ app }) => {
    await app.login.loginAs('claimant');
    await expect(app.header.navButton(NAV_LABEL.myClaims)).toBeVisible();
    await expect(app.header.navButton(NAV_LABEL.dashboard)).toHaveCount(0);
    await expect(app.header.navButton(NAV_LABEL.users)).toHaveCount(0);
  });

  test('an admin sees admin navigation', async ({ app }) => {
    await app.login.loginAs('admin');
    await expect(app.header.navButton(NAV_LABEL.dashboard)).toBeVisible();
    await expect(app.header.navButton(NAV_LABEL.adminClaims)).toBeVisible();
    await expect(app.header.navButton(NAV_LABEL.users)).toBeVisible();
  });
});

test.describe('Route protection', () => {
  for (const route of [ROUTES.claims, ROUTES.adminDashboard]) {
    test(`an unauthenticated visit to ${route} redirects to login and remembers the route`, async ({ app }) => {
      await app.page.goto(route);
      await expect(app.page).toHaveURL(loginRedirectFor(route));
    });
  }
});

test.describe('Logout', () => {
  // F-21: POST /api/auth/logout is rejected with 403 (CSRF), so the cookies are never cleared. Both
  // tests assert the CORRECT behaviour and are expected to fail until F-21 is fixed; then remove
  // markKnownDefect() and they become the regression guard.
  test('logout returns to login and protects routes again', async ({ app }) => {
    markKnownDefect(F21_REASON);
    await app.login.loginAs('claimant');
    await app.header.logout();
    await expect(app.page).toHaveURL(new RegExp(ROUTES.login));

    await app.page.goto(ROUTES.claims);
    await expect(app.page).toHaveURL(new RegExp(ROUTES.login));
  });

  // Diagnostic behind the test above: it pinpoints which link of the chain breaks.
  test('logout clears both session cookies', async ({ app, context }) => {
    markKnownDefect(F21_REASON);
    await app.login.loginAs('claimant');
    expect(sessionCookiesAmong(await browserCookieNames(context))).toEqual([...SESSION_COOKIES]);

    const logoutCall = app.page.waitForResponse(
      (response) => response.url().includes(ENDPOINTS.logout) && response.request().method() === 'POST',
    );
    await app.header.logout();
    const logout = await logoutCall;
    const setCookies = (await logout.headersArray())
      .filter((header) => header.name.toLowerCase() === 'set-cookie')
      .map((header) => header.value);
    await expect(app.page).toHaveURL(new RegExp(ROUTES.login));

    // 1) Did the server accept the logout? (If not, it never reached the code that clears cookies.)
    expect(logout.status(), `POST ${logout.url()} -> Set-Cookie: ${JSON.stringify(setCookies)}`).toBeLessThan(300);
    // 2) Did it tell the browser to drop each session cookie?
    for (const name of SESSION_COOKIES) {
      expect(setCookies.some((cookie) => cookie.startsWith(`${name}=`) && /Max-Age=0/i.test(cookie)), name).toBe(true);
    }
    // 3) Did the browser actually drop them?
    expect(sessionCookiesAmong(await browserCookieNames(context))).toEqual([]);
  });
});

test.describe('Sign-up page', () => {
  test('enforces the password policy', async ({ app }) => {
    await app.signup.goto();
    await app.signup.password.fill('short');
    await app.signup.submit.click();

    await expect(app.page.getByText('Password must be at least 8 characters')).toBeVisible();
  });
});
