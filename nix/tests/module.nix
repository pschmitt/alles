# Boots the module with a dummy OIDC secret and checks that the server
# starts, migrates its database and answers /healthz.
{
  pkgs,
  module,
  package,
}:
pkgs.testers.runNixOSTest {
  name = "alles-module";
  nodes.machine = {
    imports = [ module ];
    services.alles = {
      enable = true;
      inherit package;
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
  '';
}
