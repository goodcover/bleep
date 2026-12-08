#!/usr/bin/env bash
# Fetch SHA256SUMS from a goodcover/bleep GitHub Release and update nix/release.json
# with Nix SRI hashes so flake.nix can fetch the native binaries reproducibly.
#
# Usage: ./nix/update-release.sh 1.0.0-M16-gc.1
set -euo pipefail

if [ $# -ne 1 ]; then
  echo "Usage: $0 <version>   (e.g. 1.0.0-M16-gc.1)" >&2
  exit 1
fi

VERSION="${1#v}"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
TMP_SUMS="$(mktemp)"
trap 'rm -f "$TMP_SUMS"' EXIT

if command -v gh >/dev/null 2>&1; then
  gh release download "v${VERSION}" --repo goodcover/bleep --pattern SHA256SUMS --output "$TMP_SUMS" --clobber
else
  curl -fL "https://github.com/goodcover/bleep/releases/download/v${VERSION}/SHA256SUMS" -o "$TMP_SUMS"
fi

python3 - "$VERSION" "$TMP_SUMS" "$SCRIPT_DIR/release.json" <<'PY'
import base64, json, sys

version, sums_path, out_path = sys.argv[1], sys.argv[2], sys.argv[3]
assets = {
    "x86_64-linux": "bleep-x86_64-pc-linux.tar.gz",
    "aarch64-linux": "bleep-arm64-pc-linux.tar.gz",
    "aarch64-darwin": "bleep-arm64-apple-darwin.tar.gz",
}

by_file = {}
with open(sums_path, "r", encoding="utf-8") as f:
    for line in f:
        line = line.strip()
        if not line:
            continue
        hex_hash, filename = line.split(None, 1)
        by_file[filename.strip()] = "sha256-" + base64.b64encode(bytes.fromhex(hex_hash)).decode("ascii")

hashes = {}
for system, asset in assets.items():
    if asset not in by_file:
        raise SystemExit(f"Missing {asset} in SHA256SUMS")
    hashes[system] = by_file[asset]

with open(out_path, "w", encoding="utf-8") as f:
    json.dump({"version": version, "hashes": hashes}, f, indent=2)
    f.write("\n")

print(f"Updated {out_path} to version {version}")
PY
