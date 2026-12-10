# Repository guidelines

alles is two programs in one repository:

- `src/`, `migrations/`: `alles-server`, Rust (axum, tokio, sqlx/SQLite,
  openidconnect, web-push-native). Entry point `src/main.rs`; one module per
  concern (`auth/`, `connectors/`, `snapshot.rs`, `actions.rs`, `chat.rs`,
  `push.rs`, `events.rs`).
- `android/`: the app, Kotlin and Jetpack Compose, its own Gradle project and
  `flake.nix` (dev shell from `pschmitt/ci-workflows` `nix/devshells.nix`).

## Rules

- No heavy builds on workstations: run cargo, Gradle and `nix flake check` on
  a build host or let CI/Circus do it.
- Keep the Android app and the web app in step: a feature, setting or flow
  added to one goes into the other in the same change (or the commit says why
  it cannot), with matching names and wording. Platform-only capabilities,
  such as Shizuku updates or the Quick Settings tile, are the exception.
- Every rollout that ships a new Android APK must update both enrolled phones.
  Wait for the signed release matching the shipped revision, verify its published
  checksum, claim both devices in Concord, install in place, and verify the
  installed build on each phone. Wait for any conflicting device claim to clear
  before installing. Include both phones in the rollout result.
- Server JSON is camelCase; the TOML config is snake_case. Keep
  `android/app/src/main/java/dev/pschmitt/alles/net/Models.kt` in step with
  the server's response types.
- Files the server embeds with `include_bytes!` (web assets, fonts, icons)
  must also be listed in the `fileset` of `nix/package.nix`, or the Nix build
  fails while `cargo build` in a checkout still works.
- Impersonation is the admin acting as that user with full access: every tab,
  file, setting and live update works exactly as for the user. Never hide,
  refuse or degrade a feature for an impersonating admin. Only what is tied
  to the admin's own device stays out: push registration, launcher shortcuts,
  crash reports and app updates.
- Credentials are file paths in the config (`*_file`), never inline values,
  never logged, never in this repository.
- The outbox contract (client UUIDs, stored outcomes, `done`/`failed`/
  `expired`, 502 for transient upstream errors) is documented in
  `docs/sync.md`; change both sides together.
- Nix: `nixfmt`, `statix check`, `deadnix`. Rust: `cargo fmt`,
  `cargo clippy --all-targets -- -D warnings`. Kotlin: `ktfmt --kotlinlang-style`.
- `hydraJobs` feed Circus (x86_64 and aarch64). The KVM module test runs on
  x86_64 only.
- README and docs follow the layout in `README.md`; update the Features list
  and the docs table with any feature change.
