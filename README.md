# ApexPvP

![Paper](https://img.shields.io/badge/Paper-26.3+-blue?style=flat-square)
![Java](https://img.shields.io/badge/Java-25-orange?style=flat-square)
![Version](https://img.shields.io/badge/version-1.0.0--SNAPSHOT-lightgrey?style=flat-square)
![License](https://img.shields.io/badge/license-MIT-green?style=flat-square)

**A complete competitive PvP engine for Paper servers.** Duels, ranked matchmaking, parties, FFA, practice bots, spectator betting, custom schematic arenas, and a full in-game admin editor — no YAML editing required.

Built for **Paper 26.3** · Java 25 · Citizens required for practice bots.

---

## Table of Contents

1. [Feature Highlights](#feature-highlights)
2. [Requirements](#requirements)
3. [Installation](#installation)
4. [Quick Start](#quick-start)
5. [Game Modes & How to Use](#game-modes--how-to-use)
   - [Player Hub — `/duels`](#player-hub--duels)
   - [Casual Duels & Item Escrow](#casual-duels--item-escrow)
   - [Ranked Matchmaking](#ranked-matchmaking)
   - [Parties & Team Scrimmages](#parties--team-scrimmages)
   - [Free-For-All (FFA)](#free-for-all-ffa)
   - [Practice Bots — Solo & Team](#practice-bots--solo--team)
   - [Live Spectating & Betting](#live-spectating--betting)
   - [Kits & Editors](#kits--editors)
   - [Arenas & Safe Zones](#arenas--safe-zones)
   - [Admin In-Game Editor](#admin-in-game-editor)
   - [Stats & Leaderboards](#stats--leaderboards)
6. [Command Reference](#command-reference)
7. [Permissions](#permissions)
8. [Configuration Reference](#configuration-reference)
9. [Database & Storage](#database--storage)
10. [Building from Source](#building-from-source)
11. [Troubleshooting](#troubleshooting)

---

## Feature Highlights

| Area | What it does |
| :--- | :--- |
| **GUI-first UX** | Nearly every flow is clickable: hub, kit picker, arena picker, difficulty picker, party roster, admin editors. |
| **Casual duels** | 1v1 challenges with kit/arena selection, coin stakes, item escrow, or own-inventory mode. |
| **Ranked league** | 18 tiers (6 divisions × 3 sub-ranks), ELO with dynamic K-factor, expanding queue window, automatic promotion. |
| **Parties** | Up to 16 members, visual roster, invites, party-vs-party duels, balanced split scrimmages, party FFA. |
| **FFA deathmatch** | Solo 4-player queue plus party FFA from 2 to 16 players with radial spawns. |
| **Practice bots** | Solo 1v1 or party vs **4–5 bots**, with a dedicated Easy/Medium/Hard/Hacker difficulty screen. |
| **Spectating** | Browse every live match, jump in as a spectator, and optionally bet on the outcome. |
| **13 combat kits** | Nodebuff, Crystal, Mace, SMP, Gapple, Boxing, Combo, Sumo, BuildUHC, Debuff, Custom, Spear, Soup. |
| **Per-player layouts** | Players can rearrange their own hotbar per kit without changing the server default. |
| **Admin kit editor** | Edits the **global** kit for everyone, with safe item transfer and icon selection. |
| **Schematic arenas** | WorldEdit-importable maps, grid instancing, auto-scaling, block rollback, per-arena regeneration. |
| **Arena manager GUI** | Browse, inspect, import, reload, and permanently delete prebuilt or imported arenas from one screen. |
| **Safe zones** | Shrinking world border with damage outside, configurable timings and anti-stall timeout. |
| **Persistence** | SQLite out of the box; MySQL, MariaDB, and PostgreSQL supported. |

---

## Requirements

| Requirement | Notes |
| :--- | :--- |
| **Paper 26.3+** | Uses modern Paper/Bukkit APIs. |
| **Java 25** | Toolchain is configured for Java 25. |
| **Citizens 2** | Required (practice bots depend on it). |
| **Vault + an economy plugin** | Required for coins, entry fees, betting, and rankup costs. |
| **WorldEdit / FastAsyncWorldEdit** | Optional but needed for creating/importing schematic arenas. |
| **PlaceholderAPI** | Optional; registers an `apexpvp` expansion. |

> If Citizens is missing, the plugin still loads but the Practice module is disabled.

---

## Installation

1. Drop `ApexPvP.jar` into `plugins/`.
2. Install Citizens and Vault + an economy provider.
3. Start the server once to generate `plugins/ApexPvP/`:
   - `config.yml`
   - `kits.yml`
   - `arenas.yml`
   - `messages.yml`
   - `apex_pvp.db` (if using SQLite)
   - `maps/` and `schematics/` folders
4. Configure the server to your liking, then `/apex reload` or restart.
5. Give staff `apexpvp.admin` (OPs have it by default).

---

## Quick Start

| Goal | Command |
| :--- | :--- |
| Open the player hub | `/duels` |
| Challenge a player | `/duel <player>` |
| Wager items in escrow | `/duel <player> item` |
| Open ranked matchmaking | `/ranked` |
| Open the party menu | `/party` or `/team` |
| Join FFA matchmaking | `/ffa` |
| Practice against bots | `/practice` |
| Spectate a live match | `/spec` |
| Customise a kit hotbar | `/kiteditor <kit>` |
| Open the admin editor | `/apex editor` |

---

## Game Modes & How to Use

### Player Hub — `/duels`

`/duels` opens a 36-slot dashboard that links to every player-facing feature:

- Matchmaking shortcuts (solo and team)
- Your ELO, rank, streak, win rate, and total record
- Top-10 leaderboards
- Kit layout editor access
- **Duel privacy toggle** — block incoming requests with `/duel toggle` or `/duel privacy`

### Casual Duels & Item Escrow

```text
/duel <player>                  → pick kit + arena, then send challenge
/duel <player> <kit>            → challenge with a specific kit
/duel <player> <kit> <stake>    → add a coin stake
/duel <player> item             → open the shared item escrow GUI
/duel <player> own [stake]      → own-inventory duel
/duel accept <player>           → accept a challenge
/duel decline <player>          → decline a challenge
/duel preview <player>          → preview a pending challenge
```

**Item escrow** is a 54-slot, anti-scam GUI. Both players place items into their own side; nothing can be removed after locking. On abort, each side's items are refunded to their original owner. Coin stakes are held by the escrow manager and paid once on completion.

### Ranked Matchmaking

```text
/ranked                     → ranked hub GUI
/ranked queue <kit>         → queue directly
/ranked leave               → leave the queue
/ranked status              → show current search status
```

**Ranked hub** mirrors the player hub: profile card, **Solo (1v1)**, and **Team (2v2–4v4)**. Both paths open a kit picker before queueing.

**Progression**

- 18 ranks across 6 tiers × 3 sub-ranks:
  - Copper → Iron → Gold → Diamond → Emerald → Netherite
- Default starting ELO: **800**
- K-factor: **32** (or dynamic K by match count when `dynamic-k-factor: true`)
- Win rewards and entry fees are configurable
- Automatic promotion when ELO crosses a threshold
- If `require-rankup-fee: true`, promotion waits for a manual `/rankup`, which charges `rankup-cost` (default **250**)

### Parties & Team Scrimmages

```text
/party                      → visual party hub
/party create
/party invite <player>
/party join <leader>
/party leave
/party disband
/party info
/party duel <leader> [kit]
/party duel decline <leader>
/party split [kit]          → kit picker → map picker → balanced teams
/party ffa [kit]            → kit picker → map picker → all-vs-all
```

The party GUI is a **54-slot roster** with space for 21 member heads, plus:

- Party split scrimmage
- Party FFA
- Invite player
- Leave / disband

`/team split` and `/team ffa` use the same **kit → map** flow, including a random map option, instead of silently picking the first kit. Only the party leader can start matches.

### Free-For-All (FFA)

`/ffa` opens the **Free-For-All Matchmaking** GUI, laid out like the ranked and practice hubs:

```text
/ffa                        → FFA hub GUI
/ffa queue [kit]            → join the queue (opens kit picker when no kit is given)
/ffa <kit>                  → quick-queue for a 4-player FFA
/ffa leave                  → leave the queue
/ffa status                 → show queue status
/ffa party [kit]            → party FFA (opens the kit/map picker when no kit is given)
```

**GUI flow**

1. **Solo FFA Queue** → kit selector → join queue
2. **Party FFA (2–16 Players)** → kit picker → map picker → match
3. **Leave FFA Queue** appears in the hub while you are waiting

- Default queue size: **4**
- Party FFA supports **2–16** players
- Players spawn radially around the arena perimeter
- Entry fees are refunded if the match cannot start
- `ffa.enabled: false` disables `/ffa` and party FFA

### Practice Bots — Solo & Team

`/practice` opens the **Practice Bot Arena** GUI, laid out like the ranked hub:

```text
/practice                   → practice hub GUI
/practice <kit> [difficulty]→ direct solo fast path
```

Flow:

1. **Solo Practice (1v1)** or **Team Practice (Party vs Bots)**
2. **Select kit**
3. **Select bot difficulty**
4. Match starts

**Difficulty screen**

| Difficulty | Behaviour |
| :--- | :--- |
| **Easy** | Low CPS, forgiving reactions, frequent healing |
| **Medium** | Balanced CPS and accuracy |
| **Hard** | High CPS, strong pressure |
| **Hacker** | Extreme CPS, near-perfect pressure |

Each difficulty card shows its CPS range, reach, and heal threshold.

**Solo Practice**
- 1 player vs 1 Citizens bot
- Runs in a normal arena instance with full kit and safe-zone rules

**Team Practice**
- Party of **2–4** players, leader-only start
- Opponent team gets **4 bots** for a 2–3 player party and **5 bots** for a full 4-player party
- Bots spawn in a ring around the enemy spawn
- Each bot retargets the **nearest living party member** instead of tunnelling one player
- Practice fees are charged per member, all-or-nothing, with refunds if a withdrawal fails

### Live Spectating & Betting

```text
/spec                 → browse live matches
/spec <player>        → open a player's match
/spec leave           → stop spectating
```

Flow:

1. `/spec` opens **LiveMatchesGUI**, a paginated list of matches in PREPARING, COUNTDOWN, or ACTIVE.
2. Selecting a match opens **SpectateMatchGUI**:
   - Kit, map, state, format, and spectator pool
   - Per-participant player heads
   - Spectate / leave toggle
3. Clicking a participant during PREPARING or COUNTDOWN opens **SpectateBetGUI**:
   - Presets: **10 / 25 / 50 / 100 / 250 / 500 / 1000**
   - Shows balance, minimum stake, and maximum stake
   - Disabled presets are clearly marked

**Spectators are never participants.** They are tracked separately, ejected before arena rollback, and restored to their previous location/game mode on leave, match end, quit, or rejoin.

**Betting**

- Pari-mutuel pool with a configurable server tax
- `duels.betting.enabled` gates `/bet`, the bet GUI, and `placeBet`
- `min-stake` / `max-stake` are enforced; non-finite amounts are rejected
- Team bets pay out across **all** winning-team participants

### Kits & Editors

**Built-in kits**

`nodebuff`, `crystal`, `mace`, `smp`, `gapple`, `boxing`, `combo`, `sumo`, `builduhc`, `debuff`, `custom`, `spear`, `soup`

**Kit rules** include soup healing, bottle removal, cooldowns, crafting lockout, build/break permissions, hunger, mob spawning, natural regeneration, fall damage, sumo/combo modes, and more.

**Per-kit settings screen**

```text
/kits editor
```

Choosing a kit now opens the **Kit Settings** screen first, with every toggle in one place:

- Allow Building
- Allow Block Breaking
- Allow Hunger
- Allow Mob Spawning
- Natural Regeneration
- Fall Damage
- Combo Mode
- Sumo Mode
- Soup Mode
- Remove Empty Bottles
- Disable Crafting
- Ender Pearl Cooldown
- Golden Apple Cooldown

Toggles save instantly to `kits.yml` and apply globally to every queue, duel, party match, and practice bot using that kit. **Edit Kit Globally** opens the item/layout editor; **Reset Rules** restores the safe defaults.

**Player hotbar editor**

```text
/kiteditor [kit]
```

- Drag items into preferred hotbar slots
- Saved **per player, per kit**
- Does **not** change the global kit
- All item-extraction paths (number keys, drops, offhand, drag, double-click) are blocked
- The **Kit Layout Editor** button in `/duels` opens this same personal picker
- Admin permissions do **not** redirect this flow into the admin kit editor; global editing stays under `/kits editor` or `/apex editor`

**Admin kit editor**

```text
/kits editor
```

- Edits the **global** kit saved to `kits.yml` and used by every player
- Free two-way item transfer between player inventory and kit slots
- Snapshot, clear, and icon controls
- Held item is used as the icon when available; otherwise the editor prompts for one

**Kit commands**

```text
/kits                    → kit showcase GUI
/kits list
/kits create <id> [name]
/kits set <id>           → save held inventory as the kit
/kits seticon <id>       → set icon (held item or prompt)
/kits delete <id>
/kits give <player> <id>
/kits editor [id]        → global admin editor
```

### Arenas & Safe Zones

**Arena templates** shipped: `colosseum`, `temple`, `netherforge`, `cybervoid`, `desertdune`, `frostpeak`, `sumo`.

**Admin commands**

```text
/arena list
/arena create                     → start the guided arena wizard
/arena wizard                     → alias for the guided wizard
/arena wand                       → receive the blaze-rod selection wand
/arena create <id> [displayName] [radius]   → legacy one-shot creation
/arena import <file> <id> [displayName]
/arena tp <template> [instanceIndex]
/arena setspawn <template> <a|b|c|d|spec|ffa>
/arena toggle <template>
/arena seticon <template> [material]
/arena prebuilt [enable|disable|toggle|status]
/arena reload
```

**Admin arena manager**

Open `/apex editor` → **Manage Arenas** (or `/arena list`). The 54-slot manager keeps a consistent bottom toolbar:

| Slot | Button | Action |
| :--- | :--- | :--- |
| 45 | **Back** | Return to the admin hub |
| 47 | **Prebuilt Arenas** | Enable/disable every built-in arena at once |
| 48 | **Import Arena** | Open the schematic browser |
| 49 | **Create New Arena** | Start the guided creation wizard |
| 50 | **Delete Arena** | Enter delete mode |
| 51 | **Reload** | Reload `arenas.yml` and refresh instances |

Arena tiles keep their map icon and status glow. Left-click opens the detail editor; right-click quick-toggles enabled/maintenance.

**Deleting an arena permanently**

Click **Delete Arena** to switch the whole menu into delete mode (red border). Then **Shift-Click** an arena tile to remove it permanently:

- Works for both **prebuilt** and **imported** arenas.
- Removes the template from `arenas.yml`, releases its instances and chunk tickets, and updates the manager immediately.
- Imported **schematic files are kept** on disk, so you can re-import them later.
- Deleting a prebuilt arena is persistent; it will not reappear after a restart.
- Click **Exit Delete Mode** (slot 50) to return without deleting anything.

**Guided arena creation**

Run `/arena create` (no arguments) or `/arena wizard`, or click **+ Create New Arena** in the admin arena list. The wizard walks you through:

1. **Area** — use the blaze-rod wand (left-click corner 1, right-click corner 2), an existing WorldEdit selection, or type `x1 y1 z1 x2 y2 z2`, then type `confirm`.
2. **Team 1 spawn** — stand at the location and type `here` (or shift-right-click with the wand, or type `x y z`).
3. **Team 2 spawn** — same process.
4. **Team 3 spawn** — same process.
5. **Team 4 spawn** — same process.
6. **Spectator spawn** — same process.
7. **Name** — type the arena display name. The arena is created immediately and the detail editor opens.

Type `skip` at a spawn step to use the arena centre, or `cancel` at any time to abort without saving. The final detail editor exposes every arena toggle: building, block breaking, hunger, mob spawning, natural regeneration, fall damage, regeneration, post-match return, map icon, allowed modes, and all six spawn points. Allowed modes open their own kit-toggle page, and match/safe-zone values open their own settings page.

**Per-arena match & safe-zone settings**

Every arena has its own **Match & Safe Zone** page inside the detail editor. These values override the global `config.yml` defaults for that arena only:

| Setting | Cycle values |
| :--- | :--- |
| **Safe Zone** | On / Off |
| **Match Duration** | 2m → 5m → 10m → 15m → 20m → 30m |
| **Border Shrink Delay** | 30s → 60s → 90s → 120s → 180s → 240s → 300s → 600s |
| **Shrink Duration** | 15s → 30s → 45s → 60s → 90s → 120s → 180s |
| **Min Safe Radius** | 2 → 4 → 6 → 8 → 10 → 12 → 16 → 20 blocks |
| **Outside Damage** | 0.5 → 1 → 2 → 3 → 4 → 5 → 8 → 10 ❤/sec |

Click a setting to cycle it; **Reset Match Settings** restores the engine defaults. The page is reached from the **Match & Safe Zone** comparator in the main arena editor.

**Per-arena allowed game modes**

The **Allowed Game Modes** book in the main arena editor opens a dedicated kit list instead of cycling a hard-coded preset:

- Every kit from `kits.yml` appears as its own tile with the kit's real icon.
- Each tile is a toggle: click to **enable** or **disable** that mode for this arena only.
- Enabled kits glow; disabled kits keep their icon and show a red status line.
- **Allow All Modes** (lime dye) clears the restriction and allows every kit.
- **Back** returns to the arena editor.
- The arena editor tile summarises the current state as `ALL MODES ALLOWED`, `NO MODES ALLOWED`, or the enabled kit ids.

If every kit is disabled, the arena stores a `__none__` marker so it stays locked instead of silently reverting to "all modes allowed". An empty list always means **all modes allowed**.

**Importing schematic arenas (GUI)**

The admin arena list has a separate **⇩ Import Arena** button next to **+ Create New Arena**. It opens a schematic browser that scans both `plugins/ApexPvP/maps/` and `plugins/ApexPvP/schematics/`:

- The list shows every `.schem` / `.schematic` file with folder, size, dimensions, height, and which arena currently uses it.
- Left-click a file to open its action screen: **Import as New Arena**, **Re-read File Info**, **Delete Schematic File**, and **Back**.
- **Import** closes the GUI and prompts for an arena display name in chat. A unique id is generated automatically, the template is created, and the arena detail editor opens for spawns and feature toggles.
- **Delete** is blocked while any arena references the file and requires **Shift-Click** to confirm.
- **Reload Files** in the list rescans the folders after you copy in a new schematic.
- Type `cancel` during the name prompt to abort. Starting the creation wizard automatically cancels a pending import prompt, and vice versa.

The command form is still available for scripting:

```text
/arena import <file> <id> [displayName]
```

**Grid instancing**

- Arena origin: `X = templateId × arenas.grid-spacing`, `Z = instanceIndex × grid-spacing`
- Default spacing: **1000** blocks
- Idle instances are auto-scaled and cleaned up
- `/arena tp <template> [instanceIndex]` lets admins inspect a specific instance

**Rollback & regeneration**

- Block changes are tracked and rolled back on cleanup (`blocks-per-tick` budget)
- `regeneration: false` releases an arena without restoring blocks
- `teleport-to-lobby` sends players back to the configured lobby spawn

**Safe zone**

- World border shrinks after `shrink-delay-seconds`
- Contracts to `minimum-radius` over `shrink-duration-seconds`
- Players outside take `damage-per-second`
- `max-match-duration-seconds` forces a draw to prevent stalling
- Each arena can override every value from **Match & Safe Zone** in its detail editor; unconfigured arenas inherit the global `config.yml` defaults

### Admin In-Game Editor

```text
/apex editor
```

The editor gives you a full GUI workflow for:

- Arena list and per-arena detail pages
- Guided arena creation and schematic import browser
- Permanent arena deletion (prebuilt or imported)
- Per-arena match duration and safe-zone settings
- Per-arena allowed game modes with a kit-by-kit toggle page
- Spawn points (Team 1–4, spectator, FFA)
- Kit rules and global hotbar layouts
- Map icons
- Arena toggles (building, block breaking, hunger, mobs, natural regeneration, fall damage, enabled, regeneration, teleport-to-lobby)

The main editor menu is arranged as:

| Slot | Action |
| :--- | :--- |
| 11 | **Edit Arenas** — open the arena manager |
| 13 | **Edit Game Modes & Kits** — open the kit selector |
| 15 | **Plugin Migration Tool** — scan for legacy plugin data |
| 22 | **Hot Reload Plugin** — re-read `config.yml`, `kits.yml`, `messages.yml`, and `arenas.yml` |

Every edit is written back to YAML immediately; no manual file editing is required. Imported arenas, kit toggles, map icons, spawns, rules, and per-arena match settings all survive a server restart. Arena ids are never stripped on startup, so imported or renamed arenas (including names that match old built-in ids) are preserved.

### Stats & Leaderboards

```text
/stats [player]                 → ELO, rank, per-kit stats
/top [elo|wins|streak|<kit>]    → top-10 leaderboards
```

Profiles are cached, saved asynchronously, and flushed on shutdown. Duplicate saves are avoided with dirty tracking.

---

## Command Reference

### Player Commands

| Command | Aliases | Description |
| :--- | :--- | :--- |
| `/duels` | `/duel`, `/pduels` | Player hub and duel challenges |
| `/duel <player> [kit] [stake]` | — | Challenge a player |
| `/duel <player> item` | — | Item escrow wager |
| `/duel <player> own [stake]` | — | Own-inventory duel |
| `/duel toggle` / `/duel privacy` | — | Toggle incoming requests |
| `/ranked` | `/rmatch` | Ranked hub |
| `/ranked queue <kit>` | — | Queue directly |
| `/ranked leave` | — | Leave queue |
| `/ranked status` | — | Queue status |
| `/queue <kit>` | — | Queue command |
| `/leavequeue` | — | Leave queue |
| `/team` / `/party` | `/t` | Party hub and management |
| `/team split [kit]` | — | Balanced party scrimmage |
| `/team ffa [kit]` | — | Party FFA |
| `/ffa` | `/freeforall`, `/deathmatch` | FFA hub GUI |
| `/ffa queue [kit]` | — | Join the FFA queue via kit picker or direct kit |
| `/ffa party [kit]` | — | Party FFA (kit/map picker) |
| `/practice` | — | Practice hub GUI |
| `/practice <kit> [difficulty]` | — | Direct solo practice |
| `/spec` | `/spectate`, `/watch` | Live match browser |
| `/bet <player> <amount>` | — | Bet on a live duel |
| `/kits` | `/kit` | Kit menu |
| `/kiteditor [kit]` | `/editkit`, `/layout` | Personal hotbar editor |
| `/stats [player]` | `/profile` | Profile card |
| `/top [elo\|wins\|streak\|<kit>]` | `/leaderboard` | Leaderboards |
| `/rankup` | — | Pay and advance a rank |
| `/apex leave` | — | Forfeit your current match |

### Admin Commands

| Command | Permission | Description |
| :--- | :--- | :--- |
| `/apex editor` | `apexpvp.admin` | GUI editor root |
| `/apex arena <...>` | `apexpvp.arena.admin` | Arena management |
| `/apex simduel <kit> [difficulty] [stake]` | `apexpvp.simduel` | Player-vs-bot simulation |
| `/apex eco give\|take\|set <player> <amount>` | `apexpvp.eco` | Vault balance admin |
| `/apex leave` | `apexpvp.admin`/player | Forfeit match |
| `/apex reload` | `apexpvp.reload` | Reload configs, kits, arenas, queue |
| `/arena <...>` | `apexpvp.arena.admin` | Arena commands |
| `/kits create\|set\|seticon\|delete\|give\|editor` | `apexpvp.kit.admin` | Kit admin |

---

## Permissions

| Permission | Default | Grants |
| :--- | :--- | :--- |
| `apexpvp.duel` | true | `/duel` |
| `apexpvp.queue` | true | `/queue`, `/leavequeue` |
| `apexpvp.team` | true | `/team`, `/party` |
| `apexpvp.ffa` | true | `/ffa` |
| `apexpvp.practice` | true | `/practice` |
| `apexpvp.rankup` | true | `/rankup` |
| `apexpvp.stats` | true | `/stats` |
| `apexpvp.top` | true | `/top` |
| `apexpvp.bet` | true | `/bet` |
| `apexpvp.spec` | true | `/spec` |
| `apexpvp.kit` | true | `/kits` menu |
| `apexpvp.kit.admin` | op | Kit administration |
| `apexpvp.arena.admin` | op | Arena administration |
| `apexpvp.eco` | op | `/apex eco` |
| `apexpvp.simduel` | op | `/apex simduel` |
| `apexpvp.reload` | op | `/apex reload` |
| `apexpvp.admin` | op | Master admin; includes the admin children above |

---

## Configuration Reference

`plugins/ApexPvP/config.yml`

### Storage

| Key | Default | Description |
| :--- | :--- | :--- |
| `storage.type` | `SQLITE` | `SQLITE`, `MYSQL`, `MARIADB`, `POSTGRESQL` |
| `storage.sqlite.file` | `apex_pvp.db` | SQLite file name |
| `storage.remote.*` | — | Host, port, database, credentials, SSL, pool sizing |

### Profile

| Key | Default | Description |
| :--- | :--- | :--- |
| `profile.load-timeout-seconds` | `15` | Pre-login wait for a profile row |

### Ranked

| Key | Default | Description |
| :--- | :--- | :--- |
| `ranked.default-elo` | `800` | Starting ELO |
| `ranked.k-factor` | `32` | Fixed K-factor |
| `ranked.dynamic-k-factor` | `true` | Scale K by games played |
| `ranked.economy.enabled` | `true` | Entry fees / win rewards |
| `ranked.economy.entry-fee` | `25.0` | Queue entry fee |
| `ranked.economy.win-reward` | `50.0` | Ranked win payout |
| `ranked.economy.require-rankup-fee` | `false` | Require paid `/rankup` |
| `ranked.economy.rankup-cost` | `250.0` | Rankup fee |
| `ranked.queue.*` | — | Initial range, expansion step, interval |

### Duels & Betting

| Key | Default | Description |
| :--- | :--- | :--- |
| `duels.request-timeout-seconds` | `60` | Challenge expiry |
| `duels.elo.enabled` | `false` | Casual duel ELO changes |
| `duels.betting.enabled` | `true` | Enable spectator betting |
| `duels.betting.min-stake` | `10.0` | Minimum bet |
| `duels.betting.max-stake` | `50000.0` | Maximum bet |
| `duels.betting.server-tax-percent` | `5.0` | Tax deducted from payouts |

### Parties & FFA

| Key | Default | Description |
| :--- | :--- | :--- |
| `party.max-members` | `16` | Party cap |
| `party.allow-friendly-fire` | `false` | Party damage |
| `ffa.enabled` | `true` | Enable FFA |
| `ffa.queue-size` | `4` | Solo FFA queue size |
| `ffa.entry-fee` | `10.0` | FFA entry fee |
| `ffa.win-reward` | `40.0` | FFA win payout |

### Practice

| Key | Default | Description |
| :--- | :--- | :--- |
| `practice.enabled` | `true` | Enable practice |
| `practice.economy.enabled` | `true` | Charge practice fees |
| `practice.economy.charge-mode` | `FLAT` | `FLAT` or `PER_MINUTE` (entry is currently charged from `flat-fee`) |
| `practice.economy.flat-fee` | `10.0` | Entry fee charged per player |
| `practice.economy.per-minute-fee` | `2.0` | Reserved for per-minute billing |
| `practice.reach-limit` | `3.0` | Bot reach cap |
| `practice.pot-threshold-hp` | `8.0` | Bot healing threshold |

### Arenas & Matches

| Key | Default | Description |
| :--- | :--- | :--- |
| `arenas.world-name` | `apex_arenas` | Void arena world |
| `arenas.grid-spacing` | `1000` | Instance grid spacing |
| `arenas.rollback.blocks-per-tick` | `250` | Rollback budget |
| `arenas.scaling.auto-scale-enabled` | `true` | Auto-create instances |
| `arenas.scaling.max-instances-per-template` | `25` | Instance cap |
| `arenas.scaling.idle-cleanup-timeout-minutes` | `15` | Idle cleanup |
| `match.border.enabled` | `true` | Shrinking safe zone |
| `match.border.shrink-delay-seconds` | `180` | Delay before shrink |
| `match.border.shrink-duration-seconds` | `60` | Shrink duration |
| `match.border.minimum-radius` | `6` | Final radius |
| `match.border.damage-per-second` | `2.0` | Outside-zone damage |
| `match.celebration.enabled` | `true` | Victory effects |
| `match.celebration.duration-seconds` | `5` | Celebration length |
| `match.celebration.fireworks` | `true` | Victory fireworks |
| `match.max-match-duration-seconds` | `600` | Anti-stall draw timeout |

### Proxy

| Key | Default | Description |
| :--- | :--- | :--- |
| `proxy.velocity-support` | `false` | Enable Velocity heartbeat |
| `proxy.server-id` | `pvp-node-01` | Reported server id |

---

## Database & Storage

Tables created automatically:

| Table | Purpose |
| :--- | :--- |
| `apex_players` | Profiles, ELO, rank, streak, coins, preferences |
| `apex_player_stats` | Per-kit wins, losses, kills, deaths |
| `apex_player_kit_layouts` | Per-player hotbar layouts |
| `apex_match_history` | Match results and ELO deltas |

- SQLite uses WAL mode with a small connection pool.
- Profiles load asynchronously on login and save asynchronously.
- Dirty profiles are flushed on shutdown and every 5 minutes.

---

## Building from Source

```bash
./gradlew --offline check        # compile + full test suite
./gradlew --offline shadowJar    # build the plugin jar
```

Output:

```text
apex-core/build/libs/apex-core-1.0.0-SNAPSHOT.jar
```

Deploy that jar as `plugins/ApexPvP.jar` (or any single plugin jar name) and restart.

---

## Troubleshooting

| Symptom | Fix |
| :--- | :--- |
| Practice module disabled | Install **Citizens 2** and restart. |
| Economy commands do nothing | Install **Vault** and an economy plugin. |
| Arena creation fails | Install **WorldEdit/FastAsyncWorldEdit** and make a valid selection. |
| Players stuck after a match | Check the console for rollback errors; `/apex reload`, then restart. |
| Bets rejected | Check `duels.betting.enabled`, `min-stake`, `max-stake`, and the player's balance. |
| Rank promotion not happening | If `require-rankup-fee: true`, the player must run `/rankup` and pay `rankup-cost`. |
| Profile load kicks | Raise `profile.load-timeout-seconds` on busy SQLite servers. |
| Port already in use | Another server is bound to 25565; run Paper with `--port <port>`. |

---

## License

Released under the **MIT License** — see [`LICENSE`](LICENSE).
# ApexPVP
