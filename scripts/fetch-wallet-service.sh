#!/bin/sh
# Downloads the Veylorah release and checks it. Usage: scripts/fetch-wallet-service.sh <asset-url> <sha256> <outdir>
# Release: https://github.com/Veylorahlab/veylorah/releases/tag/v0.19.0.0-fcmp24000
set -eu
url=$1; sum=$2; out=$3
mkdir -p "$out"; f="$out/asset.bin"
curl -fsSL "$url" -o "$f"
echo "$sum  $f" | (sha256sum -c - 2>/dev/null || shasum -a 256 -c -)
case "$url" in *.zip) unzip -q "$f" -d "$out/x";; *) tar -xf "$f" -C "$out" ;; esac
rm -f "$f"
