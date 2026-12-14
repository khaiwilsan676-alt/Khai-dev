# Zyora repository instructions for AI coding agents

## Non-negotiable preservation rules
- Fix root causes. Do not hide, remove, disable, stub, or silently bypass a feature to make a build or test pass.
- Preserve existing screens, navigation, API contracts, Firebase authentication, wallet/coin accounting, gifts, games, rooms, Socket.IO events, Redis behavior, MongoDB data, and owner-panel functionality unless the user explicitly requests a product change.
- Do not replace the active backend URL or Firebase project configuration based on guesses. Keep the current production configuration and existing single-source URL configuration intact.
- Do not introduce local caching or stale fallback data as a workaround for failed server reads. Preserve the established source of truth and realtime update behavior.
- Never modify production data, secrets, deployment settings, repository visibility, or branch protection from an automated workflow.
- Do not commit credentials, tokens, keystores, service-account JSON, or environment files.

## Required workflow for changes
1. Inspect the existing implementation and call sites before editing. Trace the data flow from UI to API/socket to database and back.
2. Identify the failing root cause and state which existing behavior must remain unchanged.
3. Make the smallest targeted change. Avoid broad rewrites and unrelated formatting.
4. Add or update a regression test that fails before the fix and passes after it.
5. Run relevant backend tests and Android compilation/tests where applicable.
6. Review the diff for accidental feature removal, API/event renames, auth changes, data loss, and unrelated edits.
7. Report changed files, root cause, tests actually run, and any checks that could not run. Never claim a test passed unless its result is available.

## Android rules
- Keep Kotlin/Jetpack Compose architecture and existing dependency versions unless a change is necessary and explained.
- Protect lifecycle correctness, stable keys, valid pager state, and finite layout/animation values. Do not pass NaN or infinite values into Compose layout calculations.
- Preserve support for minSdk 23 and optimize for lower-memory Android devices.
- Keep voice-room Socket.IO behavior intact unless the change is specifically about that behavior and is tested.

## Backend and data rules
- Preserve existing REST routes, request/response fields, Socket.IO event names/payloads, MongoDB collection/document shapes, and Redis key semantics.
- Treat wallet balances and gift/coin transactions as financial-like integrity data: never synthesize balances or use a display-only value as the authoritative balance.
- Add bounded timeouts, explicit error handling, and regression tests when fixing API reliability.
- Do not make destructive schema migrations or bulk data rewrites without explicit approval.

## Git and delivery
- Work on a feature branch and use a pull request for review; do not push experimental changes directly to main.
- Keep CI read-only apart from artifact upload. Never let CI auto-commit backend or application source changes.
- Keep generated APKs as workflow artifacts; do not commit build outputs.
