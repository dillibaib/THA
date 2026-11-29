/** The users seeded by the demo stack (see README). */
export const USERS = {
  admin: { email: 'admin@demo.com', password: 'Admin123!', landing: /\/admin\/dashboard/ },
  claimant: { email: 'claimant@demo.com', password: 'Claimant123!', landing: /\/claims$/ },
} as const;

export type Role = keyof typeof USERS;
