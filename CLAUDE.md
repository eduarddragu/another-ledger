# CLAUDE.md

Personal Android ledger (Kotlin, Jetpack Compose, Material 3): all-in-one monthly cashflow, spending breakdown, pension and emergency fund pots, Trade Republic CSV imports (including direct Android Share), live Yahoo Finance quotes and target allocation, manual JSON backup, and a home screen widget. Sibling of `another-habit-tracker` and `another-reminder-app`, which set the design and build conventions: read their `CLAUDE.md` when in doubt. It replaces the money side of `vitae` (Go + Next.js); the Trade Republic parsing is ported from there.

## Rules

- **Treat this repository as public**, even while it's private: it will be opened as is, history included. Never commit signing material, exports, `ledger.json`, screenshots with real figures, real ISINs held, account numbers, salary, balances or targets. Test data is made up (see `DomainTest`).
- Never change `applicationId` (`dev.eduarddragu.anotherledger`) or the signing setup: either one breaks in-place updates and loses data on the phone.
- Don't commit or push unless explicitly asked.
- Code, comments, docs and UI strings in English. Plain prose, no em dashes.
- `INTERNET` is used by `data/Prices` alone: last prices from Yahoo Finance's unofficial, keyless endpoints (search by ISIN, then chart), with a browser User-Agent (Java's default is turned away). Yahoo learns which instruments are asked for, never amounts or accounts. Nothing else goes on the network: no analytics, no crash reporting. No ISIN-to-ticker map in code (it would list what the owner holds): symbols are found by a search at runtime, or typed by hand on the Investments dialog, and kept in `Ledger.tickers`.
- Money is `Long` cents everywhere, parsed from text with `BigDecimal` (`Money.parse`, `TradeRepublic.cents`), never through a `Double`. Signed: negative is money going out.

## Layout

- `domain/`: pure Kotlin, unit tested (`DomainTest`).
  - `Model.kt`: `Ledger` is the one serializable document: `entries`, `rules` (monthly, expanded at read time as `rule-<id>-<yyyy-MM>`, with optional `retroactive = true` so recurring costs also apply to earlier months; `earliestTrackedMonth()` bounds averages, pace and streaks so retroactive rules never fabricate empty history), `balances` (point-in-time values per account of a `Pot`: pension, emergency fund), `trades`, `tickers`, `prices`, `targets`, `merchantCategories` (learned `merchantKey -> Category` map applied automatically on `importDetailed` and backfilled to unreviewed rows via `learnMerchant`), `goal`, and `nextId`. `Category` includes `GAMES` (mapped from Trade Republic MCC `5816`, `7993`, `7994`).
  - `Money.kt`: locale-aware currency (`format`, `signed`), `shares`, `sharePercent`, `targetPercent` (keeps 1 decimal even >= 10% so targets never truncate), `percent`, `months`, and overflow-safe `parse`.
  - `TradeRepublic.kt`: parses RFC 4180 CSV exports; CASH rows become entries, TRADING and DELIVERY/FREE_RECEIPT become trades; saveback and non-EUR rows are skipped; unknown MCCs fall to Other with `review = true` unless matched by `merchantCategories`.
  - `Summary.kt`, `Overview.kt`, `Dashboard.kt`: `Ledger.dashboard(month, today)` computes `DashboardSnapshot` in a single pass (worth, cashflow, versusLastMonth, 6-month `trend`, categories, upcoming/recent entries, cross-ledger `toReviewCount`, average-cost `holdings` with same-day BUY-before-SELL ordering, `allocation`, pot snapshots with `previousDelta`, and current-month-anchored goal ETA, saving streak and emergency coverage).
  - `Yahoo.kt`: pure Yahoo Finance search/chart/FX URL builders and JSON parsers.
  - `Copy.kt`: daily rotating short editorial header lines per financial situation.
- `data/`:
  - `Store.kt`: `files/ledger.json` written atomically on a serialized `Dispatchers.IO` thread; exposes `exportJson`, `decodeBackup` (20 MB cap), `replace` (keeps up to 5 `before-restore-*.json` safety snapshots), and `onChanged` hook to refresh the widget. Included in Google account backup (`data_extraction_rules.xml`).
  - `Prices.kt`: concurrent Yahoo Finance refresh with shared `StateFlow<PriceSyncState>` and 30-minute staleness; manual ticker edits always win over in-flight refreshes.
  - `Importer.kt`: shared Trade Republic CSV importer used by both SAF file picker and `MainActivity`'s `ACTION_SEND`/`ACTION_VIEW` intents, posting `ImportNotice` for snackbar feedback with direct `Review` action.
- `widget/`: `LedgerWidget` (`AppWidgetProvider`, `res/layout/widget_ledger.xml`, `res/values*/colors.xml`): day/night native widget using resource color references so dark launchers (e.g. Niagara) resolve colors properly even in daytime; shows `% KEPT`, `Left`, `Spent`, `Invested` on one line and a `+` shortcut opening `EntryEditor`.
- `ui/`:
  - `App.kt`: saveable string back stack (`home`, `spending`, `entries:<filter>`, `investments`, `pots`, `goal`, `backup`, `entry:<id|monthly>`, `rule:<id>`, `balance:<POT>`), `LocalDiscreet` privacy mode provider, widget `+` shortcut handling, and auto-return to Home on incoming CSV share.
  - `Home.kt`: all-in-one dashboard with compact greeting + discreet eye toggle + compact `Tide` when a goal exists, Net Worth card with stacked bar, conditional Attention card (`to review`, targets != 100%, missing prices), rich `This month` card (inline month switcher, vs last month, stacked cashflow bar, tabular Geist Mono amounts, collapsible 6-month trend, inline `WHERE IT WENT` categories, `COMING UP` and `RECENT` previews), rich `Investments` card (allocation bar, 2-line position rows with direct `PositionDialog` tap, inline price refresh), `Pots` card (direct 1-tap `BalanceEditor`), `IMPORT & BACKUP` footer, and single `+ Add` bottom button.
  - `Spending.kt`, `Entries.kt` (search across current or all months, filter chips, date headers, `Monthly` rules view), `Investments.kt` (scaled `TargetBar`, `PositionDialog`), `Pots.kt`, `BalanceEditor.kt` (account dropdown with `+ Add new account`), `EntryEditor.kt` (retroactive toggle, forward/past split choice, Trade Republic merchant learning), `GoalEditor.kt`, `Backup.kt` (Import TR CSV + Export/Restore JSON).
  - `theme/` and `ui/components/`: shared warm paper/ink/terracotta identity (`#B04619` light, `#E8743F` dark), `faint` third text level, `Figure`/`FigureStrong`/`FigureSmall`/`DateLabel` in Geist Mono for aligned tabular columns, status bar backdrop scrim and `SnackbarHost` in `Screen`.

## Build and device

- The phone's locale is `en-IT`, where Android's number and currency formats disagree on separators: anything shown next to money goes through `Money`.
- `scripts/install.sh [release|debug]` builds, installs with `adb install -r` and launches. Release by default.
- Target device: Pixel 8 Pro, Android 17. `minSdk` 34. Bump `versionCode` for every build installed on the phone. A field added to `Ledger` or `Rule` needs a default value.
- Never run `connectedAndroidTest` on the phone in use: AGP uninstalls the app afterwards.
- README screenshots live in `docs/assets/screenshots/` (`540x1111`): `home`, `portfolio`, `spending`, `investments`, `entries`, each as `<name>.png` and `<name>-dark.png`; `README.md` embeds the light ones only, while dark ones are used by `eduarddragu.dev`. Always capture with demo data via `debug` build + `run-as` (back up `files/ledger.json` outside the repo, swap in demo JSON, `animator_duration_scale 0`, `cmd uimode night no`/`yes`, crop 110px top / 60px bottom, scale to `540x1111`, restore owner's `ledger.json`, verify byte-for-byte SHA-256, restore settings and reinstall `release`). Banner/badges are regenerated with `python3 docs/assets/banner.py`.

## Next

AMEX import and optional per-category monthly budgets against the pay.
