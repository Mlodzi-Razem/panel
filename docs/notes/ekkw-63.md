# e-KKW 63 — integration candidate (local verification required)

Base: upstream archive commit `3889788c103dc254339eaf3af3f8611068293402`.
Local ancestor: `12497fd22fa2623e1235b971decbfd446f6a1993` plus e-KKW patches 56–62.

## Integration choices

- Preserve upstream election protocol PDF, roll preview and historical electoral-rights calculation, fixed three trustees / threshold two, Belenios synchronization, private credential secrecy checks and notifications.
- Preserve e-KKW requests, public portal, candidate/lantern workflow, key confirmations, schedule, parity, leave and graphics.
- Require all three trustees' individual key-storage confirmations in addition to cryptographic readiness, ready credentials and upstream credential-secrecy check before validation. Keep upstream `SETUP_AWAITING_PARTICIPANTS` response; refresh the admin view after that expected response.
- Keep upstream election notification defaults. Native candidacy-submission event handles notification; avoid a duplicate e-KKW submission notification. Keep legacy enum for existing stored notifications.
- Show native voting URL and protocol download in portal only if the native detail endpoint permits access; no voting link before verified setup. Existing PDF endpoint authorization remains in place.
- Use roll date as the day of assessment, not the current day at the time of freezing. No modification of the upstream dues rule.
- Keep the existing default schedule proposal and existing organ incompatibility rules. These require separate policy decisions if they need adjustment.
- No new migration; migrations 56, 57, 58, 59, 61 match e-KKW 62 byte-for-byte.

## Local verification performed

- Reconstructed ancestor + patches 56–62 from archived source.
- Three-way merge: resolved eight conflicting files.
- Parsed changed TypeScript/TSX and Java source files; checked whitespace with git diff --check.
- Ran eight isolated JS assertions for schedule proposals including DST, time choices, parity and graphics.
- Adapted Belenios integration tests to require confirmations, preserve secrecy rejection and keep native synchronization tests. Not executed here.
- Full Java/Maven (JDK 25), Next.js typechecking/build, PostgreSQL and Belenios integration tests must run in local dev/CI before merge. No deployment or production DB actions performed.

## Local test checklist

1. Confirm successful Java build, frontend npm ci / npx tsc --noEmit and startup; validate Flyway history.
2. Run ElectionBeleniosTest, ElectionsApiTest, ElectionServiceTest, ElectionNotificationsTest and protocol/roll tests; then full CI test suite.
3. On a copied dev DB, test the full process from request to published results and protocol.
4. Confirm a pending candidacy's accepted lantern remains private until candidacy acceptance. Check rejected/withdrawn cases.
5. Check native eligibility and roll preview incl future roll date, arrears and district scope. Verify vote link not shown to an unauthorized voter.
6. Verify exactly three trustees, own task links, all confirmations, refusal for downloaded private credentials, 2-of-3 tally, synchronized election states and PDF protocol.
7. Do not enable development authentication or fake accounts outside local dev. No commit/push/deploy until tests pass and maintainers review.
