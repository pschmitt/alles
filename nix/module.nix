{ self }:
{
  config,
  lib,
  pkgs,
  ...
}:
let
  cfg = config.services.alles;
  settingsFormat = pkgs.formats.toml { };
  configFile = settingsFormat.generate "alles.toml" cfg.settings;
  uploadDirectory = "/var/lib/alles-hermes-uploads";
  uploadGroup = "alles-hermes-uploads";
  proxy = {
    proxyPass = "http://${cfg.settings.listen}";
    recommendedProxySettings = true;
    extraConfig = ''
      # Server-sent events (live updates, chat replies): no buffering.
      proxy_buffering off;
      proxy_read_timeout 1h;
      error_page 502 503 504 /_alles/unavailable.html;
    '';
  };
in
{
  options.services.alles = {
    enable = lib.mkEnableOption "the alles server";

    package = lib.mkOption {
      type = lib.types.package;
      default = self.packages.${pkgs.stdenv.hostPlatform.system}.alles-server;
      defaultText = lib.literalExpression "alles.packages.\${system}.alles-server";
      description = "The alles-server package.";
    };

    settings = lib.mkOption {
      inherit (settingsFormat) type;
      default = { };
      description = ''
        alles-server configuration (see `examples/config.toml`). Credentials
        are file paths (`*_file`), readable by the `alles` user.
      '';
    };

    hermesUploadReader = lib.mkOption {
      type = lib.types.nullOr lib.types.str;
      default = null;
      description = ''
        Local Unix account allowed to read original chat uploads at a given path.
        Configure the connector's attachment_directory as ${uploadDirectory}.
      '';
    };

    nginx = {
      enable = lib.mkEnableOption "an nginx virtual host proxying to alles-server";
      hostName = lib.mkOption {
        type = lib.types.str;
        example = "alles.example.org";
        description = "Virtual host name.";
      };
    };
  };

  config = lib.mkIf cfg.enable {
    services.alles.settings = {
      listen = lib.mkDefault "127.0.0.1:7781";
      database = lib.mkDefault "/var/lib/alles/alles.sqlite3";
    };

    users = {
      users.alles = {
        isSystemUser = true;
        group = "alles";
      };
      groups = {
        alles = { };
        ${uploadGroup} = lib.mkIf (cfg.hermesUploadReader != null) {
          members = [ cfg.hermesUploadReader ];
        };
      };
    };
    systemd.tmpfiles.rules = lib.mkIf (cfg.hermesUploadReader != null) [
      "d ${uploadDirectory} 2710 alles ${uploadGroup} 7d -"
    ];

    systemd.services.alles = {
      description = "alles server";
      wantedBy = [ "multi-user.target" ];
      wants = [ "network-online.target" ];
      after = [ "network-online.target" ];
      restartTriggers = [ configFile ];
      environment = {
        ALLES_CONFIG = configFile;
        ALLES_LOG_JSON = "true";
        RUST_LOG = lib.mkDefault "alles_server=info,tower_http=info";
      };
      serviceConfig = {
        ExecStartPre = "${lib.getExe cfg.package} check-config";
        ExecStart = "${lib.getExe cfg.package} serve";
        User = "alles";
        Group = "alles";
        StateDirectory = "alles";
        StateDirectoryMode = "0700";
        ReadWritePaths = lib.optional (cfg.hermesUploadReader != null) uploadDirectory;
        Restart = "on-failure";
        RestartSec = 5;
        # Hardening
        CapabilityBoundingSet = "";
        LockPersonality = true;
        MemoryDenyWriteExecute = true;
        NoNewPrivileges = true;
        PrivateDevices = true;
        PrivateTmp = true;
        ProtectClock = true;
        ProtectControlGroups = true;
        ProtectHome = true;
        ProtectHostname = true;
        ProtectKernelLogs = true;
        ProtectKernelModules = true;
        ProtectKernelTunables = true;
        ProtectProc = "invisible";
        ProtectSystem = "strict";
        RestrictAddressFamilies = [
          "AF_INET"
          "AF_INET6"
          "AF_UNIX"
        ];
        RestrictNamespaces = true;
        RestrictRealtime = true;
        RestrictSUIDSGID = true;
        SystemCallArchitectures = "native";
        SystemCallFilter = [
          "@system-service"
          "~@privileged"
        ];
        UMask = "0077";
      };
    };

    services.nginx.virtualHosts = lib.mkIf cfg.nginx.enable {
      ${cfg.nginx.hostName} = {
        forceSSL = lib.mkDefault true;
        locations = {
          "/" = proxy // {
            extraConfig = proxy.extraConfig + "client_max_body_size 7m;";
          };
          "= /api/v1/chat/messages" = proxy // {
            extraConfig = proxy.extraConfig + ''
              client_max_body_size 101m;
              proxy_request_buffering off;
            '';
          };
          "^~ /api/v1/stash/" = proxy // {
            extraConfig = proxy.extraConfig + "access_log off;";
          };
          "^~ /stash/media/" = proxy // {
            extraConfig = proxy.extraConfig + "access_log off;";
          };
          "= /_alles/unavailable.html" = {
            alias = "${./unavailable.html}";
            extraConfig = ''
              internal;
              default_type text/html;
              add_header Cache-Control "no-store" always;
            '';
          };
        };
      };
    };
  };
}
