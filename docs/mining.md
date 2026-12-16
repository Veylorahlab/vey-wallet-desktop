# Mining with VEY Wallet

VEY Wallet can mine VEY with the computer it runs on. You install one app, create or restore a wallet, and press one
button. This page explains what happens behind the button, the two ways of mining, the node choice, and what to do when
security software gets in the way.

Mining uses electricity and processor time, and a computer can get warm. Rewards are never guaranteed and this app does
not show any earnings estimate, price or profit figure. It shows only what it measures: hash rate, shares, blocks and
how long it has been running.

## The Mining screen

* One big **Start / Stop** button. The ring around it turns while mining, shows the node's sync progress in gold, and
  is dim when stopped.
* **How to mine**: *Pool mining* or *Solo, my own node* (see below). It can be changed only while stopped.
* **Threads: N of M**: how many CPU threads to mine with, out of the M logical cores found on this computer. Move the
  slider or use the - and + buttons (1 to M). The default is half of the cores, and the choice is remembered. More
  threads means faster mining, but a hotter, louder and slower computer. The same number is used by both ways of
  mining (solo: the node's `threads_count`; pool: the number of RandomX threads in XMRig's configuration). It can be
  changed while mining: the miner is restarted cleanly after a moment, so a dragged slider does not restart it at every
  step.
* **Only mine when I am not using the computer** and **Only mine on mains power**: mining pauses by itself and resumes
  by itself. On-battery pausing is on by default. Mining pauses at any keyboard or mouse use and resumes after a minute
  without input. How each system is asked:
  * Linux: `/sys/class/power_supply` for power; `xprintidle` for idle time (install it for the idle option to work).
  * macOS: `pmset -g batt` and `ioreg` (`HIDIdleTime`).
  * Windows: PowerShell (`Win32_Battery`, `GetLastInputInfo`).
  When a computer cannot say, the screen tells you, and the option has no effect (mining is never blocked by a question
  the computer cannot answer). The Linux checks were run here; the Windows and macOS ones are written but not yet run on
  those systems.
* **Live numbers**: hash rate now, average of this run, shares accepted (rejected) for a pool or blocks found for solo,
  time mining, threads in use, and a chart of the last ten minutes. The footer shows the current rate on every screen.
* A **log** of the node or the miner (collapsed by default).
* Gentle defaults for temperature: half of the cores, low process priority for the miner, pause on battery.

The first-run wizard offers the same choice once, after the wallet has been created or restored: **Mine now** (pool),
**Mine solo with my own node**, or **Not now**, with the thread picker. Starting from there opens the Mining screen and
starts mining.

## Two ways of mining

### Pool mining (default choice in the wizard)

The app starts XMRig, an open source miner (GPL-3.0), as a separate program, with a configuration it writes itself:

* pool: `85.190.124.73:4242`, shown as the **VEY pool**; any other pool can be typed in, with an optional TLS switch;
* algorithm: `rx/2` (the RandomX variant the VEY pool uses, as XMRig names it);
* login: the wallet's main address; worker name: the computer's name (letters, digits, `-`, `_`);
* the XMRig web interface is switched on for `127.0.0.1` only, read-only, with a random access token, and the app reads
  hash rate and accepted / rejected shares from it.

Pool mining needs no node and no sync, so it starts in seconds. The pool decides how and when it pays; shares are
proofs of work, not coins. The default pool, algorithm and the other defaults are constants in
`src/main/java/org/veylorah/wallet/core/Defaults.java`.

XMRig's optional developer donation is switched off in the configuration the app writes. XMRig is kept unmodified, with
its licence and a pointer to its source in `miner/` (see "What is in the installers").

### Solo mining on your own node

The app starts and manages a node (`veylorahd`) on this computer, shows its sync progress, and only when the node has
caught up with the network starts the node's built-in miner for the wallet's main address (the `start_mining` call, the
same as `--start-mining`). If the node finds a block, the whole block reward is paid to the wallet.

* It needs a **fully synced node**. The first start has to download the whole chain, which takes a while.
* Blocks are **rare on a small computer**. How rare depends on the network's difficulty and on your hash rate. The
  screen shows the network difficulty and the average time one block would take at your average speed (difficulty
  divided by hash rate). That is an average over very many blocks: the real wait can be far shorter or far longer, and
  it can be never. It is not a promise and not an earnings figure.
* When the miner starts, the node first prepares a few gigabytes of RandomX memory; the hash rate appears after some
  seconds. The app tolerates slow answers from the node during that time.
* Stopping the miner stops the node too, unless the wallet itself uses the node.

## Which node the wallet uses

Settings, **Node**: *A node on this computer* (managed by the app, `127.0.0.1`) or *A remote node* (with Tor as an
option). The wallet starts with the default remote node and falls back to its own node when that one cannot be reached:

* The default is one constant, `Defaults.REMOTE_NODE_HOST` / `REMOTE_NODE_PORT` (`node.veylorah.co.uk:58089`).
* **TODO for the owner: this host name is a placeholder.** Until a public node answers there, every start of the wallet
  finds it unreachable (a 5 second connection test) and uses the app's own node on this computer, which then has to sync.
  When the real node is running, change the constant (and nothing else) and publish a new build.
* The fallback is shown in the log (Mining screen) and the wallet keeps working as soon as the own node has synced.
* Solo mining always uses the own node, even when the wallet reads the chain from a remote node.

Existing settings files keep their node choice; the default applies on first run only. The testnet (used by the tests) has
no public node, so it defaults to the own node.

## What is in the installers

One installer per system, each with its own Java runtime, the wallet, the node (`veylorahd`), the wallet service
(`veylorah-wallet-rpc`) and XMRig:

| System | Installer |
| --- | --- |
| Windows (x64) | `.msi` |
| macOS Apple Silicon | `.dmg` (arm64) |
| macOS Intel | `.dmg` (x86_64) |
| Linux (x64) | `.deb` |

All programs sit in a `walletbin` folder beside the app's jar. The SHA-256 of every file there is compiled into the app,
and the app refuses to start any program whose file was changed or replaced.

Where the programs come from is one file, `packaging/sources.properties`: for each platform the Veylorah release archive
(URL and SHA-256) and the XMRig release file with its published SHA-256. `scripts/fetch-binaries.sh <platform> <dir>`
downloads them, verifies the checksums (XMRig's file is also compared with the `SHA256SUMS` of its release), and
assembles `<dir>/bundle`, which is given to `gradle packageApp -PwalletBinDir=<dir>/bundle -PinstallerType=...`.

* **Linux** uses the published release `v0.19.0.0-fcmp24000`.
* **Windows and macOS: TODO for the owner.** Their entries in `packaging/sources.properties` are empty because the
  Windows and macOS packages (branch `ci/windows-macos-release` of `Veylorahlab/veylorah`) are not released yet. Until
  they are, the Windows and macOS installers are built as **placeholders**: they install and open, and contain XMRig, but
  have no node and no wallet service, so they cannot create a wallet. When the release exists, put its asset URLs and
  SHA-256 values in that file (or give them to a manual run of the `build` workflow, which has inputs for them).

## Security software

Mining programs are on almost every antivirus list, because malware also uses them. XMRig is open source and is not
malware here, but expect warnings or removal:

* **Windows Defender / SmartScreen**: the installer may show "Windows protected your PC" (More info, Run anyway), and
  Defender may quarantine `miner\xmrig.exe` as a "potentially unwanted" program. To allow it: Windows Security, Virus &
  threat protection, Protection history, choose the item, Actions, Allow on device. Or add the app's folder as an
  exclusion (Manage settings, Exclusions). **Smart App Control**, where it is on, blocks programs that are not signed by a
  trusted publisher; it cannot be told to allow one program, only switched off completely (and not switched on again
  without reinstalling Windows). That is a good reason to sign the installer (below).
* **macOS Gatekeeper**: an app that is not signed and notarised is refused when opened. Open it with a right click, Open,
  or in System Settings, Privacy & Security, "Open Anyway". For a downloaded copy that is still refused:
  `xattr -dr com.apple.quarantine "/Applications/VEY Wallet.app"`.
* **Linux**: no such system by default; some distributions' security tools may still flag XMRig.

If XMRig is removed or blocked, the Mining screen shows "The miner stopped" and points here.

**Code signing and notarisation reduce these problems, and the build is prepared for them but has no certificates yet**:
the build workflow signs and notarises the macOS dmg when the repository secrets `MAC_CERT_P12_BASE64`,
`MAC_CERT_PASSWORD`, `MAC_SIGN_IDENTITY`, `APPLE_ID`, `APPLE_TEAM_ID` and `APPLE_APP_PASSWORD` exist (an Apple Developer
account is needed). For Windows the installer needs an Authenticode certificate (an EV certificate gets SmartScreen
reputation fastest); signing the `.msi` with `signtool` is a step still to be added once a certificate exists. Even a signed
app can be flagged for containing a miner, so the user-side steps above stay useful.

## How it is tested

* Unit tests (`gradle unitTest`): the mining controller (start/stop, one start only, thread changes applied once and kept
  between 1 and the core count, mode changes only while stopped, failing starts, a miner that dies, cancelling while the
  node syncs, pause and resume for battery and idle, unknown conditions never block), the miner configuration (login,
  worker, `rx/2`, thread count, local-only web interface), reading XMRig's summary, settings and the honest wait estimate.
* Screens (`xvfb-run gradle uiTest`, screenshots in `docs/screens`): first-run mining step, the Mining screen stopped,
  mining on a pool, changing threads while mining, solo syncing and solo mining, and the wizard's Start button.
* Solo, end to end (`VEY_BIN_DIR=<release>/bin gradle miningE2eTest`): the app starts its own node on a private testnet
  (fixed difficulty 1), creates a wallet, the controller starts the node's miner for the wallet's address, a hash rate
  and found blocks appear, the thread count is changed while mining, the wallet shows the block rewards, and stopping
  stops the miner and the node as it should.
* Pool, end to end (`VEY_XMRIG=<xmrig> gradle miningE2eTest`): the real XMRig 6.27.0 connects to a local stand-in pool
  (`StratumStandIn`) with the wallet address as login, the computer name as worker and `rx/2`; the app shows its hash
  rate and the accepted and rejected shares; threads change while mining; stop ends XMRig. The stand-in pool does not check
  shares, so this proves the connection, login, algorithm and the app's numbers, not payouts. **It has not been run against
  the real VEY pool**, which this work deliberately never touched; the first test against it is one click in the app.
