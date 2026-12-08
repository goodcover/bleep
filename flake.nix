{
  description = "Goodcover Bleep fork (upstream master + pending Goodcover PRs)";

  inputs = {
    nixpkgs.url = "github:NixOS/nixpkgs/nixpkgs-unstable";
    flake-utils.url = "github:numtide/flake-utils";
  };

  outputs = { self, nixpkgs, flake-utils }:
    flake-utils.lib.eachSystem [ "x86_64-linux" "aarch64-linux" "aarch64-darwin" ] (system:
      let
        pkgs = import nixpkgs { inherit system; };
        release = builtins.fromJSON (builtins.readFile ./nix/release.json);

        assetBySystem = {
          "x86_64-linux" = "bleep-x86_64-pc-linux.tar.gz";
          "aarch64-linux" = "bleep-arm64-pc-linux.tar.gz";
          "aarch64-darwin" = "bleep-arm64-apple-darwin.tar.gz";
        };

        asset = assetBySystem.${system};
        hash = release.hashes.${system};

        bleep = pkgs.stdenv.mkDerivation {
          pname = "bleep";
          version = release.version;

          src = pkgs.fetchurl {
            url = "https://github.com/goodcover/bleep/releases/download/v${release.version}/${asset}";
            inherit hash;
          };

          nativeBuildInputs = [
            pkgs.makeWrapper
            pkgs.installShellFiles
          ] ++ pkgs.lib.optionals pkgs.stdenv.hostPlatform.isLinux [
            pkgs.autoPatchelfHook
            pkgs.zlib
          ];

          dontAutoPatchelf = true;
          sourceRoot = ".";

          unpackPhase = ''
            runHook preUnpack
            tar -xf "$src"
            runHook postUnpack
          '';

          installPhase = ''
            runHook preInstall
            install -Dm755 bleep "$out/bin/.bleep-wrapped"
            makeWrapper "$out/bin/.bleep-wrapped" "$out/bin/bleep" \
              --argv0 "$out/bin/bleep"
            runHook postInstall
          '';

          postFixup = pkgs.lib.optionalString pkgs.stdenv.hostPlatform.isLinux ''
            autoPatchelf "$out"
          '' + ''
            mkdir -p temp
            cp "$out/bin/.bleep-wrapped" temp/bleep
            PATH="./temp:$PATH"

            installShellCompletion --cmd bleep \
              --bash <(bleep install-tab-completions-bash) \
              --zsh <(bleep install-tab-completions-zsh)
          '';

          meta = {
            homepage = "https://github.com/goodcover/bleep";
            description = "Goodcover fork of Bleep (native image)";
          };
        };
      in
      {
        packages = {
          default = bleep;
          inherit bleep;
        };
      });
}
