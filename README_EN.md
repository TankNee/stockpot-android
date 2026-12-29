# Stockpot Mobile

**A private ledger that lives in your pocket — local-first, self-hostable sync, built with Jetpack Compose.**

[简体中文](README.md) · [English](README_EN.md) · [Landing Page](https://stockpot.neeto.cn/)

![Stockpot Mobile in light mode](docs/shots/hero.jpg)

![version](https://img.shields.io/badge/version-0.19.57-111111) ![platform](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white) ![kotlin](https://img.shields.io/badge/Kotlin-2.1-7F52FF?logo=kotlin&logoColor=white) ![compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white) ![local-first](https://img.shields.io/badge/local--first-SQLite-D9714E)

Stockpot Mobile is the Android companion to the desktop ledger [Stockpot](../stockpot). No account is required: your ledger lives in a private SQLite database on the device and never leaves the phone unless you sign in. Signing in is **optional** — it syncs the whole ledger to your own (or the default) server ([stockpot-server](../stockpot-server)). Market quotes and FX rates come from read-only public APIs and need no account either.

- **Works offline** — recording, searching, stats, imports, assets and portfolio maths all happen on-device.
- **Your ledger is yours** — one SQLite database plus an exportable `ledger.json` that round-trips with the desktop app.
- **One form for everything** — expenses, income and transfers share a single entry editor; refunds, category tree, accounts, projects and time all live on that page.
- **An AI that can read your books** — a built-in assistant wired to any OpenAI-compatible endpoint, with tool calls that inspect entries, compute net worth and check holdings.
- **Your own update channel** — no app store; stable and beta tracks with in-app download, checksum verification and install.

## Screenshots

### Light

<table>
  <tr>
    <td align="center"><img src="docs/shots/overview-light.jpg" width="250"/><br/><b>Overview</b><br/><sub>Monthly spend, daily bars, category ring and ranking</sub></td>
    <td align="center"><img src="docs/shots/entries-light.jpg" width="250"/><br/><b>Entries</b><br/><sub>Day-grouped cards, glyph-only category icons</sub></td>
    <td align="center"><img src="docs/shots/editor-light.jpg" width="250"/><br/><b>New entry</b><br/><sub>Large amount, category grid, quick chips, built-in keypad</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/shots/assets-light.jpg" width="250"/><br/><b>Assets</b><br/><sub>3D rolling net worth and allocation bar</sub></td>
    <td align="center"><img src="docs/shots/accounts-light.jpg" width="250"/><br/><b>Assets · accounts</b><br/><sub>Grouped by type; credit cards show next-month due</sub></td>
    <td align="center"><img src="docs/shots/overview-calendar-light.jpg" width="250"/><br/><b>Overview · calendar</b><br/><sub>Heat-tinted days, recent entries and projects</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/shots/appearance-light.jpg" width="250"/><br/><b>Appearance</b><br/><sub>Porcelain Deck palette, type and ledger conventions</sub></td>
    <td align="center"><img src="docs/shots/settings-light.jpg" width="250"/><br/><b>Settings</b><br/><sub>Light / dark / system and every sub-page</sub></td>
    <td align="center"><img src="docs/shots/items-light.jpg" width="250"/><br/><b>Items · empty state</b><br/><sub>Snap your belongings and see their daily cost</sub></td>
  </tr>
</table>

### Dark

![Stockpot Mobile in dark mode](docs/shots/hero-dark.jpg)

<table>
  <tr>
    <td align="center"><img src="docs/shots/entries-dark.jpg" width="250"/><br/><b>Entries · dark</b></td>
    <td align="center"><img src="docs/shots/appearance-dark.jpg" width="250"/><br/><b>Appearance · dark</b></td>
    <td align="center"><img src="docs/shots/items-dark.jpg" width="250"/><br/><b>Items · dark empty state</b></td>
  </tr>
</table>

## Design language: Porcelain Deck

The whole interface follows the **Porcelain Deck** system (full spec in [DESIGN.md](DESIGN.md)): a warm porcelain desk with only two kinds of objects on it — **white hairline cards** and one quiet **well**. Ink black is reserved for text and the single solid button; terracotta is only a focal accent; everything else is warm grey.

- **Single token file** — colours, radii, spacing, type scale and shadows all live in [`PorcelainTokens.kt`](app/src/main/java/cn/neeto/stockpot/ui/theme/PorcelainTokens.kt); `Theme.kt` derives the Material theme from it, so screens no longer carry magic values.
- **Light / dark palettes** — same semantic colour names, two sets of values; the appearance page previews both the palette and type directly.
- **Cards** — 26dp radius, 0.5dp hairline border and a 5dp whisper of shadow, always via `Modifier.potCard()`; light and dark each get their own shadow colour.
- **Buttons** — primary is a 52dp solid ink pill, secondary a white outlined pill. The bottom bar is a floating white capsule with the selected tab resting in a porcelain well; the round plus on its right turns into either "new entry" or "add account" depending on context.
- **Type** — headings, body and controls all share the system sans-serif, with hierarchy carried by size and weight alone. Every monetary value uses Barlow condensed figures that stay tabular; when a row gets tight the digits shrink to fit instead of being ellipsised.
- **Content colours** — butter, sage and mist pastel chips are kept for category and item glyphs only; list rows no longer carry heavy coloured tiles.

| Token | Light | Dark |
|---|---|---|
| canvas | `#F7F5F0` | `#161513` |
| panel (cards) | `#FFFFFF` | `#211F1C` |
| panel2 (well) | `#EFEDE8` | `#2E2C29` |
| ink / ink2 / ink3 | `#111111` / `#6E6C67` / `#A3A09A` | `#F4F2ED` / `#9D9992` / `#6C6964` |
| hairline | `#DAD7D0` | `#3A3733` |
| brand (solid button) | `#111111` | `#F4F2ED` |
| accent (terracotta) | `#D9714E` | `#D9714E` |

**Motion** (no extra dependencies — plain Compose `animate*AsState`, `graphicsLayer` and `Canvas`):

- **Collapsing header** — driven by the actual scroll distance, smoothed by a critically damped spring (stiffness 240) and a smoothstep remap; large title, note and action buttons transition together.
- **Tab & sub-page transitions** — header titles cross-fade over 170ms; header yield and page transition share one 240ms easing curve.
- **Entry editor reveal** — grows out of the tapped row (fold / zoom / slide / rise, selectable in settings) and folds back on close.
- **3D drum balance** — the net-worth figure on the Assets page uses `DrumBalance`, a per-digit 10-sided drum (80° face spacing) with `cos^1.6` alpha, `0.86 + 0.14·cos` scale, `sin·radius` travel, 24% top/bottom edge fades, 45ms per-digit cascade and a damping 0.66 / response 0.58 spring, rolling along the shortest path. Parameters are ported verbatim from Expo's *3D Drum Balance Pop-In*.
- **Haptics** — tabs, plus, chips, segments, switches, save and delete get light or heavy ticks; scrolling, typing and back do not.

## Features

Five tabs: **Overview / Entries / Assets / AI / Settings** (the AI tab can be hidden). Sub-pages (accounts, stocks, projects, import, category manager…) slide the bottom bar away and bring their own back header.

### Overview

- Month and year views: spend, income, balance, daily average and entry count at a glance.
- Daily spend chart (bars / line), category donut and ranking, monthly heat calendar (tap a day to see its entries), recent entries.
- A **projects** entry card (three most recent) and a **stocks** card at the bottom.
- Swipe left / right to change month (a whole year in year view); pull to refresh reconciles with the cloud and refreshes quotes.

### Entries

- Grouped by month and day with daily totals; tap a row to edit, long-press for a delete confirmation with a 3.6-second undo.
- The header holds only the month, a search box and a filter button; all conditions live in a bottom sheet: type, category, account, amount range, time range (following month / last 7 days / last 30 days / this month / custom) and sorting (by date or amount, ascending or descending).
- Active filters appear as removable chips above the list; sorting by amount drops day grouping and shows a flat list with dates on the right.
- Fully refunded entries show the original amount struck through and a "fully refunded" subtitle so they do not inflate the month's spend.
- Swipe between months and pull to refresh, same as Overview.

### New / edit entry

- Full page: close / back buttons, an expense / income / transfer segmented control and a solid ink **Save** pill.
- Top-level categories scroll horizontally as circular glyphs, followed by a search button (search or create a category). Sub-categories sit in a 5-column grid on a porcelain card, with an "all" tile first and initial letters as fallback when no icon is configured.
- The bottom sheet holds quick chips (account / project / time / counterparty / refund link / more), the large amount, a live warning when the amount drops below what was already refunded, quick amounts ¥10 / 20 / 50 / 100, and a built-in keypad whose right column pins "clear" and a full-height black "done".
- The **More info** sheet edits counterparty, note and refund links, shows read-only metadata (source: WeChat / Alipay / iCost / CSV / manual, exact time, platform transaction ID, recorded time) and can delete the entry.
- Refund linking: any entry can be manually paired with its refund or original purchase, candidates ranked by exact amount first and date proximity second, and unlinked at any time.

### Assets & items

- **Funds** view: rolling net worth, total assets, total liabilities, a stacked allocation bar and accounts grouped by type (savings, cash / wallet, credit card, investments, housing fund, medical insurance… plus custom types).
- Adding an account takes two steps: pick a type, then name, note, balance and currency. "Count toward net worth" keeps a balance visible without including it; "Selectable when recording" decides whether it appears as an account option in the editor.
- **Credit cards store next month's due as a negative balance**: type a positive number, the ledger stores it negative, and it is deducted from net worth automatically. Old ledgers with positive balances are converted on load.
- Account names recognised from imported bills but not yet created are listed separately; one tap creates them with the guessed type.
- **Items** view: photograph your belongings to have them cut out into white-bordered stickers (border width and cutout strength are adjustable), and see the daily cost from purchase price and date, or cost per use. Statuses: in use, idle, retired, wish list. Item value stays out of net worth by default and can be included in settings.

### AI assistant

- Tap **AI** to chat. Until configured it points you to **Settings → AI → Endpoint & capabilities**, where any OpenAI-compatible URL, key and model works (DeepSeek, Kimi, Qwen, Zhipu, self-hosted); the key stays on device.
- It **really calls tools** to read your ledger — monthly check-up, spend breakdown, assets & liabilities and holdings P&L come as ready-made prompts. If it cannot find something it says so rather than making it up.
- Markdown rendering, collapsible reasoning, token usage and generation speed; the AI can propose entry edits, but **they only apply after you confirm**.
- Optional extras: web search (separate search service or a DeepSeek search model), MCP servers, skills, memory, photo and file attachments, and optional chat-history sync.
- **Hand it a spreadsheet**: attach an Excel (`.xlsx`) or CSV / TSV file and the AI reads only a header-and-sample digest (never the whole sheet), works out a column mapping and shows a preview card in the chat (source, importable / duplicate / ignored counts, income and expense totals, date range, mapping, a few samples). When a field is ambiguous (which row is the header, what a sign means, category mapping), a bottom sheet asks you and the conversation continues from there. Nothing is written until you tap “Import N entries”, and it runs through the same import engine and dedupe rules as Settings.

### Stocks

- Overview's stocks card → portfolio summary (market value, today's P&L, holding P&L) → broker account → single stock detail. Multiple broker accounts, each holding symbols with cost basis and share count; A-shares, HK and US stocks supported.
- Each broker card shows a one-month market-value sparkline with period change; the account page's performance card switches between 1M / 3M / 1Y and market value / P&L / return, with a drag crosshair to inspect any day.
- Detail offers intraday and the latest 90 forward-adjusted daily candles (red up, green down, MA5 / MA20 overlaid) with a draggable readout of open, high, low, close and change.
- Quotes come from Tencent's public endpoints (`qt.gtimg.cn` / `web.ifzq.gtimg.cn`, no API key); when unavailable, prices fall back to cost instead of inventing data. Stock value counts toward net worth and allocation as its own group.

### Projects

- Projects are just groupings: name a trip or a renovation, and entries can be attached without touching categories or amounts. Deleting a project only ungroups its entries.
- The project detail page can batch-add entries.

### Import

- WeChat `.xlsx`, Alipay `.csv`, iCost `.xlsx` / `.csv`, generic CSV and the desktop `ledger.json`.
- Tables exported by other apps can go through the **AI assistant** instead: attach `.xlsx` / `.csv` / `.tsv` in a chat, confirm the preview card, and it imports with source “AI 整理”.
- Everything is previewed first (new / duplicates / ignored, income and expense totals, date range, sample rows) before anything is written. Sharing a file from WeChat or Alipay straight into Stockpot lands on the import page.

### Settings

- **Appearance & palette** (light / dark / follow system, with live palette and type previews) and **update channel** (stable / beta).
- **Entry open animation**, **icon style & round mask**.
- **AI** (endpoint, model, search, MCP, skills, memory, tab visibility), **Items** (border, cutout, cost basis).
- **Categories**, **keyword rules**, **refund pairing** (pending / refundable / linked, with a consistency audit card), **title swap** (e.g. replace "Meituan" with the dish name in the note).
- **Data** (import, export / import ledger, sample data, clear entries), **Account** (sign-in and sync), **export diagnostics log**, **About & check for updates**.

### Optional cloud sync

Without signing in none of this exists: no account, no network calls, ledger stays on-device. The entry point is **Settings → Account**.

- **What syncs**: the whole ledger (entries, categories, rules, wallets, projects, stock pool, broker accounts, items) as one `ledger.json` document rather than per-row diffs.
- **When**: 4 seconds after you stop editing; on returning to the foreground; immediately on "Sync now". Failures are silent and never block recording.
- **Concurrency**: bootstrap, foreground, debounce and pull-to-refresh requests collapse into one in-flight run via `SingleFlight` on an IO thread.
- **Deletes stay deleted**: each local change is diffed against the previous ledger, removed records become tombstones (`sync-state.json`) shipped with the snapshot.
- **Conflicts**: entries are unioned; for a conflicting entry the device keeps local if it changed since the last sync, otherwise the cloud wins.
- **Your own server**: default `https://api.stockpot.neeto.cn`, editable on the sign-in screen, overridable at build time with `STOCKPOT_SERVER`. Signing out clears the token only; the local ledger is untouched.
- **New phone**: install, sign in with the same account, and the cloud copy merges in.

### In-app updates & dual channels

- Silent check on every launch; manual check under **Settings → About**. Release notes, size and versionCode appear only when an update exists.
- Downloads stream to a file via OkHttp while computing SHA-256; installation is handed to the system installer through `FileProvider` from `updates/`.
- **Stable and beta channels**: the client sends `channel=beta` only on the beta track, and `GET /api/v1/app/latest` serves the newest build on the matching track. Older clients without a `channel` parameter only ever receive stable builds.
- Beta gets UI previews earlier and can switch back to stable at any time.

### App icon

![Icons](docs/icons.png)

The mark is a **notched ticket stub with a rising line** — the stub for the ledger, the line with dots for stocks.

Adaptive icons only show the inner 72dp, so the artwork is drawn on a 108dp canvas with the subject inside a radius-33 circle. Four styles are available in settings (vermilion `#E1543A` default / ink `#1C1A17` / cream `#F2E9DA` / pine `#1F6B57`), plus a round-mask toggle; each style maps to an `activity-alias`, switching enables the new one before disabling the old with `DONT_KILL_APP`.

## Supported imports

| Source | Format | Notes |
|---|---|---|
| WeChat Pay | `.xlsx` | Header-driven (`交易时间 / 交易对方 / 商品 / 收/支 / 金额(元)`), leading preamble rows skipped |
| Alipay | `.csv` (usually GBK) | Both header generations supported; payment time preferred over creation time |
| iCost | `.xlsx` / `.csv` | Two-level category hierarchy preserved |
| Generic CSV | `.csv` | Date + amount is enough; separate debit / credit columns supported |
| Stockpot ledger | `.json` | Merged by id and dedup key; re-importing never duplicates entries |

Parsing rules (shared with the desktop app):

- **Match columns by header name, never by position**; file bytes, not extensions, decide whether something is a zip.
- WeChat Excel serial dates (`46348.4575`) become `2026-11-22 10:58`; Alipay GBK is decoded as GB18030 (UTF-8 tried first).
- Closed / failed / cancelled rows are dropped; refund rows are kept.
- WeChat rewrites the original purchase row (`已全额退款`), so it is updated in place. Alipay's separate refund rows are matched to the original purchase only when the platform, a 45-day window, the exact remaining refundable amount, merchant and account all agree and the match is unique. The refund row itself is kept (excluded from totals) and both rows cross-reference each other via `refundLinkId`; unmatched refunds wait for manual linking rather than being guessed by "close enough".
- `/` and `不计收支` are treated as transfers; Yu'ebao / Lingqiantong "收益发放" rows count as income.
- Dedup key: platform transaction ID when present, otherwise `source:date:time:amount:counterparty` (falling back to `source:date:amount:counterparty` for older rows without time).
- Category resolution: keyword rules (longest hit wins) → platform category → guess → "Other".

## Data

```jsonc
{
  "entries": [
    {
      "id": "…", "date": "2026-11-22", "time": "12:20",
      "kind": "expense", "amount": 1850, "category": "餐饮/午餐",
      "account": "微信零钱", "counterparty": "楼下小馆", "note": "",
      "source": "wechat", "externalId": "4200001…",
      "excluded": false, "archived": false,
      "refundedAmount": 0, "refundedAt": "",
      "categoryLocked": false, "projectId": "", "createdAt": "2026-11-22T04:20:11Z"
    }
  ],
  "categories": [{ "name": "午餐", "parent": "餐饮", "kind": "expense", "icon": "food" }],
  "accounts": ["微信零钱"],
  "wallets": [{ "id": "…", "name": "招商银行", "kind": "debit", "balance": 4286500 }],
  "projects": [{ "id": "…", "name": "杭州出差", "startDate": "2026-11-12", "endDate": "2026-11-14" }],
  "rules": [{ "id": "seed-0", "pattern": "星巴克", "category": "餐饮/咖啡" }],
  "schemaVersion": 4
}
```

- Amounts are stored in **cents** (`Long`) so sums never drift; expenses are red and income green (Chinese convention).
- Field names match the desktop `ledger.json` exactly (camelCase); legacy ledgers with plain string categories still load.
- Persistence: `databases/ledger.db` (SQLite). Edits write only what changed — entries are diffed by id (upsert modified, delete truly missing ones); small ordered tables are rewritten when their order changes. Writes are debounced 180ms and flushed immediately on background.
- Upgrading from 0.16 or earlier reads `filesDir/ledger.json` into SQLite on first launch and renames the file to `ledger.imported.json` as a backup.
- Database reads run on an IO thread and the UI has three explicit states (loading / truly empty / data) via `LedgerPhase`, so a cold start never flashes "your ledger is empty".

## Stack & project layout

Kotlin 2.1 · Jetpack Compose (BOM 2024.12) · Material 3 · kotlinx.serialization · OkHttp · SQLite · minSdk 26 / targetSdk 35. No DI framework, no navigation library, no ORM — a single Activity and a single state holder keep startup fast and dependencies few.

```
app/src/main/java/cn/neeto/stockpot/
  PotApp.kt                  Application: owns store and settings
  MainActivity.kt            single Activity, handles shared-in files
  core/model/                ledger model, default category tree and rules, legacy compat
  core/data/                 summaries, pure edit functions, incremental SQLite, load phases
  core/importer/             xlsx / csv readers, WeChat / Alipay / iCost / CSV parsing and merge
  core/item/                 item cost maths, cutout and file management
  core/ai/                   LLM client, tool calls, ledger / item / calc / web / MCP / memory / skills
  core/net/                  sync, SingleFlight, update check, download and APK verification
  core/settings/             theme, motion, icon style, update channel and other prefs
  ui/theme/PorcelainTokens.kt  Porcelain Deck design tokens (single source of truth)
  ui/theme/Theme.kt          Material theme and typography derived from tokens
  ui/PotRoot.kt              tab routes, overlay stack and transitions, header and bottom bar
  ui/PotViewModel.kt         state and every write operation
  ui/components/             cards, pill buttons, segmented controls, DrumBalance, charts, calendar …
  ui/screens/                overview / entries / assets / items / AI / settings / account / stocks / …
app/src/test/java/…          243 unit tests + 45 ledger perf scenarios
docs/shots/                  README screenshots
DESIGN.md                    Porcelain Deck design spec
```

## Build & test

```bash
./gradlew :app:assembleRelease    # signed, R8-minified release APK
./gradlew :app:assembleDebug      # debug build with .debug suffix, installs alongside release
./gradlew :app:testDebugUnitTest  # 243 unit tests
./gradlew :app:perfTest           # 45 ledger perf scenarios (1k / 20k / 50k entries)
./gradlew :app:coverageReport -PcoverageHtml=true  # coverage report
```

- **Unit tests** cover parsing, dedup, refunds, summaries, category renames, JSON compatibility, date conversion, amount formatting, filters, title swap, stock search, sync protocol and concurrency, APK verification, drum shortest-path logic and the cold-start phases (22 test classes).
- **Perf tests** run as a separate task so they never gate unit tests: 15 hot pure-logic scenarios at each ledger size, gated by a **budget** (local median × 6) and **linearity** (50k vs 1k must stay under 150×). Reports land in `app/build/reports/perf/ledger-perf.md`.
- **CI** (`.github/workflows/ci.yml`) runs unit tests, coverage and perf on every push and PR, writing to the job summary and uploading artifacts.

Signing lives in `keystore.properties` with the key at `keystore/stockpot-release.jks` (password `stockpot2026`, alias `stockpot`) — the same key is required to upgrade in place; a new key means users must uninstall and reinstall. `proguard-rules.pro` keeps kotlinx.serialization `$$serializer` classes and model field names so `ledger.json` keys survive obfuscation.

## Release pipeline

Releases never go through an app store; every Git tag triggers GitHub Actions (`.github/workflows/release.yml`):

1. Bump `versionCode` (+1) and `versionName` together in `app/build.gradle.kts`, commit and push.
2. Push a `vX.Y.Z` tag matching `versionName` exactly (CI verifies this).
3. CI restores the signing key from Secrets, builds the release APK, creates a GitHub Release, then uploads the APK to the update server's deploy endpoint.
4. **The channel is derived from the branch the tag lives on**: a tag reachable only from `ui-refactor` is **beta**; a tag on `master` (or merged into it) is **stable**, and the GitHub Release is marked prerelease accordingly.

The everyday routine for the mobile app: iterate and tag beta builds on `ui-refactor`, merge into `master` and tag stable once the UI settles.

## Related projects

- [stockpot](../stockpot) — desktop app (source of truth for ledger format and conventions)
- [stockpot-server](../stockpot-server) — sync and update server (Express + SQLite)
- [DESIGN.md](DESIGN.md) — Porcelain Deck design spec
