{
  description = "alles Android development environment";

  inputs = {
    nixpkgs.url = "github:NixOS/nixpkgs/nixos-unstable";
    android-nixpkgs = {
      url = "github:tadfisher/android-nixpkgs";
      inputs.nixpkgs.follows = "nixpkgs";
    };
    git-hooks = {
      url = "github:cachix/git-hooks.nix";
      inputs.nixpkgs.follows = "nixpkgs";
    };
    ci-workflows = {
      url = "github:pschmitt/ci-workflows";
      flake = false;
    };
  };

  outputs =
    {
      nixpkgs,
      android-nixpkgs,
      git-hooks,
      ci-workflows,
      ...
    }:
    let
      system = "x86_64-linux";
      pkgs = import nixpkgs {
        inherit system;
        config.allowUnfree = true;
      };
      androidEnv = import "${ci-workflows}/nix/devshells.nix" {
        inherit pkgs android-nixpkgs system;
        appName = "alles";
        buildToolsVersion = "37.0.0";
        platformVersion = "37-0";
        gitHooksLib = git-hooks.lib;
        screenshotsSystemImage = null;
        quickStart = ''
          echo "  just build                    # Debug APK on a remote build host"
        '';
      };
    in
    {
      devShells.${system} = androidEnv.devShells;
      checks.${system} = androidEnv.checks;
    };
}
