# Veylorah brand assets

Shared by the VEY wallets (desktop and mobile). Copy this folder as it is; do not redraw or recolour.

| File | What |
|---|---|
| `veylorah-logo.png` | The logo published on veylorah.co.uk (`/assets/veylorah-logo.png`), 1254 x 1254, unchanged |
| `veylorah-mark.png` | The V mark cut from the same pixels, centred on the logo's own ground `#010215`, 1024 x 1024 |
| `icons/png/logo-<size>.png` | Full logo at 16, 24, 32, 48, 64, 128, 256, 512, 1024 |
| `icons/mark/mark-<size>.png` | Mark only at the same sizes (use below 64 px, where the wordmark cannot be read) |
| `icons/vey-wallet.ico`, `.icns`, `.png` | App icon for Windows, macOS, Linux (mark) |
| `colors.json`, `colors.css` | Colour tokens |

There is no vector original: the website publishes the logo as a PNG only. `tools/make_brand_assets.py`
regenerates every size from `veylorah-logo.png`.

## Colours

| Token | Value | Used for |
|---|---|---|
| bg | `#07191b` | Window background |
| panel | `#0d2528` | Cards, tables, dialogs |
| panelRaised | `#10292d` | Hover rows, code blocks |
| ink | `#edf6ed` | Text |
| muted | `#a2b8b6` | Secondary text |
| line | `#254144` | Borders |
| lineStrong | `#376267` | Strong borders, input outlines |
| mint | `#bcf799` | Accent: primary buttons (text in `bg`), selected items |
| teal | `#7ce8d8` | Links |
| gold | `#edce80` | Warnings |
| blue | `#73a7df` | Information |
| logoGround | `#010215` | Background inside the logo files |

Derived for the apps (not on the website): mint hover `#cbffa5` (mint at brightness 1.08, the site's
button hover), error `#ff8f8f`.

On the website the logo is shown with rounded corners (12 px on 80 px, ratio 0.15), next to the
wordmark in weight 800 with 2 px letter spacing.
