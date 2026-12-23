{
  description = "alles - one bold app for home, tasks and Hermes (Rust server)";

  inputs = {
    nixpkgs.url = "github:NixOS/nixpkgs/nixos-unstable";
    flake-utils.url = "github:numtide/flake-utils";
    # Dependency crates build as their own cached derivation (nix/package.nix).
    crane.url = "github:ipetkov/crane";
    pre-commit-hooks = {
      url = "github:cachix/git-hooks.nix";
      inputs.nixpkgs.follows = "nixpkgs";
    };
  };

  outputs =
    {
      self,
      nixpkgs,
      flake-utils,
      crane,
      pre-commit-hooks,
    }:
    let
      eachSystem = flake-utils.lib.eachSystem [ "x86_64-linux" "aarch64-linux" ] (
        system:
        let
          pkgs = nixpkgs.legacyPackages.${system};
          server = pkgs.callPackage ./nix/package.nix { craneLib = crane.mkLib pkgs; };

          pre-commit-check = pre-commit-hooks.lib.${system}.run {
            src = ./.;
            hooks = {
              nixfmt.enable = true;
              statix.enable = true;
              deadnix.enable = true;
              rustfmt.enable = true;
              ktfmt = {
                enable = true;
                name = "ktfmt";
                entry = "${pkgs.ktfmt}/bin/ktfmt --kotlinlang-style";
                files = "^android/.*\\.kts?$";
              };
            };
          };
        in
        {
          packages = {
            default = server.package;
            alles-server = server.package;
          };

          apps.default = {
            type = "app";
            program = "${server.package}/bin/alles-server";
            meta.description = "Run the alles server";
          };

          devShells.default = pkgs.mkShell {
            packages = with pkgs; [
              cargo
              cargo-audit
              clippy
              just
              ktfmt
              nixfmt
              rust-analyzer
              rustc
              rustfmt
              sqlite
              statix
            ];
            inherit (pre-commit-check) shellHook;
          };

          checks = {
            build = server.package;
            inherit pre-commit-check;
            web-test = pkgs.runCommand "alles-web-test" { nativeBuildInputs = [ pkgs.nodejs ]; } ''
              node --test ${./web}/tests/outbox.test.mjs
              touch "$out"
            '';
          }
          // server.checks
          # The module test needs KVM; it runs on the x86_64 lane only.
          // pkgs.lib.optionalAttrs (system == "x86_64-linux") {
            module = import ./nix/tests/module.nix {
              inherit pkgs;
              module = self.nixosModules.default;
              inherit (server) package;
            };
          };
        }
      );
    in
    eachSystem
    // {
      # Circus builds these (x86_64 and native aarch64 jobsets). The KVM
      # module test is excluded from aarch64.
      hydraJobs = nixpkgs.lib.genAttrs [ "x86_64-linux" "aarch64-linux" ] (system: {
        packages = self.packages.${system};
        checks = builtins.removeAttrs self.checks.${system} [ "module" ];
      });

      nixosModules.default = import ./nix/module.nix { inherit self; };
      nixosModules.alles = self.nixosModules.default;
    };
}
