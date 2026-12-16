# VEY Wallet

Desktop wallet for Veylorah (VEY) on Windows, macOS and Linux.

Create or restore a wallet (the 25-word seed is shown once, with a backup warning), see your balance, receive
with subaddresses, QR codes and `veylorah:` payment links, send with the fee shown before you confirm, browse
history, keep an address book, choose a local or remote node (with Tor), and lock the wallet with a password.

Works with the FCMP++ release v0.19.0.0-fcmp24000 (SHA-256 of the Linux archive
`4be19e4e5fc9a5f88cae1250e51f84af766d6f3b78ab2e033c909445f93c63ad`). Mainnet switches at block 24,000.

## Build

Needs BellSoft Liberica JDK 21 Full (with JavaFX) and Gradle.

    gradle unitTest
    VEY_BIN_DIR=/path/to/release/bin gradle e2eTest     # private testnet, mines past the FCMP++ switch
    xvfb-run gradle uiTest                              # writes docs/screens
    gradle packageApp -PwalletBinDir=/path/to/release    # app image with the wallet service bundled

The app only starts a wallet service whose files match the checksums compiled into it.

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
