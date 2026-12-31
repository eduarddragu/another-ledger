<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/banner-dark.svg">
  <img alt="(Another) Ledger" src="docs/assets/banner-light.svg" width="100%">
</picture>

<p>
  <picture><source media="(prefers-color-scheme: dark)" srcset="docs/assets/badges-dark.svg"><img alt="Kotlin 2.4 · UI: Jetpack Compose · Android 14+ · Accounts: none · License: GPL v3" src="docs/assets/badges-light.svg"></picture>
  <a href="https://eduarddragu.dev"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/assets/badge-by-dark.svg"><img alt="By eduarddragu.dev" src="docs/assets/badge-by-light.svg"></picture></a>
</p>

**(Another) personal ledger, built for me: one screen for what's left this month, where it went, how investments sit against their targets, and what's in the pension and emergency pots.**

Most finance apps either want a bank login or bury the numbers three taps deep behind charts you never asked for. This one lives in a single JSON file on the phone, reads Trade Republic's CSV export straight from Android's Share sheet, and puts the whole picture on Home without needing to drill down case by case.

> Built for one Pixel, installed as a sideloaded APK. Sibling of [(Another) Habit Tracker](https://github.com/eduarddragu/another-habit-tracker), [(Another) Reminder App](https://github.com/eduarddragu/another-reminder-app) and [(Another) Launcher](https://github.com/eduarddragu/another-launcher), same palette.

## Screens

Light and dark, both native. The light ones are here.

<p align="center">
  <img src="docs/assets/screenshots/home.png" width="150" alt="Home: net worth, goal progress, this month kept and top spending categories">
  <img src="docs/assets/screenshots/portfolio.png" width="150" alt="Home further down: investments against target allocation, and pension and emergency pots">
  <img src="docs/assets/screenshots/spending.png" width="150" alt="Spending: 6-month trend and category breakdown">
  <img src="docs/assets/screenshots/investments.png" width="150" alt="Investments: portfolio allocation and per-position target bars">
  <img src="docs/assets/screenshots/entries.png" width="150" alt="Entries: search, filters and date-grouped movements">
</p>
<p align="center"><sub>Home · Investments and pots · Spending · Allocation · Entries</sub></p>

## What it does

**Everything on Home.** Net worth and goal progress sit at the top, followed by This month (% kept, versus the same imported days of last month, stacked cashflow bar, top categories, upcoming bills, recent entries and a collapsible 6-month trend), Investments (live value, P&L, allocation bar, per-holding target drift and inline price refresh) and Pots (pension and emergency fund with direct one-tap updates). An eye toggle at the top masks every euro figure for discreet viewing.

**Direct Trade Republic CSV import.** Share the CSV export straight from Trade Republic via Android's Share sheet (`Import to Ledger`), or pick it from Import & Backup. Cash rows become entries, buys/sells/rewards become trades, savebacks and non-EUR rows are skipped, and re-imports keep manual edits. Whenever you categorise an unknown merchant, the app remembers it and auto-categorises future imports from the same merchant.

**Recurring rules with real history.** Monthly rules (pay, rent, bills, car) expand automatically per month and can run retroactively across earlier months without distorting averages or streaks. Changing a rule's amount later lets you split from this month forward so past months keep what was actually paid.

**Investments against targets.** Live quotes come from Yahoo Finance (resolved by ISIN or manual symbol, converted to EUR when needed). Set a target share per position and see how many points over or under each holding sits, and roughly how much to add or trim.

**Home screen widget and JSON backup.** A day/night home screen widget shows this month's kept %, left, spent and invested figures with a one-tap `+` shortcut. Manual JSON export and restore live in Import & Backup, keeping a local safety snapshot before any restore, one tap away if you want it back.

## Under the hood

- Kotlin, Jetpack Compose and Material 3, in the palette and type of [eduarddragu.dev](https://eduarddragu.dev): Cormorant Garamond, DM Sans and Geist Mono (used for labels and aligned tabular figures), bundled under the SIL Open Font License (`app/src/main/assets/licenses/`).
- Money is `Long` euro cents everywhere, parsed from text with `BigDecimal`, never through a `Double`.
- One JSON file (`files/ledger.json`) written atomically on a serialized IO thread. No database, no DI framework.
- One `DashboardSnapshot` feeds Home and the widget, put together from the same functions the other screens use.
- Core logic (Trade Republic CSV parsing, recurring rules, average-cost holdings, Yahoo quote parsing, allocation drift, dashboard snapshot) is pure Kotlin with JVM unit tests.

```
app/src/main/java/dev/eduarddragu/anotherledger/
├── domain/     pure logic: model, money, Trade Republic CSV, summary, overview, dashboard, Yahoo
├── data/       atomic JSON store, concurrent Yahoo price fetcher, shared CSV importer
├── ui/         Compose screens (Home, Spending, Entries, Investments, Pots, Backup, editors)
├── widget/     day/night home screen widget (AppWidgetProvider)
└── theme/      palette, type and motion
```

## Build and install

You need JDK 21 (the build targets Java 17), the Android SDK, and a phone with USB or wireless debugging on.

```bash
scripts/install.sh            # release build, installed in place and launched
scripts/install.sh debug      # debug build
./gradlew testDebugUnitTest   # unit tests, on the JVM
```

### Signing

An update keeps the app's data only if it's signed with the same key as the installed version, so the key stays out of the repository. The build reads it from `~/.gradle/gradle.properties`, with the same `aht.*` names as the sibling apps:

```properties
aht.storeFile=/absolute/path/to/your-key.jks
aht.storePassword=...
aht.keyAlias=...
aht.keyPassword=...
```

Without them the build falls back to the debug key, which is fine for trying it out; the install script refuses it, because the phone would reject it as an update. Never run `connectedAndroidTest` on a phone you use: instrumented tests uninstall the app, data included.

## Permissions

| Permission | Why |
|---|---|
| Internet | last prices from Yahoo Finance (`data/Prices.kt`), and nothing else |

## Privacy

Everything stays on the phone, in `files/ledger.json` (included in Android's end-to-end encrypted Google account backup, plus manual JSON export). No accounts, no analytics, no crash reporting. The only network traffic is Yahoo Finance's keyless endpoints when fetching prices: Yahoo sees which instruments are queried, never shares, balances or accounts.

## License

[GPL v3](LICENSE). Take it, change it, ship your own version, as long as yours stays open too. The bundled fonts keep their own SIL Open Font License.
