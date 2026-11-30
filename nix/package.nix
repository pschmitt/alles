# alles-server, built with crane: the dependency crates are their own
# derivation (`cargoArtifacts`), so a change to our sources recompiles only
# this crate. fmt, Clippy and tests are separate checks on the same artifacts.
{
  lib,
  cacert,
  craneLib,
  imagemagick,
  makeWrapper,
  poppler-utils,
}:

let
  src = lib.fileset.toSource {
    root = ../.;
    fileset = lib.fileset.unions [
      ../Cargo.toml
      ../Cargo.lock
      ../src
      ../migrations
      ../examples
      ../web
      ../assets/icon.svg
      ../android/app/src/main/res/drawable-nodpi/hermes.png
      ../android/app/src/main/res/font/bricolage_grotesque.ttf
      ../android/app/src/main/res/font/inter.ttf
    ];
  };

  commonArgs = {
    inherit src;
    pname = "alles-server";
    version = (lib.importTOML ../Cargo.toml).package.version;
    strictDeps = true;
  };

  cargoArtifacts = craneLib.buildDepsOnly commonArgs;

  package = craneLib.buildPackage (
    commonArgs
    // {
      inherit cargoArtifacts;
      doCheck = false;
      nativeBuildInputs = [ makeWrapper ];
      postInstall = ''
        wrapProgram "$out/bin/alles-server" --prefix PATH : ${
          lib.makeBinPath [
            poppler-utils
            imagemagick
          ]
        }
      '';
      meta = {
        description = "Server for the alles app";
        homepage = "https://github.com/pschmitt/alles";
        license = lib.licenses.gpl3Only;
        mainProgram = "alles-server";
        platforms = lib.platforms.linux;
      };
    }
  );
in
{
  inherit package cargoArtifacts;

  checks = {
    rust-fmt = craneLib.cargoFmt { inherit src; };
    rust-clippy = craneLib.cargoClippy (
      commonArgs
      // {
        inherit cargoArtifacts;
        cargoClippyExtraArgs = "--all-targets -- -D warnings";
      }
    );
    # reqwest's rustls verifier reads the system roots, and the sandbox has
    # none: without a bundle, every test that builds a client fails.
    rust-test = craneLib.cargoTest (
      commonArgs
      // {
        inherit cargoArtifacts;
        SSL_CERT_FILE = "${cacert}/etc/ssl/certs/ca-bundle.crt";
      }
    );
  };
}
