# Zyora Rust Owner Service (safe migration phase 1)

This crate is an isolated Rust implementation of the existing Owner Panel authentication endpoints only:

- `POST /api/owner/login`
- `POST /api/owner/verify`
- `GET /health`

It preserves the current Node service's HMAC-SHA256 token wire format, base64url encoding, `role: "owner"`, millisecond expiry, 12-hour lifetime, response fields, and HTTP status/error messages.

## Safety boundary

**This service is not wired into the live Owner Panel and must not replace the existing Node backend yet.** The current Owner Panel has additional REST handlers, Socket.IO authorization/events, MongoDB operations, media storage, and Redis behavior. Those remain on the existing Node service. Do not change the frontend API base URL, DNS, Render production service, or existing environment variables as part of this phase.

Deploy only as a separate staging service after CI tests pass. Keep the existing Node endpoints authoritative until every route and Socket.IO event has an equivalent implementation and compatibility tests. Do not point production traffic at this crate yet.

## Environment

- `PORT` (optional; defaults to 10000)
- `OWNER_PANEL_EMAIL`
- `OWNER_PANEL_PASSWORD`
- `OWNER_PANEL_SESSION_SECRET` (required, at least 32 bytes; must be exactly the same secret as the existing Node service to validate existing sessions)

Never commit real credentials or secrets.

## Local verification

```sh
cargo fmt --check
cargo test --locked
cargo clippy --all-targets --all-features -- -D warnings
```

The repository's lockfile should be generated and committed by CI or a Rust toolchain before a reproducible production build is considered complete.
