#!/bin/bash
# Assembles the programs that go inside an installer.
#
#   scripts/fetch-binaries.sh <platform> <outdir>
#
# platform: linux-x64 | windows-x64 | macos-arm64 | macos-x64. The sources and checksums are in
# packaging/sources.properties; VEY_URL and VEY_SHA256 in the environment override the Veylorah entry (used by the
# build workflow when someone starts it by hand with a link to a newer release).
#
# Result: <outdir>/bundle holds the Veylorah release files (bin/veylorahd, bin/veylorah-wallet-rpc, ...) and, in
# <outdir>/bundle/miner, XMRig as a separate program with its licence (GPL-3.0) and a note on where its source is.
set -euo pipefail
platform=${1:?platform}
out=${2:?output folder}
here=$(cd "$(dirname "$0")/.." && pwd)
props="$here/packaging/sources.properties"

prop() { sed -n "s/^$1=//p" "$props" | head -1 | tr -d '\r'; }

# read from stdin so that no file name (a Windows path has backslashes) ends up in the output
sha_of() { if command -v sha256sum >/dev/null; then sha256sum < "$1" | cut -d' ' -f1; else shasum -a 256 < "$1" | cut -d' ' -f1; fi; }

fetch_checked() { # url sha256 file
  curl -fsSL --retry 3 "$1" -o "$3"
  got=$(sha_of "$3")
  if [ "$got" != "$2" ]; then echo "CHECKSUM MISMATCH for $1: expected $2, got $got" >&2; exit 1; fi
}

extract() { # archive dir
  mkdir -p "$2"
  case "$1" in
    *.zip) if command -v unzip >/dev/null; then unzip -q "$1" -d "$2"; else 7z x -y -o"$2" "$1" >/dev/null; fi ;;
    *) tar -xf "$1" -C "$2" ;;
  esac
}

exe=""; [ "$platform" = windows-x64 ] && exe=".exe"
rm -rf "$out"; mkdir -p "$out/dl" "$out/bundle/miner"

# --- Veylorah ---
url=${VEY_URL:-$(prop "vey.$platform.url")}
sum=${VEY_SHA256:-$(prop "vey.$platform.sha256")}
if [ -n "$url" ] && [ -n "$sum" ]; then
  echo "Veylorah ($platform): $url"
  fetch_checked "$url" "$sum" "$out/dl/vey.archive"
  case "$url" in *.zip) mv "$out/dl/vey.archive" "$out/dl/vey.zip"; extract "$out/dl/vey.zip" "$out/dl/vey" ;; *) extract "$out/dl/vey.archive" "$out/dl/vey" ;; esac
  prog=$(find "$out/dl/vey" -name "veylorahd$exe" -type f | head -1)
  if [ -z "$prog" ]; then echo "veylorahd$exe not found in the Veylorah archive" >&2; exit 1; fi
  d=$(dirname "$prog"); [ "$(basename "$d")" = bin ] && d=$(dirname "$d")
  cp -R "$d"/. "$out/bundle/"
else
  echo "WARNING: no Veylorah release is configured for $platform in packaging/sources.properties." >&2
  echo "WARNING: the package will be a placeholder: it opens, but has no node and no wallet service." >&2
  echo "This package has no Veylorah node or wallet service ($platform). See packaging/sources.properties." > "$out/bundle/README-PLACEHOLDER.txt"
fi

# --- XMRig ---
asset=$(prop "xmrig.$platform.asset"); asum=$(prop "xmrig.$platform.sha256"); base=$(prop xmrig.base)
echo "XMRig ($platform): $base/$asset"
fetch_checked "$base/$asset" "$asum" "$out/dl/$asset"
# the release's own list of checksums must agree with the pinned one
curl -fsSL --retry 3 "$base/SHA256SUMS" -o "$out/dl/SHA256SUMS"
grep -q "^$asum \*$asset\$" "$out/dl/SHA256SUMS" || { echo "XMRig's published SHA256SUMS does not list $asum for $asset" >&2; exit 1; }
extract "$out/dl/$asset" "$out/dl/xmrig"
x=$(find "$out/dl/xmrig" -name "xmrig$exe" -type f | head -1)
[ -n "$x" ] || { echo "xmrig$exe not found in $asset" >&2; exit 1; }
cp "$x" "$out/bundle/miner/xmrig$exe"
chmod +x "$out/bundle/miner/xmrig$exe"
fetch_checked "$(prop xmrig.licence.url)" "$(prop xmrig.licence.sha256)" "$out/bundle/miner/LICENSE"
cat > "$out/bundle/miner/SOURCE.txt" <<TXT
XMRig $(prop xmrig.version), https://github.com/xmrig/xmrig
Licence: GNU General Public License v3 (the file LICENSE in this folder).
This program is the unmodified official release file $asset (SHA-256 $asum).
Its source code: https://github.com/xmrig/xmrig/tree/v$(prop xmrig.version)
VEY Wallet starts it as a separate program and talks to it over its local interface; it is not linked into the wallet.
TXT
rm -rf "$out/dl"
echo "Bundle ready: $out/bundle"
find "$out/bundle" -maxdepth 2 | head -30
