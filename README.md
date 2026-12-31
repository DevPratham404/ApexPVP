# AxolotlPvP

![Paper](https://img.shields.io/badge/Paper-26.3%2B-blue?style=flat-square)
![Java](https://img.shields.io/badge/Java-25-orange?style=flat-square)
![Version](https://img.shields.io/badge/version-1.0.0-lightgrey?style=flat-square)
![License](https://img.shields.io/badge/license-Custom-lightgrey?style=flat-square)

**A complete competitive PvP engine for Paper servers.** Duels, ranked matchmaking, parties, FFA, practice bots, spectator betting, custom schematic arenas, and a full in-game admin editor — no YAML editing required.

Built for **Paper 26.3** · **Java 25** · VexBot optional for practice bots · Vault + WorldEdit optional but recommended.

> **New here?** Jump straight to [Quick Start (5 minutes)](#quick-start-5-minutes). It walks you from a fresh server to your first working duel.

---

## Table of Contents

1. [What Is AxolotlPvP?](#what-is-axolotlpvp)
2. [Requirements](#requirements)
3. [Quick Start (5 minutes)](#quick-start-5-minutes)
4. [Installation (detailed)](#installation-detailed)
5. [Migrating from ApexPvP](#migrating-from-apexpvp)
6. [First-Time Setup Walkthrough](#first-time-setup-walkthrough)
7. [Player Guide](#player-guide)
   - [The Player Hub — `/duels`](#the-player-hub--duels)
   - [Casual Duels & Item Escrow](#casual-duels--item-escrow)
   - [Ranked Matchmaking](#ranked-matchmaking)
   - [Parties & Team Scrimmages](#parties--team-scrimmages)
   - [Free-For-All (FFA)](#free-for-all-ffa)
   - [Practice Bots](#practice-bots)
   - [Spectating & Betting](#spectating--betting)
   - [Kits & Editors](#kits--editors)
   - [Stats & Leaderboards](#stats--leaderboards)
8. [Admin Guide](#admin-guide)
   - [Admin Editor](#admin-editor)
   - [Arena Manager](#arena-manager)
   - [Creating an Arena (Wizard)](#creating-an-arena-wizard)
   - [Importing Schematic Arenas](#importing-schematic-arenas)
   - [Clean Imports — No Hidden Bedrock](#clean-imports--no-hidden-bedrock)
   - [Per-Arena Settings](#per-arena-settings)
   - [Kit Management](#kit-management)
9. [Command Reference](#command-reference)
10. [Permissions](#permissions)
11. [Configuration Reference](#configuration-reference)
12. [Database & Storage](#database--storage)
13. [Building from Source](#building-from-source)
14. [Troubleshooting & FAQ](#troubleshooting--faq)
15. [License](#license)

---

## What Is AxolotlPvP?

AxolotlPvP turns a Paper server into a fully featured competitive PvP network node. Everything is driven by **clickable GUIs**, so players and admins rarely need commands.

| Area | What it does |
| :--- | :--- |
| **GUI-first UX** | Nearly every flow is clickable: hub, kit picker, arena picker, difficulty picker, party roster, admin editors. |
| **Casual duels** | 1v1 challenges with kit/arena selection, coin stakes, item escrow, or own-inventory mode. |
| **Ranked league** | 18 tiers (6 divisions × 3 sub-ranks), ELO with dynamic K-factor, expanding queue window, automatic promotion. |
| **Parties** | Up to 16 members, visual roster, invites, party-vs-party duels, balanced split scrimmages, party FFA. |
| **FFA deathmatch** | Solo 4-player queue plus party FFA from 2 to 16 players, distributed across the configured Team 1–4 spawn points. |
| **Practice bots** | Solo 1v1 or party vs **4–5 bots**, with a dedicated Easy/Medium/Hard/Hacker difficulty screen. |
| **Spectating** | Browse every live match, jump in as a spectator, and optionally bet on the outcome. |
| **Combat kits** | Nodebuff, Crystal, Mace, SMP, Gapple, Boxing, Combo, Sumo, BuildUHC, Debuff, Custom, Spear, Soup, and more. |
| **Per-player layouts** | Players can rearrange their own hotbar per kit without changing the server default. |
| **Admin kit editor** | Edits the **global** kit for everyone, with safe item transfer and icon selection. |
| **Kit management** | Clone a kit and its layout with `/kit clone`, or delete one safely from the Kit Settings screen (confirmation + last-kit guard). |
| **Schematic arenas** | WorldEdit-importable maps, grid instancing, auto-scaling, block rollback, per-arena regeneration. |
| **Clean imports** | Arena cells are wiped before every paste, so stale bedrock sub-floors never linger under imported maps. `/arena rebuild` fixes existing instances without a restart. |
| **Arena manager GUI** | Browse, inspect, import, reload, and permanently delete prebuilt or imported arenas from one screen. |
| **Safe zones** | Shrinking world border with damage outside, configurable timings and anti-stall timeout. |
| **Persistence** | SQLite out of the box; MySQL, MariaDB, and PostgreSQL supported. |

---

## Requirements

| Requirement | Needed for | Notes |
| :--- | :--- | :--- |
| **Paper 26.3+** | Everything | AxolotlPvP uses modern Paper/Bukkit APIs. Spigot is not supported. |
| **Java 25** | Everything | The plugin is compiled for Java 25. Older Java will refuse to load it. |
| **VexBot** | Practice bots & drills | Optional. Required for VexBot-backed practice fights and PvP skill drills. |
| **Citizens 2** | Legacy simduel bots | Optional. Needed only for `/axel simduel` and legacy NPC bots. |
| **Vault + an economy plugin** | Coins, fees, betting | Recommended. Without it, paid features are disabled. |
| **WorldEdit / FastAsyncWorldEdit** | Schematic arenas | Recommended. Required for importing `.schem` / `.schematic` maps. |
| **PlaceholderAPI** | Placeholders | Optional. Registers `axolotlpvp` and legacy-compatible `apexpvp` expansions. |

### Where to download each piece

- **Paper** — <https://papermc.io/downloads/paper> (choose a 26.3 build)
- **Java 25** — <https://adoptium.net/> (Temurin 25)
- **Citizens** — <https://www.spigotmc.org/resources/citizens.13811/> or <https://ci.citizensnpcs.co/>
- **Vault** — <https://www.spigotmc.org/resources/vault.34315/>
- **Economy plugin** — EssentialsX, CMI, or any Vault-compatible economy
- **FastAsyncWorldEdit** — <https://modrinth.com/plugin/fastasyncworldedit/> (prefer the Paper jar)
- **PlaceholderAPI** — <https://www.spigotmc.org/resources/placeholderapi.6245/>

> **Note:** VexBot is required for practice bot fights and drills; Citizens is only needed for legacy `/axel simduel` bots. Both are soft dependencies, so the plugin still boots without them.

---

## Quick Start (5 minutes)

This is the shortest path from a fresh Paper server to a working duel. For explanations of each step, see [Installation (detailed)](#installation-detailed).

### 1. Install Paper and Java 25

Make sure your server starts with Java 25:

```bash
java -version
```

It should report version `25`.

### 2. Put the plugins in `plugins/`

Copy these jars into your server's `plugins/` folder:

```text
plugins/
├── AxolotlPvP.jar              ← from this project / release folder
├── VexBot.jar                ← optional, for practice bots and drills
├── Citizens.jar
├── Vault.jar
├── EssentialsX.jar          ← or another Vault economy plugin
├── FastAsyncWorldEdit.jar   ← optional, for schematic arenas
└── PlaceholderAPI.jar       ← optional
```

### 3. Start the server once

```bash
java -Xms2G -Xmx4G -jar paper.jar --nogui
```

Wait for `Done!`. AxolotlPvP creates its data folder:

```text
plugins/AxolotlPvP/
├── config.yml
├── kits.yml
├── arenas.yml
├── messages.yml
├── axolotl_pvp.db          ← SQLite database (default)
├── maps/
└── schematics/
```

### 4. Give yourself admin

As server console/OP:

```text
op <yourUsername>
```

OPs automatically receive `axolotlpvp.admin`. If you use a permissions plugin (LuckPerms, etc.), grant `axolotlpvp.admin` instead.

### 5. Open the player hub

In-game:

```text
/duels
```

You should see the duelling dashboard. If it opens, the install worked.

### 6. Open the admin editor

```text
/axel editor
```

From here you can manage arenas and kits. That's it — you're live.

> **Next:** follow the [First-Time Setup Walkthrough](#first-time-setup-walkthrough) to configure your lobby, arenas, and kits properly.

---

## Installation (detailed)

### Step 1 — Get a Paper 26.3 server

1. Create a server folder, e.g. `~/servers/axolotlpvp`.
2. Download Paper 26.3 from <https://papermc.io/downloads/paper>.
3. Save it as `paper.jar` in that folder.
4. Accept the EULA: open `eula.txt` and set `eula=true` after the first run.

### Step 2 — Install Java 25

Download Temurin 25 from <https://adoptium.net/> and install it.

Start your server with the correct Java:

```bash
java -Xms2G -Xmx4G -jar paper.jar --nogui
```

If your system has multiple Java versions, point the launcher at Java 25 explicitly.

### Step 3 — Install the required plugins

Place these in `plugins/` **before first start**:

| File | Why |
| :--- | :--- |
| `AxolotlPvP.jar` | The plugin itself |
| `VexBot.jar` | Optional; practice bot fights and drills |
| `Citizens.jar` | Optional; legacy `/axel simduel` bots |
| `Vault.jar` | Economy bridge |
| An economy plugin (e.g. `EssentialsX.jar`) | Actually holds player balance |
| `FastAsyncWorldEdit.jar` | Required for schematic arenas |
| `PlaceholderAPI.jar` | Optional placeholders |

### Step 4 — Install AxolotlPvP

Copy `AxolotlPvP.jar` into `plugins/`.

- Main plugin jar: `AxolotlPvP.jar`
- Optional Velocity proxy jar: `AxolotlPvP-Velocity.jar` (only if you run a Velocity network)

You may rename the jar; it must remain a single `.jar` file.

### Step 5 — First start

Start the server. Look for these lines in the console:

```text
[AxolotlPvP] AxolotlPvP Core v1.0.0 initialized successfully!
[AxolotlPvP] Storage: SQLite
[AxolotlPvP] Arenas: ... instances across ... templates
[AxolotlPvP] Kits: ... loaded kits
[AxolotlPvP] Citizens: ENABLED
[AxolotlPvP] Vault: HOOKED
[AxolotlPvP] FAWE: HOOKED
```

If you see `Citizens: DISABLED` or the plugin fails to enable, install Citizens and restart.

### Step 6 — Verify

| Check | Expected result |
| :--- | :--- |
| `/duels` | Player hub opens |
| `/kits` | Kit showcase opens |
| `/axel editor` | Admin editor opens (requires admin) |
| `/arena list` | Lists built-in arenas |

If any of these fail, see [Troubleshooting & FAQ](#troubleshooting--faq).

---

## Migrating from ApexPvP

AxolotlPvP is a drop-in rename of ApexPvP. Stop the server, remove `plugins/ApexPvP.jar`, and place the new `AxolotlPvP.jar` in `plugins/` — do not run both jars at once. On first start the plugin migrates existing data automatically and logs every step:

- `plugins/ApexPvP/` is moved to `plugins/AxolotlPvP/` (configs, kits, arenas, schematics, maps, models, training data and the SQLite database). If the new folder already has files, only missing files are copied.
- `apex_pvp.db` is copied to `axolotl_pvp.db` (the legacy file is kept as a backup), then legacy `apex_*` tables are renamed in place to `axolotl_*` on SQLite, MySQL, MariaDB and PostgreSQL. Rows, keys and foreign-key relationships are preserved.
- The arena world folder `world/dimensions/minecraft/apex_arenas` is moved to `axolotl_arenas`, and WorldGuard's world settings are copied when present.
- Existing `config.yml` default values are updated (`arenas.world-name`, `storage.sqlite.file`) without overwriting custom settings, and `messages.yml` brand text is refreshed.

**Compatibility aliases kept after the rename**

| Legacy | New primary | Compatibility |
| :--- | :--- | :--- |
| `/apex ...` | `/axel ...` | `/apex` remains a command alias |
| `/apexbot ...` | `/axelbot ...` | `/apexbot` remains a command alias |
| `/apex arena ...` | `/arena ...` | Still forwards to `/arena ...` |
| `apexpvp.*` permissions | `axolotlpvp.*` | Legacy grants imply the new nodes |
| `%apexpvp_*%` placeholders | `%axolotlpvp_*%` | Both PlaceholderAPI identifiers are registered |
| `apex:sync` Velocity channel | `axolotl:sync` | The Velocity bridge accepts both channels |

> If you need to roll back after the first start, stop the server and move `plugins/AxolotlPvP` back to `plugins/ApexPvP`, `world/dimensions/minecraft/axolotl_arenas` back to `apex_arenas`, and restore the old jar. The legacy SQLite file is kept inside the data folder until you remove it.

---

## First-Time Setup Walkthrough

Follow these steps once, in order. This gives you a clean, production-ready setup.

### 1. Set your lobby / return spawn

AxolotlPvP sends players back to a lobby after matches when `teleport-to-lobby` is enabled per arena. Set a lobby spawn with your lobby plugin or Essentials:

```text
/setspawn
```

(Exact command depends on your lobby/economy plugin.)

### 2. Confirm your economy works

```text
/balance
```

If this fails, Vault is not connected to an economy plugin. Fix that first, because entry fees, rewards, betting, and rankups all depend on it.

### 3. Check the built-in arenas

```text
/arena list
```

The plugin ships with three playable arena templates: `celestial`, `glaciem`, and `spiritual`, each using its bundled schematic. The built-in practice drill arena is internal and hidden from the playable arena lists and admin editor.

### 4. Create or import an arena

You have two options:

- **Create from scratch** with the guided wizard: `/arena create`
- **Import a schematic** from the GUI: `/axel editor` → **Manage Arenas** → **Import Arena**

See [Creating an Arena (Wizard)](#creating-an-arena-wizard) and [Importing Schematic Arenas](#importing-schematic-arenas) for the full walkthrough.

### 5. Configure spawn points

After creating/importing an arena, open its detail editor and set:

- Team 1–4 spawns
- Spectator spawn
- FFA spawn

You can set these in the GUI, or with:

```text
/arena setspawn <template> <a|b|c|d|spec|ffa>
```

### 6. Customise your kits

Open the admin kit editor:

```text
/kits editor
```

Pick a kit to see its **Kit Settings** screen (rules), then **Edit Kit Globally** to change its items and layout.

Player-facing hotbar layouts are separate — see [Kits & Editors](#kits--editors).

### 7. Test everything

1. `/duels` → start a casual duel against a friend or a practice bot.
2. `/ranked` → queue for a ranked match.
3. `/ffa` → join a free-for-all.
4. `/spec` → spectate a live match.
5. `/kiteditor` → rearrange your hotbar.

If all five work, the server is fully configured.

---

## Player Guide

### The Player Hub — `/duels`

`/duels` opens a 36-slot dashboard linking to every player-facing feature:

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

- 18 ranks across 6 tiers × 3 sub-ranks: Copper → Iron → Gold → Diamond → Emerald → Netherite
- Default starting ELO: **800**
- K-factor: **32**, or dynamic K by match count when `dynamic-k-factor: true`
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

The party GUI is a **54-slot roster** with space for 21 member heads plus split-scrimmage, party FFA, invite, leave, and disband controls.

`/team split` and `/team ffa` use the same **kit → map** flow, including a random map option. Only the party leader can start matches.

### Free-For-All (FFA)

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

- Default solo queue size: **4**
- Party FFA supports **2–16** players
- Players spawn radially around the arena perimeter
- Entry fees are refunded if the match cannot start
- `ffa.enabled: false` disables `/ffa` and party FFA

### Practice Bots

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

**Solo Practice** — 1 player vs 1 Citizens bot in a normal arena instance with full kit and safe-zone rules.

**Team Practice** — a party of **2–4** players (leader-only start). The opponent team gets **4 bots** for a 2–3 player party and **5 bots** for a full 4-player party. Bots spawn in a ring around the enemy spawn and retarget the **nearest living party member** instead of tunnelling one player. Practice fees are charged per member, all-or-nothing, with refunds if a withdrawal fails.

> Practice requires **Citizens**. Without it, the Practice module is unavailable.

### Spectating & Betting

```text
/spec                 → browse live matches
/spec <player>        → open a player's match
/spec leave           → stop spectating
```

Flow:

1. `/spec` opens **LiveMatchesGUI**, a paginated list of matches in PREPARING, COUNTDOWN, or ACTIVE.
2. Selecting a match opens **SpectateMatchGUI**: kit, map, state, format, spectator pool, and per-participant player heads.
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

Choosing a kit opens the **Kit Settings** screen first, with every toggle in one place:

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

Toggles save instantly to `kits.yml` and apply globally to every queue, duel, party match, and practice bot using that kit. **Edit Kit Globally** opens the item/layout editor; **Reset Rules** restores safe defaults; **Delete Kit** removes the kit after a confirmation screen (the last remaining kit is protected).

**Player hotbar editor**

```text
/kiteditor [kit]
```

- Drag items into preferred hotbar slots
- Saved **per player, per kit**
- Does **not** change the global kit
- All item-extraction paths (number keys, drops, offhand, drag, double-click) are blocked
- The **Kit Layout Editor** button in `/duels` opens this same personal picker
- Admin permissions do **not** redirect this flow into the admin editor; global editing stays under `/kits editor` or `/axel editor`

**Admin kit editor**

```text
/kits editor
```

- Edits the **global** kit saved to `kits.yml` and used by every player
- Free two-way item transfer between player inventory and kit slots
- Snapshot, clear, and icon controls
- Held item is used as the icon when available; otherwise the editor prompts for one
- **Delete Kit** button (slot 43) opens a confirmation screen before removing the kit
- The last remaining kit cannot be deleted, preventing an empty kit list
- **`/kits clone`** duplicates a kit including its layout, armor, offhand, icon, effects, and rules

**Kit commands**

```text
/kits                    → kit showcase GUI
/kits list
/kits create <id> [name]
/kits clone <source> <newId> [name]   → duplicate a kit and its layout
/kits set <id>           → save held inventory as the kit
/kits seticon <id>       → set icon (held item or prompt)
/kits delete <id>
/kits give <player> <id>
/kits editor [id]        → global admin editor
```

### Stats & Leaderboards

```text
/stats [player]                 → ELO, rank, per-kit stats
/top [elo|wins|streak|<kit>]    → top-10 leaderboards
```

Profiles are cached, saved asynchronously, and flushed on shutdown. Duplicate saves are avoided with dirty tracking.

---

## Admin Guide

### Admin Editor

```text
/axel editor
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

Every edit is written back to YAML immediately; no manual file editing is required. Imported arenas, kit toggles, map icons, spawns, rules, and per-arena match settings all survive a restart. Arena ids are never stripped on startup, so imported or renamed arenas are preserved.

### Arena Manager

Open `/axel editor` → **Manage Arenas** (or `/arena list`). The 54-slot manager keeps a consistent bottom toolbar:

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

Click **Delete Arena** to switch the menu into delete mode (red border). Then **Shift-Click** an arena tile to remove it permanently:

- Works for both **prebuilt** and **imported** arenas.
- Removes the template from `arenas.yml`, releases its instances and chunk tickets, and updates the manager immediately.
- Imported **schematic files are kept** on disk, so you can re-import them later.
- Deleting a prebuilt arena is persistent; it will not reappear after a restart.
- Click **Exit Delete Mode** (slot 50) to return without deleting anything.

### Creating an Arena (Wizard)

Run `/arena create` (no arguments), `/arena wizard`, or click **+ Create New Arena** in the admin arena list. The wizard walks you through:

1. **Area** — use the blaze-rod wand (left-click corner 1, right-click corner 2), an existing WorldEdit selection, or type `x1 y1 z1 x2 y2 z2`, then type `confirm`.
2. **Team 1 spawn** — stand at the location and type `here` (or shift-right-click with the wand, or type `x y z`).
3. **Team 2 spawn** — same process.
4. **Team 3 spawn** — same process.
5. **Team 4 spawn** — same process.
6. **Spectator spawn** — same process.
7. **Name** — type the arena display name. The arena is created immediately and the detail editor opens.

Type `skip` at a spawn step to use the arena centre, or `cancel` at any time to abort without saving. The final detail editor exposes every arena toggle, spawn point, map icon, allowed modes, and match/safe-zone settings.

### Importing Schematic Arenas

The admin arena list has a separate **⇩ Import Arena** button next to **+ Create New Arena**. It opens a schematic browser that scans both `plugins/AxolotlPvP/maps/` and `plugins/AxolotlPvP/schematics/`:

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

> **Requires WorldEdit / FastAsyncWorldEdit.** Schematic files belong in `plugins/AxolotlPvP/maps/` or `plugins/AxolotlPvP/schematics/`.

### Clean Imports — No Hidden Bedrock

Imported maps are pasted into a dedicated void world. Before every paste the plugin **clears the entire arena cell** (including a buffer below and above the map), so stale blocks from a previous platform build — most commonly the built-in **bedrock sub-floor** — can no longer remain underneath an imported arena and ruin its look.

- `arenas.default-platform.clear-before-paste: true` (default) wipes the cell before pasting.
- If a schematic is configured but **fails to paste**, the plugin no longer dumps the built-in bedrock platform on top of it; it logs a warning and leaves the cell clear. Set `arenas.schematic.fallback-to-default-platform: true` if you want the old fallback.
- The built-in platform's 3-layer bedrock foundation is configurable via `arenas.default-platform.bedrock-foundation` (set it to `false` for a clean themed underside with no visible bedrock).
- Fix an arena that already has leftover blocks **without restarting**:

```text
/arena rebuild <template>     → clear & re-paste one arena
/arena rebuild all            → rebuild every arena instance
```

`/arena rebuild` skips arenas that are currently in use or regenerating.

### Per-Arena Settings

Every arena has its own **Match & Safe Zone** page inside the detail editor. These values override the global `config.yml` defaults for that arena only:

| Setting | Cycle values |
| :--- | :--- |
| **Safe Zone** | On / Off |
| **Match Duration** | 2m → 5m → 10m → 15m → 20m → 30m |
| **Border Shrink Delay** | 30s → 60s → 90s → 120s → 180s → 240s → 300s → 600s |
| **Shrink Duration** | 15s → 30s → 45s → 60s → 90s → 120s → 180s |
| **Min Safe Radius** | 2 → 4 → 6 → 8 → 10 → 12 → 16 → 20 blocks |
| **Outside Damage** | 0.5 → 1 → 2 → 3 → 4 → 5 → 8 → 10 ❤/sec |

Click a setting to cycle it; **Reset Match Settings** restores engine defaults. The page is reached from the **Match & Safe Zone** comparator in the main arena editor.

**Per-arena allowed game modes**

The **Allowed Game Modes** book in the main arena editor opens a dedicated kit list:

- Every kit from `kits.yml` appears as its own tile with the kit's real icon.
- Each tile is a toggle: click to **enable** or **disable** that mode for this arena only.
- Enabled kits glow; disabled kits keep their icon and show a red status line.
- **Allow All Modes** (lime dye) clears the restriction and allows every kit.
- **Back** returns to the arena editor.
- The arena editor tile summarises the state as `ALL MODES ALLOWED`, `NO MODES ALLOWED`, or the enabled kit ids.

If every kit is disabled, the arena stores a `__none__` marker so it stays locked instead of silently reverting to "all modes allowed". An empty list always means **all modes allowed**.

### Kit Management

**Clone a kit (including its whole layout)**

```text
/kit clone <source> <newId> [displayName]
```

Copies the source kit's hotbar layout, armor, offhand, icon, potion effects, and rules. The clone is saved to `kits.yml` immediately.

**Delete a kit**

- From the **Kit Settings** screen: click **Delete Kit** (slot 43) → **Confirm Delete**.
- From the command line: `/kit delete <id>`.
- The **last remaining kit cannot be deleted**, so the server always has at least one kit.

**Edit a kit's global items**

```text
/kits editor → pick kit → Edit Kit Globally
```

Use the editor to move items between your inventory and the kit slots, then save. This changes the kit for **every** player.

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
| `/axel leave` | `/apex leave` | Forfeit your current match |

### Admin Commands

| Command | Permission | Description |
| :--- | :--- | :--- |
| `/axel editor` | `axolotlpvp.admin` (legacy `apexpvp.admin`) | GUI editor root |
| `/axel simduel <kit> [difficulty] [stake]` | `axolotlpvp.simduel` | Player-vs-bot simulation |
| `/axel eco give\|take\|set <player> <amount>` | `axolotlpvp.eco` | Vault balance admin |
| `/axel leave` | `axolotlpvp.admin`/player | Forfeit match |
| `/axel reload` | `axolotlpvp.reload` | Reload configs, kits, arenas, queue |
| `/arena <...>` | `axolotlpvp.arena.admin` | Arena commands |
| `/arena rebuild <template\|all>` | `axolotlpvp.arena.admin` | Clear and re-paste arena cells |
| `/kits create\|clone\|set\|seticon\|delete\|give\|editor` | `axolotlpvp.kit.admin` | Kit administration |

**Arena admin commands**

```text
/arena list
/arena create                     → start the guided arena wizard
/arena wizard                     → alias for the guided wizard
/arena wand                       → receive the blaze-rod selection wand
/arena create <id> [displayName] [radius]   → legacy one-shot creation
/arena import <file> <id> [displayName]
/arena delete <template>          → permanently remove an arena
/arena tp <template> [instanceIndex]
/arena setspawn <template> <a|b|c|d|spec|ffa>
/arena toggle <template>
/arena seticon <template> [material]
/arena reload
/arena rebuild <template|all>
```

The master command is `/axel` (legacy alias `/apex`); the bot command is `/axelbot` (legacy alias `/apexbot`). `/axel arena ...` and legacy `/apex arena ...` both forward to `/arena ...`.

---

## Permissions

| Permission | Default | Grants |
| :--- | :--- | :--- |
| `axolotlpvp.duel` | true | `/duel` |
| `axolotlpvp.queue` | true | `/queue`, `/leavequeue` |
| `axolotlpvp.team` | true | `/team`, `/party` |
| `axolotlpvp.ffa` | true | `/ffa` |
| `axolotlpvp.practice` | true | `/practice` |
| `axolotlpvp.rankup` | true | `/rankup` |
| `axolotlpvp.stats` | true | `/stats` |
| `axolotlpvp.top` | true | `/top` |
| `axolotlpvp.bet` | true | `/bet` |
| `axolotlpvp.spec` | true | `/spec` |
| `axolotlpvp.kit` | true | `/kits` menu |
| `axolotlpvp.kit.admin` | op | Kit administration |
| `axolotlpvp.arena.admin` | op | Arena administration |
| `axolotlpvp.eco` | op | `/axel eco` |
| `axolotlpvp.simduel` | op | `/axel simduel` |
| `axolotlpvp.reload` | op | `/axel reload` |
| `axolotlpvp.admin` | op | Master admin; includes the admin children above |

> **Legacy permissions:** every old `apexpvp.*` node is declared as a compatibility alias whose child is the matching `axolotlpvp.*` node. Existing LuckPerms grants keep working; grant the new names for new setups.

> OPs receive `axolotlpvp.admin` automatically. With a permissions plugin, grant `axolotlpvp.admin` to your staff group. Older groups granted `apexpvp.admin` (or another `apexpvp.*` node) continue to work through the legacy aliases.

---

## Configuration Reference

`plugins/AxolotlPvP/config.yml`

Most servers can keep the defaults. Use the in-game editors to change kits and arenas; edit `config.yml` only for engine-wide behaviour.

### Storage

| Key | Default | Description |
| :--- | :--- | :--- |
| `storage.type` | `SQLITE` | `SQLITE`, `MYSQL`, `MARIADB`, `POSTGRESQL` |
| `storage.sqlite.file` | `axolotl_pvp.db` | SQLite file name |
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
| `arenas.world-name` | `axolotl_arenas` | Void arena world |
| `arenas.grid-spacing` | `1000` | Instance grid spacing |
| `arenas.rollback.blocks-per-tick` | `250` | Rollback budget |
| `arenas.default-platform.bedrock-foundation` | `true` | 3-layer bedrock sub-floor under built-in platforms (`false` = clean themed underside) |
| `arenas.default-platform.clear-before-paste` | `true` | Wipe the arena cell before pasting an imported schematic |
| `arenas.schematic.fallback-to-default-platform` | `false` | Build the default platform when a schematic paste fails |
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

### Example: clean imported arenas, no visible bedrock

```yaml
arenas:
  default-platform:
    bedrock-foundation: false      # clean themed underside for built-in platforms
    clear-before-paste: true       # wipe the cell before pasting imports
  schematic:
    fallback-to-default-platform: false   # never drop a bedrock platform on a failed import
```

---

## Database & Storage

AxolotlPvP creates its tables automatically. No manual SQL is required.

| Table | Purpose |
| :--- | :--- |
| `axolotl_players` | Profiles, ELO, rank, streak, coins, preferences |
| `axolotl_player_stats` | Per-kit wins, losses, kills, deaths |
| `axolotl_player_kit_layouts` | Per-player hotbar layouts |
| `axolotl_player_armor_trims` | Per-player, per-kit armor trim choices |
| `axolotl_player_custom_kits` | Player-owned custom kits (max 5) |
| `axolotl_match_history` | Match results and ELO deltas |

Legacy `apex_*` tables are renamed automatically on first start (see [Migrating from ApexPvP](#migrating-from-apexpvp)).

- SQLite uses WAL mode with a small connection pool.
- Profiles load asynchronously on login and save asynchronously.
- Dirty profiles are flushed on shutdown and every 5 minutes.

**Switching to MySQL / MariaDB / PostgreSQL**

1. Create an empty database and user.
2. Set `storage.type` and fill in `storage.remote.*` in `config.yml`.
3. Restart the server.

Switching between SQLite and a remote database engine is still manual; legacy `apex_*` tables inside the selected database are renamed automatically.

---

## Building from Source

Requirements: **JDK 25** and the Gradle wrapper (included).

```bash
./gradlew --offline check        # compile + full test suite
./gradlew --offline shadowJar    # build the plugin jar
```

Output:

```text
axolotl-core/build/libs/axolotl-core-1.0.0.jar
```

Deploy that jar as `plugins/AxolotlPvP.jar` (or any single plugin jar name) and restart.

**Velocity proxy jar (optional)**

```bash
./gradlew --offline :axolotl-velocity:shadowJar
```

Then place the resulting `axolotl-velocity-1.0.0.jar` on your Velocity proxy.

---

## Troubleshooting & FAQ

| Symptom | Fix |
| :--- | :--- |
| Practice bots or drills say VexBot is missing | Install **VexBot** in `plugins/` and restart. Citizens is only needed for legacy `/axel simduel` bots. |
| `UnsupportedClassVersionError` | You are running Java older than 25. Install **Java 25** and start the server with it. |
| Economy commands do nothing | Install **Vault** and a Vault-compatible economy plugin. |
| Arena creation fails | Install **WorldEdit/FastAsyncWorldEdit** and make a valid selection. |
| Import says file not found | Put the `.schem`/`.schematic` in `plugins/AxolotlPvP/maps/` or `plugins/AxolotlPvP/schematics/`, then click **Reload Files**. |
| Bedrock visible under an imported arena | Run `/arena rebuild <template>`. New imports are auto-cleaned; set `arenas.default-platform.clear-before-paste: true`. |
| An imported arena is empty after a failed paste | The schematic could not be read. Fix the file, then run `/arena rebuild <template>`. Check the console warning. |
| Players stuck after a match | Check the console for rollback errors; run `/axel reload`, then restart. |
| Bets rejected | Check `duels.betting.enabled`, `min-stake`, `max-stake`, and the player's balance. |
| Rank promotion not happening | If `require-rankup-fee: true`, the player must run `/rankup` and pay `rankup-cost`. |
| Profile load kicks on login | Raise `profile.load-timeout-seconds` on busy SQLite servers. |
| Port already in use | Another server is bound to that port; run Paper with `--port <port>`. |
| `/kits editor` opens the layout editor instead of settings | Use `/kits editor` from the kit showcase and pick a kit; the settings screen opens first. Personal layouts are `/kiteditor`. |

**Useful diagnostics**

```text
/axel reload        → re-read configs, kits, arenas
/arena list         → confirm templates and instances loaded
/arena rebuild all  → regenerate every arena cell
```

---

## License

Released under the **AxolotlPvP License v1.0** (source-available) — see [`LICENSE`](LICENSE) for the full terms. Earlier versions released under the MIT License remain available under MIT.

---

## Usage, Contributions & Copyright

### Allowed server usage

You may install and run AxolotlPvP on any number of Minecraft servers you own or
operate, including public and monetized servers. You may configure it freely.
You may not rebrand it, resell it, or redistribute it or a modified version as
your own or as a competing PvP plugin. See [`LICENSE`](LICENSE) for the full terms.

### Issues & pull requests

- **Bug reports / feature requests:** open an Issue at
  <https://github.com/DevPratham404/AxolotlPvP/issues>. Include your server
  version, Java version, plugin version, and the relevant console log.
- **Pull requests:** fork the repo, create a focused branch, keep the existing
  code style, run `./gradlew test`, and describe the change and testing done.
  See [`CONTRIBUTING.md`](CONTRIBUTING.md) for details.
- **Security issues:** please report privately to the repository owner instead
  of opening a public issue. See [`SECURITY.md`](SECURITY.md).
- By submitting a pull request you agree that your contribution may be merged
  and distributed under the project's license.

### Copyright & re-upload policy

AxolotlPvP © 2026 DevPratham404. All rights reserved except as expressly granted
in [`LICENSE`](LICENSE).

Copying this repository and re-uploading it — modified or unmodified — as a
separate or competing PvP plugin, with or without rebranding, is **not
permitted** without prior written permission from the copyright holder.
Forks are welcome for development and pull requests, but fork binaries may not
be redistributed or published as standalone projects.

Versions released before this policy was adopted remain available under the
MIT License under which they were originally published.

---

<p align="center"><strong>AxolotlPvP</strong> — built for competitive Paper servers.</p>
