# VEY Wallet

Desktop wallet for Veylorah (VEY) on Windows, macOS and Linux.

Create or restore a wallet (the 25-word seed is shown once, with a backup warning), see your balance, receive
with subaddresses, QR codes and `veylorah:` payment links, send with the fee shown before you confirm, browse
history, keep an address book, choose a local or remote node (with Tor), and lock the wallet with a password.

**Mining:** one button starts mining with this computer, either in a pool (the VEY pool by default) or solo on the
app's own node, with a live hash rate, a chart, the number of CPU threads to use (Threads: N of M, remembered), and
options to mine only when idle or on mains power. The first run offers it right after the wallet is created. See
[docs/mining.md](docs/mining.md), including what to do when antivirus software or macOS Gatekeeper gets in the way.

![Mining screen](docs/screens/17-mining-pool-running.png)

Bundles Veylorah v0.20.0.0 (node and wallet service for Linux, Windows and macOS), required from mainnet
block 32,410 when post-quantum payments switch on. Release: https://github.com/Veylorahlab/veylorah/releases/tag/v0.20.0.0

## Install

Installers: `.msi` (Windows), `.dmg` for Apple Silicon and Intel Macs, and `.deb` (Linux), each with its own Java
runtime, the node, the wallet service and the miner. They are built by the `build` workflow (download them from a run's
artifacts). The Windows and macOS installers are placeholders until the matching Veylorah release exists; see
[docs/mining.md](docs/mining.md#what-is-in-the-installers).

## Build

Needs BellSoft Liberica JDK 21 Full (with JavaFX) and Gradle.

    gradle unitTest
    VEY_BIN_DIR=/path/to/release/bin gradle e2eTest     # private testnet, mines past the FCMP++ switch
    xvfb-run gradle uiTest                              # writes docs/screens
    VEY_BIN_DIR=/path/to/release/bin VEY_XMRIG=/path/to/xmrig gradle miningE2eTest   # solo and pool mining
    scripts/fetch-binaries.sh linux-x64 /tmp/vey-bin     # node, wallet service and XMRig, checksums verified
    gradle packageApp -PwalletBinDir=/tmp/vey-bin/bundle -PinstallerType=deb   # or msi, dmg

The app only starts a node, wallet service or miner whose files match the checksums compiled into it. Where those
programs come from is one file, `packaging/sources.properties`.

## Node

Settings offer a node on this computer (started and stopped by the app) or a remote node. A new install uses the default
remote node, a placeholder host name set in one constant (`core/Defaults.java`) that the owner must replace, and uses its
own node whenever the remote one cannot be reached. See [docs/mining.md](docs/mining.md#which-node-the-wallet-uses).

## Branding

`brand/` holds the logo, icons at every size and colour tokens (`colors.json`, `colors.css`) shared with the
mobile wallet. See `brand/README.md`.

## Licence

GNU Affero General Public License v3 or later (see `LICENSE`, `NOTICE`). Copyright (C) 2026 The Veylorah Project
and the upstream authors named in `NOTICE`.

## Testing notes

The Linux release binaries were built on a system with glibc 2.43. The end-to-end test passes on such a system
(14 of 14 steps: create, mine past the FCMP++ switch, receive, send, history, restore); on the older GitHub
runner image it cannot start the node, so that CI step does not block the build.
Windows and macOS packages need the matching release binaries for those systems; the release above is Linux only.
