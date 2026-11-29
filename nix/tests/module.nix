# Boots the module with a dummy OIDC secret and checks that the server
# starts, migrates its database and answers /healthz, and that nginx shows
# the restart page instead of its own 502 while the server is down.
{
  pkgs,
  module,
  package,
}:
pkgs.testers.runNixOSTest {
  name = "alles-module";
  nodes.machine = {
    imports = [ module ];
    services = {
      alles = {
        enable = true;
        inherit package;
        nginx = {
          enable = true;
          hostName = "alles.example.org";
        };
        settings = {
          public_url = "https://alles.example.org";
          oidc = {
            issuer = "https://auth.example.org";
            client_id = "alles";
            client_secret_file = "/etc/alles-test/oidc-secret";
          };
          users.tester.display_name = "Tester";
        };
      };
      nginx = {
        enable = true;
        virtualHosts."alles.example.org".forceSSL = false;
      };
    };
    networking.hosts."127.0.0.1" = [ "alles.example.org" ];
    environment.etc."alles-test/oidc-secret" = {
      text = "not-a-real-secret";
      user = "alles";
      mode = "0400";
    };
  };
  testScript = ''
    machine.wait_for_unit("alles.service")
    machine.wait_for_open_port(7781)
    machine.succeed("curl -sf http://127.0.0.1:7781/healthz | grep ok")
    machine.succeed("test -s /var/lib/alles/alles.sqlite3")
    machine.succeed("curl -s -o /dev/null -w '%{http_code}' http://127.0.0.1:7781/api/v1/snapshot | grep 401")
    machine.wait_for_unit("nginx.service")
    machine.succeed("curl -sf http://alles.example.org/healthz | grep ok")
    # The proxy accepts over 1 MiB and the server rejects the invalid JSON.
    machine.succeed(
        "head -c 1536K /dev/zero | curl -s -o /dev/null -w '%{http_code}' "
        "-H 'Content-Type: application/json' --data-binary @- "
        "http://alles.example.org/api/v1/auth/token | grep 400"
    )
    machine.systemctl("stop alles.service")
    machine.succeed("curl -s -o /dev/null -w '%{http_code}' http://alles.example.org/admin | grep 502")
    machine.succeed("curl -s http://alles.example.org/admin | grep 'Alles is restarting'")
    machine.fail("curl -sf http://alles.example.org/_alles/unavailable.html")
  '';
}
