# alles task runner. Heavy work (cargo, Gradle, Nix builds) runs on a build
# host or CI, never on a workstation; see AGENTS.md.

default:
  @just --list

# Validate a server configuration file
check-config config="examples/config.toml":
  cargo run -- -c {{ config }} check-config

# Format Rust, Nix and Kotlin
fmt:
  cargo fmt
  nixfmt flake.nix nix/*.nix nix/tests/*.nix android/flake.nix
  ktfmt --kotlinlang-style $(git ls-files 'android/*.kt' 'android/*.kts')

# Lint like CI does
lint:
  cargo clippy --all-targets -- -D warnings
  statix check

# Run the server and web tests
test:
  cargo test
  node --test web/tests/*.mjs

# Debug APK (inside android/'s dev shell)
apk:
  cd android && ./gradlew :app:assembleDebug
