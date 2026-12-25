# Anatomica – Specification v0.10 (Library)

Last updated: 2026-12-16 · Status: M0–M9 delivered. v0.10 records the decisions from the Cyberware gap analysis (original Flaxbeard Cyberware 1.10.2 and the 1.12.2 port Robotic Parts, both MIT) and an independent design review. Next step: M10 (Section 24).

**New in v0.10:** **Extensive-API principle** (modders and modpack authors get the tools and hooks up front; Section 17.7). Fixes: respawn restores missing vital parts and `permanent` on a vital part is a validation error (16.1, 4.5); installed implants keep their **whole item**, so the consumer's own item type, name and data survive removal, and **cooldowns travel with the item** (15.1); `/anatomica reset` (19.1). Effects 2.0: one **inactive state with reasons** (disabled, unpowered, toggled off, mod-defined; 8.4), server-only **`requirements`** on effects via a vanilla predicate bridge (8.2), a vanilla-like **action set** plus `run_function` (8.2), **damage hooks** with the damage source and a new **before-damage hook** that can scale, cancel or reflect (8.1), **lifecycle hooks** (8.2), **toggle abilities** (8.3), **copy-count scaling** (8.2). Resources: **power upkeep** with priority and restart threshold (6.2), **attribute-based max** (6). Items: **variants** as patches (5.1), **any item or item tag as an implant** (14.2), **implant tag files** and a shared tag vocabulary (5.2), death **drop chance** and a keep-implants rule (16.1). Procedures: instant helper with cause, built-in drop/destroy sinks, guarded **JSON surgery action** (7.7). Visibility: **concealment** (11.6), **removable skin** with a skinless look (4.2, 9.13). UI: **HUD extension API with notifications** (13.1). Bodies: **humanoid mob bodies (appearance + effects + drops)** before 1.0 (4.1). Second consumer that unlocks 1.0: **Cyber-Mod** (17.5). Also: **free power in Creative/Spectator** (6.3), a **radial menu with any number of hotkeys** replacing the 4 fixed ability keybinds (8.3), **field of view and zoom** blocks for binocular or wide-angle eyes (8.6), **missing lungs drown the player** through vanilla breathing instead of a grace timer (9.14), and deficit rules marked **`vital`** drive the respawn restore, the `permanent` ban and fatal warnings (9.1).

**New in v0.9 (historical):** Implant instance identity (UUID + slot address, duplicate extensions allowed), composable JSON patching (ID-keyed objects + `$add`/`$remove`/`$replace` list ops), sequential virtual-body procedure simulation and atomic re-validation at `complete()` with optional `lock()`/`unlock()` source hooks, split resource modes (`allocation` vs. `pool`) and disabled-implant resource rules, server-side `Player.setMainArm()` main-hand override (no `options.txt` mutation), exact `both_hands_missing` and `no_digestion` rules, Creative/Spectator deficit suspension, independent per-deficit vital grace timers with built-in client warning, settled client/rendering defaults (F1 hides 1-eye overlay, no auto-drawn missing eyes on skins, best-effort chestplate sleeve hiding, 4 fixed ability keybinds + 1 radial key), corpse lifecycle & cleanup rules, and checkpoint-based lazy Cooling API with lazy Rotten Flesh conversion.

Anatomica is the shared library for multiple content mods that alter the player's body. This document describes **only the library**.

---

## 0. Name and Identifiers

| | |
|---|---|
| **Name** | Anatomica |
| **Mod ID** | `anatomica` |
| **Command** | `/anatomica` |
| **Data Namespace** | `data/anatomica/` |
| **Artifacts** | `anatomica` (full mod) and `anatomica-api` (public API only, see 17.4) |
| **Distribution** | Standalone library mod (like Curios or GeckoLib), **no Jar-in-Jar**, so multiple content mods can run side by side |

Name availability check (2026-12-03): no Minecraft project named "Anatomica" found. "Augment…" names were rejected because many projects already exist in that namespace (Augmentations, Augmentix, Augmenta, [CS] Augmentations). Re-check on CurseForge and Modrinth before public release.

## 1. Vision

**Core fantasy of mods built on Anatomica:** the absurdity of swapping out body parts, playing Minecraft with no arms, or hopping through the world as half a player with no legs — paired with superpowers granted by implants.

**Guiding principle:** **Missing body parts are gameplay content in their own right**, not merely empty slots waiting for an implant. "Missing" is a first-class state with distinct gameplay behavior, and the player model, hitbox, visuals, and audio adapt noticeably.

**Role of the library:** Provide the shared systems required by all consumer mods (body model, procedures, effects, resources, time/clocks, death and corpses, hitbox and rendering, sync) plus a **clean, stable public API** that third-party mods can integrate with (Section 17). The library ships **no gameplay content of its own** (see Section 2).

### 1.1 Consumer Mods (as of 2026-12-11)

| Mod | Role | Dependency | Specification |
|---|---|---|---|
| **Space-Marine-Mod** (working title) | **First real consumer (decision)**, most fleshed out | Hard | `Space-Marine-Mod/Spezifikation.md` |
| Cyber-Mod (Cyberware + Cyberpunk 2077) | **Second consumer; its validation unlocks API 1.0 (decision v0.10)**, not yet specified | Hard | – |
| Magic-Mod (working title) | Sacrificing body parts, Blank value | **Hard** | `Magie-Mod/Spezifikation.md` |
| Combat Overhaul | No dependency; implants can reference its resistance attributes when installed (see 8.1) | None | `Combat-Overhaul/Spezifikation.md` |
| Third-party mods | Against the API jar, hard or optional (see 17.4) | Optional / Hard | – |

Consumer mod requirements and where they are satisfied are tracked in Section 20.

**Differentiation from existing mods:**
- Cyberware: Reforged, Cyberware CE (ports of original Cyberware to 1.21.1), Create-Cybernetics, Synthetics: standalone cyberware content mods, not a library.
- Chest Cavity: extracting and inserting organs from mobs.
- Model Injuries (1.21.1): injury system for bones, organs, and limbs.
- None of these is a shared library for other mods. The niche is open.
- Original Cyberware is MIT-licensed and may serve as a code reference.

## 2. Constraints

- NeoForge 1.21.1, **0 Mixins**
- **No custom art assets.** Placeholders (gray boxes, solid-color textures) are generated via script. An artist can replace everything later via resource packs. Only the example mod has its own art (`example/art`).
- No hard dependencies; **intentionally no GeckoLib**
- High code quality, TDD, core logic testable in pure Java wherever possible
- **No magic numbers (adopted from Mendel's Menagerie):** All numeric values live in datapack JSON. Numbers listed in this document are defaults.
- **Cleanly uninstallable** (see 19.2)
- **No content, opinionated shared mechanics (decision, reworded v0.10):** The library ships no implants, slot categories, resources or other consumer content. It does ship **opinionated shared mechanics** that every consumer inherits: the natural body and its default deficits (9), the radial menu and its hotkeys (8.3), the HUD (13.1) and corpses (16.2). It registers these shared-infrastructure items and entities:
  1. Items for **natural body parts** (owned by no single consumer mod, see 12)
  2. The **generic implant item** (carrier for data-driven implants, see 14.2)
  3. A reusable **GUI component** (see 13)
  4. The **corpse** entity (see 16.2)

## 3. Glossary

| Term | Identifier | Meaning |
|---|---|---|
| Body | `body` | Complete anatomical state (Data Attachment or part of a corpse) |
| Body Holder | `body_holder` | Anything that owns a body: a `LivingEntity` (players; humanoid mobs since v0.10, see 4.1) or a `corpse` |
| Body View | `BodyView` | Immutable read-only view of a body exposed to external mods (see 17.1) |
| Anatomy | – | Parts, implants, and markers. Changes **only through procedures** (see 17.1) |
| Runtime Values | – | Resources, inactive reasons, toggle states, hotkeys, grace timers. Mutated via dedicated API methods |
| Body Part | `body_part` | Removable, visible limb (`left_arm`, `right_arm`, `left_leg`, `right_leg`) |
| Organ / System | `body_part` (kind `organ`) | Functional internal/sensory part with little or no dedicated model geometry (eyes, ears, heart, …) |
| Side | `side` | `left` or `right` for paired parts |
| State | `state` | `natural`, `missing`, or `replaced` |
| Function | `function` | Capability a part provides to the body. **Deficits bind to functions, not parts** (see 4.4) |
| Deficit Rule | `deficit` | Rule defined by a condition over missing functions, priority/replaces, and resulting effects (see 9) |
| Disabled State | `disabled` | Temporarily deactivated implant (e.g., EMP); one of the inactive reasons (see 8.4) |
| Inactive State | `inactive` | An implant is inactive while at least one **inactive reason** applies (`disabled`, `unpowered`, or mod-defined): no functions, no effects, no attributes/bonuses. `toggled_off` only switches off the effects a toggle controls (see 8.4) |
| Upkeep | `upkeep` | Per-tick cost an implant draws from a `pool` to stay powered; unpowered implants become inactive (see 6.2) |
| Variant | `variant` | Named patch of an implant definition (e.g., `scavenged`), stored on the item and instance (see 5.1) |
| Requirements | `requirements` | Server-only situational gate on an effect: body conditions and vanilla predicates (see 8.2) |
| Hotkey | `hotkey` | Any key, mouse button or modifier+key a player assigns to an ability in the radial menu; stored server-side (see 8.3) |
| Vital Deficit | `vital` | Deficit rule flagged as life-threatening; drives fatal warnings, respawn restore and the `permanent` ban (see 9.1) |
| View Blocks | `fov`, `zoom` | Client-applied continuous effects that change the owner's field of view or zoom the view in levels (see 8.6) |
| Concealment | `conceal` | Effect that removes matching implants/parts from the appearance other players receive (see 11.6) |
| Marker | `marker` | Persistent tag on a body or part; survives procedures and death (see 4.5) |
| Origin | `origin` | Provenance of a part/implant: a **player** or a **mob type** (see 4.6) |
| Freshness | `freshness` | Decay progress of an unperfused biological item or corpse content (see 12.1) |
| Implant | `implant` | Datapack registry entry, either a replacement or an extension |
| Implant Instance | `implant_instance` | A specific installed occurrence of an implant, identified by a stable **Instance ID (UUID)** and **Slot Address** (see 5) |
| Slot Address | `slot_address` | Unique path identifying a slot on a part, region, or host implant instance |
| Replacement | `replacement` | Replaces a body part or organ |
| Extension | `extension` | Occupies an extension slot without replacing a part |
| Extension Slot | `slot` | Socket on a body part, region, or implant |
| Slot Category | `slot_category` | Type of slot (e.g., weapon, sensor) restricting which extensions fit |
| Effect Building Block | `effect_type` | Code-registered, data-parameterized effect (modeled on 1.21 enchantment effects) |
| Condition Type | `condition_type` | Code-registered predicate type for JSON conditions |
| Procedure Step Type | `procedure_step_type` | Code-registered step type for procedures |
| Resource | `resource` | Either an `allocation` (static reservation with soft-cap overflow tiers) or a `pool` (dynamic lazy-regenerating value) (see 6) |
| Clock | `clock` | `world_time` (world game time) or `play_time` (player online time) (see 6.1) |
| Maturation Counter | `maturation` | Clock-driven growth/ripening counter on an implant instance (e.g., Progenoid Gland) |
| Procedure | `procedure` | Planned batch of anatomical mutations, **with duration** (see 7) |
| Procedure Context | `procedure_context` | Patient, optional surgeon, and optional world location of a procedure |
| Grace Period | `grace_period` | Countdown until death while a deficit rule with a `lethal` block is active (e.g., `no_circulation`; see 9.7) |
| Corpse | `corpse` | Lying player-model entity left on death, holding a copy of the body (see 16.2) |
| Appearance | `appearance` | Public subset of a body synced to other players |
| Patch | `*_patches` | Composable partial override of a data file applied before Codec validation (see 14.5) |

## 4. Body Model

### 4.1 Who Has a Body? (Decision)
- The API attaches a body to any **body holder**: a `LivingEntity` or a **corpse**. Procedures, queries, and rendering operate on the body rather than hardcoding entity types.
- **Every player and corpse has a body. A mob has one only once it was given one**; until then nothing is stored on it (v0.10, M10).
- **Humanoid mob bodies before 1.0 (decision v0.10, scope "appearance + effects + drops"):** Humanoid mobs (Zombie, Skeleton, Piglin, …) share the player model skeleton, so rendering and hitboxes are nearly free. A mob body:
  - is assigned by the API or by a data-driven spawn loadout (`anatomica/mob_loadout/`, entity type or entity tag → weighted implant/part sets with chances);
  - renders missing parts, replacements, visible implants and the skinless look with the same layers as players (11.8), and adapts the hitbox (10);
  - applies implant attributes, continuous effects and hooks (8); `play_time` falls back to `world_time` for mobs (6.1);
  - routes implants on death through `on_death` (16.1): `corpse` falls back to `drop`, and `drop` honors the drop `chance`;
  - **Assignment (M10a):** only mobs in the entity type tag `anatomica:humanoid_mobs` (zombie, husk, drowned, zombie villager, skeleton, stray, bogged, wither skeleton, piglin, piglin brute, zombified piglin; extensible). A spawn marks the mob, its first tick rolls; mobs that existed before never roll. Every matching loadout rolls on its own and the results add up: missing parts, then replacements, then extensions, with slots and install conditions as for players; an entry that does not fit is left out. `MobBodyAssignEvent` fires before the body is written. `on_install` hooks do not run. A mob at full health stays at full health;
  - is kept on **conversion** (zombie to drowned) if the new type is in the tag, and lost without drops otherwise (cured zombie villager);
  - gets **no deficits** beyond rendering and hitbox, **no procedures while alive**, no abilities, keybinds, HUD or main-arm handling. AI reactions to missing parts belong in consumer mods.
- Player-only features are listed per section; everything else applies to any body holder.

### 4.2 Parts and Default Functions (Decision)

**Tier 1: Body Parts (removable, visible)**

| ID | Default Function | Notes |
|---|---|---|
| `left_arm`, `right_arm` | `left_hand` / `right_hand` | Includes hand. Arm and hand are a single part and single function (decision), matching the Minecraft model. |
| `left_leg`, `right_leg` | `left_locomotion` / `right_locomotion` | Includes foot. |

Head and torso are **regions** and are not removable.

**Tier 2: Organs and Systems**

| ID | Default Function | Removable? |
|---|---|---|
| `left_eye`, `right_eye` | `left_sight` / `right_sight` | Yes, individually |
| `left_ear`, `right_ear` | `left_hearing` / `right_hearing` | Yes, individually |
| `heart` | `circulation` | Yes (vital, see 9.7) |
| `lungs` | `respiration` | Yes (vital, see 9.14) |
| `digestion` | `digestion` | Yes |
| `skin` | `integument` | **Yes (v0.10)**; see 9.13 |
| `skeleton` | – | No; replaceable or extensible only |
| `muscles` | – | No; replaceable or extensible only |
| `nervous_system` | – | No; replaceable or extensible only |
| `brain` | – | No; extensible only |

- **Skin is removable (decision v0.10):** It provides `integument`; losing it activates `no_skin` (9.13) and the skinless look (11.7).
- **Non-removable systems have no default functions (decision).** Because they can never be missing, no deficit would attach to them. They remain valid targets for replacements (e.g., Custodes) and hosts for extension slots. Functions can always be added later without breaking compatibility, whereas removing them from a stable API would be a breaking change.
- Rejected: paired eyes and ears as single combined parts.
- The list of parts, their functions, removability, and deficits are **data-driven** (see 14). Mods and modpacks can extend or adjust them via patches.

### 4.3 States (Decision)
Every body part and organ is in exactly one state:
- **`natural`**, with an **origin** (own or foreign part, see 4.6)
- **`missing`**
- **`replaced`**: replaced by a replacement implant instance

### 4.4 Functions (Decision)
- **Default set: 12 functions** (11 until v0.9; `integument` added in v0.10), all in the `anatomica` namespace:
  `left_hand`, `right_hand`, `left_locomotion`, `right_locomotion`, `left_sight`, `right_sight`, `left_hearing`, `right_hearing`, `circulation`, `respiration`, `digestion`, `integument`.
- **Deficits bind to functions, not parts.** A deficit rule activates when its condition over missing functions holds (see 9).
- Sources of a function:
  - A natural part (default functions from 4.2)
  - A replacement implant (inherits the replaced part's default functions by default; opt-out supported)
  - **An extension** that supplies an extra function (via the `provides_function` effect building block)
- **An inactive implant (any reason) provides no functions** (see 8.4). An unpowered cyber-leg therefore counts as a missing leg, and an unpowered artificial heart starts the vital grace timer.
- **Example (Space-Marine-Mod):** The Secondary Heart provides `circulation`. If the primary heart is missing, `circulation` remains present and no lethal grace period starts.
- Functions are data (`anatomica/function/`). Mods may define custom functions.
- Functions are strictly **boolean (present/absent)**; there are no fractional functions. Gradations emerge via sidedness (one leg vs. both legs) and deficit rules.

### 4.5 Markers (Decision)
- **Markers** are IDs with optional payload data attached by a mod to the **body** or to an **individual part**.
- They **survive procedures and death**, regardless of `keepInventory`. Only a procedure step `remove_marker` or an admin command removes them.
- Examples:
  - Space-Marine-Mod: `astartes_path` on the body permanently locks out the Custodes path.
  - Magic-Mod: `permanent` on a missing part (sacrifice); the part stays `missing` even across death (see 16.1).
- **`permanent` is forbidden on vital parts (v0.10):** Adding `permanent` to a part whose absence would activate a **`vital`** deficit rule (9.1) is a validation **error**, whatever the part's current state (natural, missing or replaced). A vital part can therefore never stay missing across death; a mod that sacrifices a heart installs a replacement in the same procedure, and the replacement's `on_death` routing decides what happens later.
- Conditions can query markers (see 5).
- Markers are **not visible to other players** (see 15.2).

### 4.6 Origin (Decision)
- An origin is either a **player** (profile with UUID and skin) or a **mob type** (entity type ID).
- Mob origin is stored in MVP without custom mob-limb rendering yet; intended for future Magic-Mod communion (biological implants harvested from mob parts).
- **Origin is a public Data Component of the library.** Consumer mods may attach it to their own items (e.g., Space-Marine-Mod's **Tissue Sample**).
- **Implants may carry an origin**, e.g., Custodes organs grown from the recipient's tissue sample.
- Built-in condition **`origin_matches_recipient`**: the implant can only be installed into the body it originated from.

### 4.7 Query API (Decision)
Public, read-only interface via `BodyView` (see 17.1), exposing:
- State, origin, and markers of every part (and body-level markers)
- Active functions
- Installed implant instances (with Instance ID, Slot Address, inactive reasons, variant, toggle states, stored item), **filterable and countable by tags** (e.g., Magic-Mod Blank value = count of `mechanical`)
- "Body unmodified" check (all parts natural with self-origin, no extensions, no excluded markers)
- Active deficit rules and remaining vital grace timers
- Resources (allocation used/max/overflow tier; pool current/max/net rate), maturation counters, timestamps

The same queries are exposed as **JSON conditions** (see 5).

## 5. Replacements and Extensions (Decision)

- **Replacement** swaps out a part (cyber-arm instead of arm, left cyber-eye, artificial heart, Custodes skeleton).
- **Extension** occupies an extension slot (arm blades, time dilator, secondary heart, multi-lung).
- **Slots:**
  - **Natural parts have few slots**; replacements offer more, creating an incentive to replace healthy limbs.
  - **Regions** (head, torso) also provide slots.
  - **Implants themselves can provide slots.** Example (Space-Marine-Mod): a foundational organ in the torso unlocks slots for downstream organs, producing the strict implantation sequence naturally.
- **Categories:** Every slot has a **category**, and every extension specifies which categories it fits. Categories are data (`slot_category`); the library ships none by default. An uncategorized slot accepts any extension.
- **Instance Identity & Duplicates (decision v0.9):**
  - **Duplicate extensions are allowed** across distinct compatible slots (e.g., two battery packs in two torso slots, or twin weapon mounts).
  - Every installed implant instance has a stable **Instance ID (UUID)** and a **Slot Address** (or target part ID for replacements). All API operations (`disable`, `maturation`, `remove_extension`, etc.) address instances by Instance ID or Slot Address.
  - Implants that must be unique per body simply declare a condition forbidding duplicates (e.g., `not has_implant(self)`).
- **Conditions** per implant (in addition to slot categories):
  - Requires a replacement or natural part at a given location (e.g., Marine-Mod Occulobe requires **both** eyes natural)
  - Requires or forbids implant X or tag Y
  - Marker present or absent
  - Body unmodified (Custodes)
  - `origin_matches_recipient` (Custodes)
  - Cooldown since implant X or since the last procedure on the body, with selectable clock (see 6.1)
  - Function present
  - Composable via boolean `and`/`or`/`not`. Mods may register custom `condition_type`s (see 17.2).
- **Cascade:** When a part or host implant is removed or replaced while its slots are occupied, or when an installed implant's condition becomes invalid, affected extensions are automatically removed in the same procedure. Validation reports this as a warning.
- **Tags:** Implants carry tags (e.g., `mechanical`, `biological`) referenced by conditions and queries. The `biological` tag also controls decay (see 12.1). See 5.2.

### 5.1 Variants (Decision v0.10)
- An implant may define **`variants`**, an object keyed by variant ID (e.g., `scavenged`, `military`). Each variant is a **patch** of the implant definition using the composable rules of 14.5 (cost, resources, effects, tags, `visual`, conditions).
- The variant ID is stored on the item (Data Component) and on the installed instance; the effective definition is base + variant patch, resolved after `implant_patches/`.
- An unknown variant ID falls back to the base definition with a log warning (resilience, 15.1).
- Queries and conditions can test the variant (`has_implant` gains an optional `variant`).
- **Limits (M8):** a variant cannot change `kind`, the targets or the slot categories (load error, the variant is dropped), so an installed body stays structurally valid when a variant goes missing. `"stacking": "scaled_per_variant"` counts only copies of the same variant (8.2).

### 5.2 Tags and Shared Vocabulary (Decision v0.10)
- **Tag files:** `data/<ns>/tags/anatomica/implant/<tag>.json` in vanilla tag format (`values`, `replace`, `#tag` references) are merged with the inline `tags` of each implant. Modpacks can tag another mod's implants with one file instead of one patch per implant.
- **Shared vocabulary:** The library documents (and reserves) `anatomica:mechanical` (machine/cybernetic) and `anatomica:biological` (organic; controls decay). Consumer mods use these instead of inventing competing tags; mod-specific tags live in the mod's namespace.

## 6. Resources and Time (Decision)

- The library imposes **no built-in limit** on how many implants a player may install. It provides a general **resource framework**, and each mod defines its own resources.
- **Two explicit resource modes (decision v0.9):**
  1. **`allocation` (Capacity):** Static reservation summed across installed implants (`used`) against a `max` (base + implant modifiers). No regeneration. Supports **soft-cap overflow tiers** where each tier attaches effect building blocks (see 8) when `used > max` (e.g., Cyber-Mod Cyberware Capacity & Cyberpsychosis).
  2. **`pool` (Consumable):** Dynamic `current` value bounded by `[0, max]`, lazily regenerated via timestamps, drained passively by active/continuous implants, and spent per activation by active abilities (e.g., Cyber-Mod Energy). When `current` hits `0` while passive drain exceeds regeneration, fires `ResourceDepletedEvent` so implants/mods can suspend passive effects or trigger disable.
- **Interaction with the inactive state (decision v0.9, generalized v0.10 to every inactive reason, see 8.4):**
  - An inactive implant **continues to occupy its `allocation` cost** (the hardware is still physically wired into the body, so an EMP cannot "cure" Cyberpsychosis).
  - An inactive implant **stops all `pool` drain and regeneration** and **ceases to grant `max` bonuses** on both `allocation` and `pool` resources (meaning disabling a capacity-boosting stabilizer can naturally push a player into overflow). Exception: an `unpowered` implant keeps no upkeep drain but is re-evaluated by 6.2.
- **Attribute-based max (decision v0.10):** A resource may name a `max_attribute` (an attribute registered by a consumer mod). Its current value is added to `base_max` + implant modifiers, so potions, gear and other mods can change capacity. An unregistered attribute is skipped with a warning (8.1). Attribute changes checkpoint the pool like any rate change. The attribute value of a checkpoint is stored with it, so the old rates stay known and a login does not clamp the pool before equipment attributes are back (M8).
- Resources are **runtime values**, mutated via dedicated API methods (not procedures, see 17.1).
- Planned usage (outside the library):
  - Cyber-Mod: `allocation` Capacity with Cyberpsychosis overflow tiers, and `pool` Energy for active abilities.
  - Space-Marine-Mod: no point cap — governed by implantation order (slots), cooldowns (conditions), and surgical risk (events).
- Lazy timestamp-based calculation wherever possible (as in Mendel's Menagerie). **Pools always run on `world_time`** (M3): a stored `current` plus `last_updated` is a checkpoint, and every rate change (install, removal, inactive start or end, toggle, spend, set, `max_attribute` change, game-mode change into or out of Creative/Spectator) checkpoints first at the old rates. A pool a body never used whose `max` is 0 is not stored.

### 6.1 Clocks and Maturation Counters (Decision)
- **Two clocks:**
  - **`world_time`**: World game time. Advances continuously, even while the player is offline. Used for **decay** (12.1), **disable durations** (8.4), and **corpse lifetimes** (16.2).
  - **`play_time`**: Player online playtime read from Vanilla statistic `minecraft:play_time`. Advances only while the player is online. Used for Space-Marine-Mod **maturation and surgical cooldowns** so self-termination and logging out cannot speed them up.
  - On corpses, `play_time` is frozen.
  - On mob bodies (v0.10), `play_time` falls back to `world_time` (mobs have no statistics).
- **Per-instance timestamps** recorded in both clocks: installation time and last procedure time on the body.
- **Maturation counters:** An implant may define one or more maturation counters (clock, duration, optional stages). Examples: Progenoid Gland (mature gene-seed), staged growth after growth organs. Supports queries, a "stage reached" event, and reset via procedure step.
- Cooldowns and maturation counters are calculated lazily. A counter's stored `elapsed_ticks` is progress banked before the current segment; `started_world_time`/`started_play_time` anchor the current segment (M3). A counter never written counts from installation. Maturation **keeps running while the implant is inactive** (any reason).
- `world_time` is the **overworld** game time, identical in every dimension; elapsed time is `max(0, now − anchor)`, so a reset statistics file never makes progress negative.

### 6.2 Power Upkeep (Decision v0.10)
- An implant may declare **`upkeep`**: `{ "resource": <pool id>, "per_tick": <amount>, "priority": <int>, "restart_above": <fraction of max> }`.
- While powered, upkeep counts as pool drain. When the pool cannot cover the total upkeep, implants become inactive with reason **`unpowered`**, **lowest `priority` first** (ties by instance ID), until the remaining upkeep is covered by regeneration and the current value.
- **Hysteresis:** an unpowered implant powers back on only once the pool reaches `restart_above × max`, so implants do not flicker on and off. `restart_above` defaults from `model/power.json`.
- **Lazy evaluation:** the time until the pool reaches 0 (and until it reaches each restart threshold) is computed from the checkpoint and the current rates, so no per-tick ticking is needed; the runtime checks at those moments and at every checkpoint (install, removal, inactive change, spend, set).
- Consequences follow from the inactive rules: an unpowered replacement loses its functions (deficits apply, a heart starts the grace timer), effects stop, `ResourceDepletedEvent` still fires, and `ImplantInactiveEvent` reports the `unpowered` reason.
- **Order at an empty pool (M8):** `ResourceDepletedEvent`, then draining toggles switch off (8.3), then upkeep is shed by priority, so an optional ability never costs someone their heart. An implant whose shedding would not improve the rate (a generator) is skipped. At a restart threshold the **highest** priority powers on first. A pool with `max` 0 restarts nothing; a load warning names an implant whose upkeep uses a pool that only it provides.
- `max_catch_up_steps` in `model/power.json` caps the events settled after a long logout; repeating on/off cycles are skipped as a whole (Spike 16).
- Mobs: upkeep applies to mob bodies too (4.1).

### 6.3 Free Power in Creative and Spectator (Decision v0.10)
- While the holder is in **Creative or Spectator** mode, **no `pool` is consumed**: ability and toggle `costs`, passive drain, toggle drain and upkeep (6.2) are free, so implants are never `unpowered`, and abilities never fail for lack of resources. Regeneration continues normally.
- Entering or leaving these modes **checkpoints** every pool first (6), so time spent in Creative never charges or refunds drain afterwards.
- Cooldowns, `allocation` usage and overflow tiers are unchanged: overflow tiers keep applying in Creative/Spectator (9.7 suspends only deficits). `ResourceDepletedEvent` does not fire while free.
- Matches Cyberware's Creative power immunity and Anatomica's deficit suspension (9.7).

## 7. Procedures (Decision)

Procedures are the **only way to modify anatomy** (see 17.1).

### 7.1 Context
- **Patient:** a body holder (player or corpse).
- **Surgeon** (optional): e.g., another player acting as apothecary. The library enforces no rule here ("no self-surgery" is a Space-Marine-Mod rule).
- **Location** (optional): e.g., a machine block position. **Machine-less procedures** are allowed (e.g., Magic-Mod sacrifices).

### 7.2 Steps
`remove`, `install`, `replace`, `add_extension`, `remove_extension`, `add_marker`, `remove_marker`, `reset_maturation`, `extract` (extract matured output from a maturation counter, e.g., harvesting gene-seed from a living player). Mods may register custom `procedure_step_type`s (see 17.2).

- **Natural body part items:** Both `install` (onto a `missing` part) and `replace` (onto a `natural`/`replaced` part) accept **natural body part items** as well as replacement implants, enabling re-attachment or transplantation (own or foreign). Standard checks apply: matching side, not rotten, conditions met.
- `remove_extension` targets an installed extension by Instance ID (UUID) or Slot Address.

### 7.3 Phases (Refined in v0.9)
1. **Plan and Validate:**
   - **Sequential virtual-body simulation (v0.9):** Multi-step procedures are simulated step-by-step on a virtual copy of the body so later steps see slots and states produced by earlier steps, while body-wide warnings (fatal deficits, soft-locks, soft-cap overflow, cascades) are evaluated against the **resulting final body state**.
   - Returns structured messages with a machine-readable code and translatable text:
     - **Errors** (blocked): missing slot, category mismatch, unmet condition (cooldown, marker, origin, etc.), non-removable part, wrong side, rotten part, body already locked by a running procedure, `permanent` on a vital part (4.5, v0.10).
     - **Warnings** (permitted, risky): fatal (the result activates a `vital` deficit rule, 9.1), surgical death risk (from events), soft-cap overflow, cascade removal, and `function_lost` for each function the final body no longer has (`ValidationResult.lostFunctions()`).
   - Mods may append custom errors or warnings via the validation event.
   - Warnings must be explicitly acknowledged when starting; how the player confirms them is up to the mod.
2. **Start:** Locks the body against concurrent procedures and calls the optional `lock()` hook on the `ProcedureItemSource` (see 7.4).
3. **Run:** Arbitrary duration **driven by the mod** (e.g., Space-Marine-Mod heartbeat minigame). The library performs no anatomical changes during this phase.
4. **Complete or Abort/Fail:**
   - **Complete (v0.9):** Atomically **re-validates** the procedure (confirming source items still exist, have not rotted, and conditions still hold), then applies all steps at once and consumes/emits items — all or nothing. If re-validation fails, `complete()` aborts cleanly, unlocks the source, and fires the abort event.
   - **Abort / Fail:** Anatomy remains unchanged, `unlock()` is called on the source, and mod-defined failure consequences run.
- An instant procedure simply starts and completes in the same tick.
- **Running procedures are not persisted.** If the patient or surgeon logs out, the patient dies, or the server stops, the procedure is automatically aborted (unlocking sources and firing the abort event).
- Entirely server-side.

### 7.4 Source and Sink
- Mods supply `ProcedureItemSource` and `ProcedureItemSink` implementations defining where implants/parts come from and where removed parts go: player inventory, container, ground drop, or **consumed** (destroyed, e.g., Magic-Mod sacrifice).
- **Crash-safe slot locking (v0.9):** `ProcedureItemSource` exposes optional `lock()` and `unlock()` hooks called on procedure `start()` and `complete()`/`abort()`. Machines can prevent mid-surgery item removal without taking items into transient memory (so a hard server crash never loses items).
- **Built-in sinks (v0.10):** player inventory (exists), `CONSUME` (destroy, exists), and **drop at a position** (`ProcedureItemSink.dropAt(level, pos)`), so combat dismemberment needs no custom sink.

### 7.5 Hooking
- **Via NeoForge events (decision):** pre-procedure (augment validation, veto, assign risk), in-progress (progress ticks, cancellation), post-procedure (complications, side effects). Full event list in 17.2.
- Space-Marine-Mod hooks machine risk and its minigame here.

### 7.6 Totem of Undying (Decision)
If surgical risk results in death while the patient holds a Totem of Undying, the Totem event determines the outcome:
- **`guaranteed_success` (library default):** Totem is consumed (with Vanilla animation), patient survives, procedure succeeds.
- **`survive_only`:** Totem is consumed, patient survives, procedure fails.
- **`no_effect`:** Totem does not trigger.
- **`custom_handling`:** Totem is consumed, patient survives, and **the mod controls continuation** of the running procedure. Example (Space-Marine-Mod): minigame vitality rebounds to a partial value while progress is kept.
- Validation reports whether a Totem is available and which outcome applies.

- **New warnings during a run (0.3.0):** `complete()` re-validates but only stops for errors. `complete(WarningPolicy.REJECT_FATAL)` also aborts (`REVALIDATION_FAILED`) if the result has become fatal since the start, for example because a second heart was disabled. `revalidate()` returns the current messages without ending the procedure.

### 7.7 Instant Procedures and Data-Driven Surgery (Decision v0.10)
- **Instant helper:** `procedures().applyInstant(holder, steps, sink, cause)` validates, starts and completes in one call. Warnings must still be acknowledged explicitly (`acknowledge(...)` or `acknowledgeAll()`), so code cannot cause a fatal change by accident. The **`cause`** (`ProcedureCause`: `surgery`, `injury`, `effect`, `command`, or a mod-defined ID) is carried in every procedure event, so listeners can tell surgery from dismemberment. **API (M8):** `applyInstant` returns an `InstantProcedure` (`validation()`, `acknowledge(...)`, `acknowledgeAll()`, `apply()`); an unacknowledged warning rejects `apply()`. Items for install steps come from the steps themselves. `ProcedureItemSink.dropAt(level, pos)` drops into the world. Library commands use the cause `command`.
- **JSON surgery action:** the action `anatomica:procedure` runs one or more steps (e.g., `remove` the left eye) as an instant procedure with cause `effect`, from hooks and abilities. Guards:
  - refused (no change, logged at debug) while the body is locked by a running procedure, from **any lifecycle hook** (8.2) and from hooks a lifecycle hook triggers (a wound dealt by `on_install`), so procedures are never nested, and on **living mob bodies** (4.1: no procedures while alive);
  - steps that would produce a fatal warning require `"allow_fatal": true` in the JSON, judged at the start and again at the end like `perform`; other warnings are accepted;
  - removed items go to `sink`: `drop` (default, at the holder's position), `consume`, or `inventory`.
- **`perform` (0.3.0):** `procedures().perform(procedure, WarningPolicy)` validates, starts and completes any procedure in one call and returns a `ProcedureOutcome` (`APPLIED`, `BUSY`, `INVALID`, `FATAL`, `CANCELLED`, plus a text for the player) instead of throwing. The policy judges the validation at the start and the one at the end, so warnings that differ each time need no acknowledgement. `onSelf(player)` prepares the builder for a player who operates on themselves. A dead player who has not respawned is `patient_unavailable` (0.3.0): the respawned body is already decided.
- **Steps (M8):** `remove`, `install` and `replace` (`part`, plus either `implant` with an optional `variant`, or `"natural": true` for the holder's own part), `add_extension` (`slot`, `implant`, `variant`), `remove_extension` (`slot`, or `"slot": "self"` for the implant that runs the action, 0.3.0), `add_marker` (`marker`, optional `part` and `payload`) and `remove_marker`. Slots are part slots such as `anatomica:torso#bay_a`. The action creates the items it installs. `reset_maturation`, `extract` and custom steps need an Instance ID or code and are parse errors.
- Once a hook has removed an implant, the implant's remaining hooks for the same event no longer run; the other actions of the running hook do.
- Validation errors (missing slot, non-removable part, …) cancel the action silently with a debug log; `ProcedureEvent.Validate` still fires so mods can veto.

## 8. Effects (Decision)

### 8.1 Three Kinds
1. **Attributes:** **transient modifiers** with dedicated IDs, always recomputed from body state so nothing lingers after uninstall. Since 1.20.5/1.21 Vanilla covers many stats natively (`scale`, `step_height`, `jump_strength`, `gravity`, `safe_fall_distance`, `block_interaction_range`, `mining_efficiency`, `oxygen_bonus`, `movement_speed`, `burning_time`, `sneaking_speed`).
   - **External mod attributes are optional:** If an implant references an unregistered attribute (e.g., `slash_resistance` from Combat Overhaul when not installed), that entry is skipped with a log warning — never a load error.
2. **Event Hooks:** on damage taken, on attack, on jump, on tick (with interval), on eat; on death lands with M4. **v0.10:** lifecycle hooks and a before-damage hook (8.2).
   - **Damage hooks (v0.10):** `on_damage_taken` and `on_attack` receive the **damage source** and accept an optional `damage_types` filter (damage-type IDs or `#tags`). While the actions of one of these hooks run, they do not trigger the same hook of the same holder again, so hooks cannot loop; the results of `on_incoming_damage` (`scale`, `add`, `cancel`) still apply. The new **`on_incoming_damage`** hook runs before damage is applied (NeoForge `LivingIncomingDamageEvent`, verified in `_refs`) and may, in addition to actions, set a result: `scale` (multiplier), `add` (flat), `cancel`, and `reflect` (fraction dealt back to the attacker as thorns damage). Results from several implants combine in a defined order: `cancel` wins, then all `add`, then the product of all `scale`; `reflect` sums. The deficit block `damage_taken` (9.13) joins as one more `scale`.
3. **Active Abilities:** with cooldowns and resource costs from the resource framework.

### 8.2 Effect Building Blocks
- Effects are composed from **code-registered building blocks** with JSON parameters, modeled on 1.21 data-driven enchantments. Examples: `attribute_modifier`, `mob_effect`, `on_damage_taken`, `on_attack`, `on_jump`, `on_tick`, `on_eat`, `prevent_death`, `active_ability`, `provides_function`.
- Specialized behavior is supplied by mods as **custom registered building blocks** (e.g., Space-Marine-Mod acid spit and Sus-an Membrane suspended animation).
- **Built-ins (M3):** continuous `provides_function`, `attribute_modifier`, `mob_effect`; hooks `on_damage_taken`, `on_attack`, `on_jump`, `on_eat`, `on_tick` (`interval`), each with optional `chance` and an `actions` object; `active_ability` (`input`, `cooldown`, `costs`, `actions`); actions `apply_mob_effect`, `disable` (`target: self|implant|tag`, `select: all|random`), `resource_change`. **M4:** hook `on_death` (`actions`; runs for a death that really happens, before routing) and `prevent_death` (implants only: `health` after the save, default 1.0; `cooldown` ticks, stored in the instance's cooldowns as `anatomica:prevent_death/<key>`; optional `actions`). `prevent_death` cancels the death after a Vanilla Totem had its chance; inactive implants and damage that bypasses invulnerability (`/kill`, Void) are not prevented; a save restarts every vital grace timer.
- **Custom `anatomica:effect_type`s are actions** (run inside hooks and abilities); custom continuous blocks may follow later. Types are server-only; clients see custom actions as opaque.
- Continuous mob effects use a finite duration that is refreshed (`model/runtime.json`); the library only ever removes its own instance and restores a weaker hidden one, never a beacon or potion effect.
- Overflow tiers may use attribute modifiers, mob effects and hooks, but not `provides_function` or `active_ability`.
- **Requirements (decision v0.10):** Every effect, hook and ability except `provides_function` and the view blocks `fov`/`zoom`/`cover_sight` (8.6, 9.10) may carry **`requirements`** (these stay unconditional because the client evaluates them): a body condition (5) and/or **vanilla predicates** (`minecraft:predicate` references or inline loot conditions such as `weather_check`, `time_check`, `location_check`, `entity_properties`, including equipment and active mob effects). Continuous effects apply only while their requirements hold (re-checked on the runtime poll, `model/runtime.json`); hooks and abilities check them when they fire. Requirements are **server-only**: they are stripped from the client projection of an implant (`SERVER_ONLY_KEYS`), and a continuous effect whose requirements fail is reconciled away on the server. The predicate bridge lives in `:neoforge` (it needs a `LootContext`); `:core` sees it as an opaque server-side condition. **Spike 14.**
- **Action set (decision v0.10):** In addition to `apply_mob_effect`, `disable` and `resource_change`, the library ships actions modeled on 1.21 enchantment entity effects: `damage` and `heal` (`target: self|attacker|target`, damage type), `remove_mob_effect` (effect IDs or `#tags`), `air` (add/set), `food` (hunger, saturation, exhaustion), `play_sound`, `spawn_particles`, `impulse` (velocity), `ignite`/`extinguish`, `procedure` (7.7), and **`run_function`** (runs a datapack function as the holder, as an escape hatch). Spike 14 (GO): `play_sound` and `spawn_particles` reuse the vanilla `EnchantmentEntityEffect` codecs and `apply` with an empty item owned by the holder (the level is the copy count); the other actions are implemented in the library with the same JSON shapes.
- **Mob-effect immunity (v0.10):** continuous block `effect_immunity` (effect IDs or `#tags`) cancels matching effects via NeoForge's applicability event and removes them when the block becomes active.
- **Lifecycle hooks (decision v0.10):** `on_install`, `on_remove` (run after the procedure committed), `on_inactive` and `on_active` (any inactive reason, the reason is available to actions), and `on_respawn`. Lifecycle hooks may not start procedures (`procedure` action refused, 7.7), which rules out nesting.
- **Copy-count scaling (decision v0.10):** Numeric parameters accept a **level-based value** in the style of 1.21 enchantments (`{"type": "linear", "base": …, "per_level_above_first": …}`, `clamped`, `lookup`), where the level is the **number of active copies** of the same implant (optionally the same variant) on the body. Continuous effects from duplicates then apply **once with the scaled value** when the implant sets `"stacking": "scaled"`; the default `"stacking": "each"` keeps today's behavior (every copy applies separately).

### 8.3 Activating Active Abilities (Refined in v0.10)
- **Radial menu with any number of hotkeys (decision v0.10, replaces the 4 fixed ability keybinds of M3):** The library registers **one** Vanilla key mapping, the radial menu key. Everything else happens in the radial menu:
  - **Opening:** by default **hold** the key and release over an entry to activate it; client config `[radial] mode = HOLD|TOGGLE` switches to press-to-open/press-to-close. Esc closes without activating. A left click uses the entry in both modes; in `TOGGLE` it also closes the menu. The game is not paused and movement, jump, sneak and sprint keep working while the menu is open (Cyberware behavior), because the menu is a GUI layer and not a `Screen` (Spike 19).
  - **Contents:** every active ability, toggle and `zoom` block (8.6) of the body, grouped by implant (with the host part), showing toggle state, cooldown arc, resource costs, assigned hotkey, and inactive entries greyed out with their reason (8.4). The mouse wheel turns pages (`[radial] entries_per_page`, default 8).
  - **Hotkeys:** hover an entry and press **any key or extra mouse button, optionally with Shift/Ctrl/Alt**, to assign it; right-click to clear. A modifier alone is no hotkey, and the left and right mouse button can only be assigned by command. There is **no limit** on the number of hotkeys: each ability has at most one, and **one key may trigger several abilities**. With modifiers held, an exact match wins; otherwise the plain key counts, so hotkeys work while sneaking. A key that is already bound to a Vanilla or mod key mapping is accepted **only with a modifier**; the menu shows the conflict otherwise. A hotkey with a modifier keeps its key from the Vanilla mapping (Ctrl+E does not open the inventory). Movement keys, the menu key and Esc can never be assigned. Hotkeys fire only in-game (no screen open, not while typing), are detected from NeoForge `InputEvent.Key`/`InputEvent.MouseButton.Pre` (present in `_refs`), and send the same activation packet as before.
  - **Storage:** hotkey assignments are stored **server-side on the body**, per instance and ability or zoom ID, as names such as `g`, `ctrl+e` or `mouse4` (`ability_hotkeys`). The slot bindings of M3 (`ability_bindings`) are ignored on load. Like cooldowns (15.1), an implant's hotkeys travel with its item when it is removed and come back on reinstall.
- Implants may additionally bind to **Vanilla inputs**: mid-air jump, normal attack, double sneak.
- **Keys of mods (0.2.0):** a mod may connect its own key mapping to an ability with `RegisterAbilityKeysEvent`. The key only names the ability; the server activates it on the first implant, in install order, that is ready. Mods register nothing for hotkeys, which keep working next to it.
- **Holding (0.2.0):** every activation of an ability that is not a toggle ends with exactly one `AbilityEvent.Released`, after which the ability's `on_release` actions run if the implant still works. The client reports the key going up, also when a screen opens. The server lets go by itself when the holder dies, spectates or logs out, or the implant is removed or inactive. An activation without a key (radial menu, Vanilla input, command, API) is released at once. Releases are not rate-limited; one for something that is not held does nothing.
- The client sends an activation packet; the server verifies cooldown, resources (free in Creative/Spectator, 6.3), inactive state, `requirements` (8.2), and permissions.
- Double sneak is detected **server-side** from sneak edges (window in `model/abilities.json`) and cannot be reported by a client; mid-air jump and attack are reported by the client and re-checked on the server. Ability packets are rate-limited per player and ability; rejections never throw (Spike 9).
- **Toggle abilities (decision v0.10):** `active_ability` accepts `"mode": "toggle"` (default `"activate"`). A toggle stores its on/off state on the instance (persisted, default from `"initially": "on"|"off"`) and lists the IDs of the implant's effects it controls in `"controls"`. While off, those effects are inactive with reason `toggled_off`; **the implant's functions and other effects stay active** (switching off night vision does not blind a cyber-eye). A toggle may have `costs` (charged on switching on), a `drain_per_tick` while on (pool drain, 6) and a `cooldown`. The radial menu and HUD show the state. Switching is player-only; on mob bodies a toggle stays at its `initially` state, and one that an empty pool switched off stays off.

### 8.4 Inactive State and Reasons (Decision, generalized in v0.10)
- **One inactive state, many reasons (v0.10):** An implant instance is **inactive** while at least one implant-level reason applies (`toggled_off` is the one effect-level reason):
  - **`disabled`**: temporary, e.g., an EMP hit or Cyberpsychosis (Cyber-Mod). Set via API `(instanceId, duration)` or the `disable` action; expires via `world_time`.
  - **`unpowered`**: from power upkeep (6.2); clears itself at the restart threshold.
  - **`toggled_off`**: from a toggle ability (8.3); applies only to the effects the toggle controls, not to the whole implant. It fires the toggle-changed event, not `ImplantInactiveEvent`, and does not run `on_inactive`/`on_active`.
  - **mod-defined reasons**: any `ResourceLocation`, set and cleared through `AnatomicaApi.runtime().addInactiveReason(holder, instanceId, reason, Optional<duration>)` / `removeInactiveReason(...)`.
- An inactive implant provides **no functions, no effects, no attributes, and no abilities**; an inactive replacement also loses its inherited functions. Deficits activate immediately (if a left cyber-eye fails, the left half of the screen turns black).
- An inactive implant **keeps its provided slots**: it is still physical hardware, so extensions in those slots keep working (M3).
- Resource interaction (v0.9, all reasons in v0.10): still occupies `allocation` cost; stops `pool` drain/regeneration and ceases granting `max` bonuses (see 6).
- Inactive reasons are **runtime values** (not procedures). `disabled`, `toggled_off` and mod-defined reasons are **persisted** across logout (15.1) so relogging cannot clear them. `unpowered` is persisted too (changed in M8): pools run on `world_time` while the holder is offline, so the last interval cannot be settled without knowing who was unpowered, and relogging would restart implants below `restart_above`. It never travels on items.
- **API (v0.10):** `ImplantInstance.inactiveReasons()` replaces the single `disabled()` check (`isActive()` = no reasons); `disabled()` stays as a deprecated convenience until 1.0. Events `ImplantInactiveEvent.Start` (cancelable, carries the reason; cancelling has no effect for `unpowered`, because a listener cannot grant power the pool does not have) and `.End` replace `ImplantDisableEvent`, which is kept as a deprecated alias until 1.0.
- Inactive reasons clear on death (16.1), except `toggled_off`, which is a player preference and survives with the implant.

### 8.5 One-Sided Effects
- Effects always apply to the whole player. A left cyber-eye granting Night Vision brightens the entire screen; Vanilla cannot restrict potion/shader effects to half the viewport (see 21).

### 8.6 Field of View and Zoom (Decision v0.10)
Two continuous blocks change the **owner's view** (player-only), so implants like binocular or wide-angle eyes need no code:
- **`fov`**: a constant multiplier (e.g., `1.15` wide-angle eyes, `0.9` tunnel vision), applied through NeoForge `ComputeFovModifierEvent`, so it respects Vanilla's "FOV Effects" accessibility slider. `multiplier` values from several implants multiply; the result is clamped to `model/view.json` limits.
- **`zoom`**:
  - `levels`: FOV multipliers in (0, 1] to step through, e.g., `[0.5, 0.25, 0.1]`;
  - `activation`: `hold` (default, zoom while the hotkey is held; from the radial menu a hold zoom switches on and off) or `toggle` (client-local zoom on/off; not a toggle ability);
  - `scroll`: the mouse wheel cycles levels while zoomed (default `true`; hotbar scrolling is blocked only while zoomed);
  - `sensitivity`: mouse sensitivity scale while zoomed, default `"auto"` (proportional to the zoom, like the spyglass);
  - `transition_ticks`: smooth zoom in and out (default from `model/view.json`);
  - `hide_hand` (default `true`), `first_person_only` (default `true`);
  - `overlay`: `none` (default), `vignette` (asset-free dark edges) or `spyglass` (Vanilla's own scope texture);
  - `sounds`: optional zoom-in/zoom-out sound IDs.
- **0-Mixin implementation** (all verified in `_refs`): zoom sets the final FOV in `ViewportEvent.ComputeFov`, so like the spyglass it is not scaled by the FOV Effects slider; sensitivity via `CalculatePlayerTurnEvent`; scrolling via the cancelable `InputEvent.MouseScrollingEvent`; the hand is hidden via `RenderHandEvent`.
- **Client-local activation:** a `zoom` block appears as an entry in the radial menu and can get a hotkey (8.3). Pressing it zooms immediately, without a server round trip. At most one zoom is active. A held zoom also ends when a screen opens. The client checks state it already has: the implant is active (inactive reasons are synced to the owner, 8.4), and if a toggle ability lists the zoom in its `controls`, that toggle is on. A zoom that should cost energy is modeled as a toggle ability with `costs`/`drain_per_tick` that controls the zoom block (server-checked).
- **No `requirements` on `fov` or `zoom`:** view blocks must be evaluable on the client, and `requirements` are server-only (8.2); setting them is a load error. Gate them with toggles, inactive reasons or install conditions instead.
- **Deficits win:** with both eyes missing the screen stays black. With one eye missing, zoom and FOV still apply to the whole viewport (8.5, 21).
- **Example (binocular cyber-eyes):** an extension for a cyber-eye slot, with an install condition that both eyes are replaced by cyber-eyes, and the effect `"zoom": {"type": "anatomica:zoom", "levels": [0.5, 0.25, 0.1], "overlay": "vignette"}`. With upkeep (6.2) it stops working when power runs out.

## 9. Deficits (Decision)

Because the natural body belongs to the library, the library defines the **default deficits**. Mods and datapacks can patch them or add custom rules.

### 9.1 Deficit Rules (Decision)
- A deficit rule consists of:
  - **Condition** over missing functions (e.g., "`left_sight` missing", "`left_sight` and `right_sight` missing", "exactly one of `left_locomotion`/`right_locomotion` missing")
  - **Priority** and a list of rule IDs it **`replaces`**
  - **Consequences** as effect building blocks
- When multiple rules match, all apply except those listed in `replaces` of another active rule. Example: `both_eyes_missing` replaces `left_eye_missing` and `right_eye_missing`.
- **Format (M4):** `anatomica/deficit/<id>.json` with `condition`, `priority` (default 0; higher wins where two rules set the same value, ties by ID), `replaces` (a list, so patches can `$add`/`$remove`) and `effects` (keyed by ID). `replaces` only takes effect while the replacing rule is active. Targeted patches go in `deficit_patches/` (`"target": "<rule id>"`).
- **Conditions** use only static built-in condition types (no `cooldown`, no mod types), so clients evaluate synced rules exactly like the server. New built-in: `functions_missing` (`functions`, `match: all|any|exactly_one`).
- **Effects** mix generic `attribute_modifier`/`mob_effect` (reconciled like implant effects) with deficit-only blocks: `locomotion` (`profile: one_leg_missing|both_legs_missing`, tuning in `model/hopping.json`), `lock_slot` (`slots: head|chest|legs|feet|offhand`), `missing_hand` (`side`), `block_two_handed` (`tag`, default `anatomica:two_handed`), `armless` (`headbutt_damage`, `mouth_slot`), `no_nutrition` (`block_eating`; cakes cannot be eaten and the Saturation effect does not apply), `sight_loss`/`hearing_loss` (`side: left|right|both`), `lethal` (`grace_ticks`, default from `model/procedure.json`), and since v0.10 `no_breathing` (9.14) and `damage_taken` (9.13).
- **`vital` flag (v0.10):** a rule with `"vital": true` is life-threatening. Validation reports a **fatal** warning when a procedure would activate it, `permanent` cannot be put on a part whose loss activates it (4.5), and respawn restores such parts (16.1). The library marks `no_circulation` and `no_respiration` as vital. Rules with a `lethal` block are vital implicitly.
- Events `DeficitEvent.Activated`/`Deactivated` and `FunctionChangeEvent` fire once per committed body change (procedure, inactive start or end, datapack reload); the first refresh after login records the baseline.

### 9.2 Standard Rules

| Rule | Condition | Replaces | Consequence |
|---|---|---|---|
| `left_hand_missing` / `right_hand_missing` | `left_hand` or `right_hand` missing | – | See 9.3 (offhand locked, two-handed items blocked, mining ×0.5) |
| `both_hands_missing` | Both missing | Both single-hand rules | See 9.4 (no item use, flat-1 headbutt, mouth-slot pickup only, mining ×0.2) |
| `one_leg_missing` | Exactly one locomotion missing | – | Significantly slower, no sprint |
| `both_legs_missing` | Both missing | `one_leg_missing` | Reduced hitbox (see 10), crawl speed + low hops (see 9.6), leggings & boots moved to inventory |
| `left_eye_missing` / `right_eye_missing` | `left_sight` or `right_sight` missing | – | Corresponding screen half blacked out (see 9.10) |
| `both_eyes_missing` | Both missing | Both single-eye rules | Entire viewport blacked out (no Blindness potion effect, see 9.10) |
| `left_ear_missing` / `right_ear_missing` | `left_hearing` or `right_hearing` missing | – | Audio routed to hearing side or Mono (see 9.11) |
| `both_ears_missing` | Both missing | Both single-ear rules | Complete silence (all sounds muted), subtitles hidden |
| `no_circulation` | `circulation` missing | – | Death after an independent **10-second grace period** (200 ticks, `model/procedure.json`, see 9.7); vital |
| `no_respiration` | `respiration` missing | – | **Drowning:** the air bar drains anywhere, then drowning damage every second (v0.10, see 9.14); vital |
| `no_digestion` | `digestion` missing | – | See 9.5 (food grants 0 hunger/saturation) |
| `no_skin` (v0.10) | `integument` missing | – | See 9.13 (more damage taken, skinless look) |

### 9.3 One Hand Missing (Refined in v0.9)
- **Offhand missing:** The item in the offhand slot is moved to inventory (or dropped if full, see 9.9), and the slot remains locked. No shield or torch in offhand.
- **Main hand missing (v0.9):** The library **automatically overrides the player's main arm server-side via `Player.setMainArm(HumanoidArm)`** to the remaining side — **never touching client `options.txt`** (zero cross-world pollution, spotless uninstall). Spike 4 verifies clean coexistence with Vanilla `ClientInformation` packets (fallback: in-memory-only client option override without saving `options.txt`). Once the arm returns, the player's Vanilla preference is restored automatically. A client config toggle allows opting out of auto-swap.
  - **M4:** `ServerPlayer#clientInformation()` reads the entity's current arm, so the server records each client's preferred arm at login and from every options update. The client sends its `auto_main_arm` setting on join and on config change.
  - Rejected: ejecting the selected hotbar item every tick (scrolling the hotbar would scramble the inventory).
- **Two-handed items:** Items in tag **`anatomica:two_handed`** require both hands (default: bow and crossbow) and cannot be used with only one hand. Tag is extensible.
- Mining speed is reduced with one hand (data value).

### 9.4 Both Hands Missing (Refined in v0.9)
- **Existing inventory** remains intact (items already carried are not forcibly dropped).
- **Item pickup:** New items can only be picked up into **one designated "mouth" slot (Hotbar Slot 0)** if that slot is empty or stack-compatible; otherwise pickup is canceled.
- **Item use vs. block interaction:** All item usage is blocked, while **empty-hand block interaction** (opening doors, pressing buttons, interacting with surgery tables) remains allowed so an armless player can still operate a station to restore their arms.
- **Headbutt attack:** Intercepts and cancels normal weapon attacks so held hotbar items and enchantments do not apply, dealing flat **1 damage** directly.

### 9.5 Missing Digestion (Refined in v0.9)
- Consuming food restores **0 hunger and 0 saturation** (a datapack flag may optionally block initiating eating for plain food altogether).
- **Drinks (potions, milk)** and **non-hunger effects** of special foods (e.g., Golden Apple buffs, Space-Marine-Mod organ effects) continue to work normally.

### 9.6 Legless Locomotion (Decision)
- **Ground crawl:** Moving on the ground is still possible at a very slow crawl speed, allowing navigation through 1-block-tall tunnels.
- **Low hops:** Jumping remains possible at sharply reduced height. Each hop adds a **horizontal forward impulse** in the movement direction, making hopping faster than crawling. Holding Forward + Jump chains hops continuously.
- No sprinting.
- Rejected: "zero ground movement, hopping only" (soft-locks inside every 1-block tunnel).
- Implementation: horizontal impulse applied via `LivingJumpEvent` on the controlling client; crawl speed and hop height via transient modifiers on `movement_speed` and `jump_strength`.
- Tunable values in `model/hopping.json` (refined in playtests).

### 9.7 Creative/Spectator Modes & Vital Grace Periods (New in v0.9)
- **Creative and Spectator modes:** All deficit penalties (vital countdowns, drowning without lungs, locked slots, movement/mining penalties, sight/hearing overlays) are **suspended**, and power is free (6.3), matching Vanilla hunger/drowning behavior. Anatomical model rendering remains active.
- **Independent vital grace timers:** Each active lethal deficit (`no_circulation`, or mod-added lethal deficits; `no_respiration` drowns instead since v0.10, 9.14) tracks its **own independent countdown timer** (persisted per deficit rule ID).
- **Built-in warning:** While any vital grace timer is ticking, the client displays a minimal asset-free warning (actionbar countdown + optional red tint pulsing over the whole screen).
- **Timer semantics (M4):** `grace_timers` stores **remaining ticks** per lethal rule. A timer starts at full length when its rule activates and is removed when the rule deactivates. It counts down server-side only while the holder is online and not suspended (logging out freezes it). At 0 the holder takes lethal `anatomica:vital_failure` damage (no `bypasses_invulnerability`, so a Totem triggers), retried every tick until the death lands (spawn protection swallows damage). A Totem or `prevent_death` save restarts every running timer. The owner is synced only when a timer starts, stops or restarts; the client counts down locally. Vignette tuning lives in `model/warning.json`.

### 9.8 Soft-Locks and Self-Termination (Decision)
- **Soft-locks are permitted.** Procedure validation warns before causing one (see 7.3).
- **Self-termination command** `/anatomica die`, usable **without operator permissions**, toggleable via server config. Rationale: `/kill` requires cheats, and starvation only kills on Hard difficulty.
- **Totems trigger on self-termination.** Uses a custom damage type without the `bypasses_invulnerability` tag.
- Because an armless player cannot hold a Totem, `/anatomica die` always remains a guaranteed escape.

### 9.9 Moving Items from Locked Slots
- Items ejected from locked slots (offhand; leggings and boots when legless) move into the player's inventory.
- **If the inventory is full, they drop at the player's feet** (with standard pickup delay).

### 9.10 Missing Eyes (Refined in v0.9)
- **One eye missing:** The half of the screen on the missing side is solid black (missing left eye → left half black).
- **Both eyes missing:** The **entire viewport is solid black** (no Blindness potion effect — avoids potion particles/milk interaction and renders cleanly above HUD layers while leaving chat/screens usable).
- Implementation: client-side overlay via `RegisterGuiLayersEvent` (`registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS, ...)`) drawing a solid black rectangle (zero assets).
- **F1 (Hide GUI) (v0.9):** Hides with the HUD on F1, matching Vanilla's carved pumpkin blur (screenshot-friendly; client-side anti-cheat is explicitly out of scope per Section 21).
- Applies in both first-person and third-person views.
- Coverage width for one eye (default 50%) and optional soft gradient edge are data values in `model/sight.json`.
- **Covered sight (0.2.0):** the implant effect `anatomica:cover_sight` (`side`: `host`|`left`|`right`|`both`, optional `coverage` and `soft_edge`) darkens the same screen halves without a deficit: the eye below stays healthy, `left_sight`/`right_sight` stay present, and Creative does not suspend it (Spectator does). It is evaluated on both sides (`SightCover`), so it takes no `requirements`; inactive implants and switched-off toggles cover nothing. `BodyView.isSightCovered` and `isBlind` expose it.
- **Endermen (0.2.0):** a player whose sight is dark on both sides, covered, missing or mixed, cannot anger an Enderman by looking at it (`EnderManAngerEvent`).

### 9.11 Missing Ears (Refined in v0.9)
- **One ear missing — audio plays only on the hearing side or is collapsed to Mono:**
  - **One-sided (default):** Positioned sounds are redirected so they originate from the hearing side (position mirrored across the look plane) and slightly attenuated. Everything remains audible, but left/right directional cues are lost.
  - **Mono:** All sounds play non-directionally, attenuated by distance only.
  - Mode is a **client accessibility config**, defaulting to one-sided.
- **Both ears missing — complete silence:** All incoming sounds are muted (`PlaySoundEvent` cancels/nulls new sounds and `SoundManager.stop()` stops already-playing sounds upon entering deafness), and subtitles are hidden via `RenderGuiLayerEvent.Pre`. Symmetric with full-screen black on `both_eyes_missing`.
- Implementation: client-side `PlaySoundEvent` wrapper replacing the `SoundInstance` with a delegate adjusting position/volume/attenuation while forwarding everything else (including moving sounds) for one ear, or canceling sound playback when both ears are missing.
- Values in `model/hearing.json`.

### 9.12 0-Mixin Implementation Notes
- Cancelable NeoForge events for item use, attacks, item pickup, and `PlayerEvent.BreakSpeed` for mining speed.
- Main-hand override via server-side `Player.setMainArm(HumanoidArm)`.
- Mob AI reactions (e.g., "deaf player harder for the Warden to detect" in Magic-Mod) belong in consumer mods.

### 9.13 Missing Skin (New in v0.10)
- **Consequence:** Incoming damage is scaled by a data value (default from `model/skin.json`, e.g., ×2, filtered by damage type), implemented with the before-damage hook machinery (8.1) as the deficit block `damage_taken` (`scale`, `damage_types`, `except_damage_types`).
- **Two lists (M9a):** `damage_types` names the sources the factor applies to (empty = all), and `except_damage_types` the ones it never applies to. The default is every source except `#minecraft:bypasses_armor`, so damage types of other mods count without being listed. A field that a rule leaves out comes from `model/skin.json`; an empty list is a value of its own. Several active blocks multiply, also with `on_incoming_damage` hooks.
- **Look:** The player renders with the **skinless placeholder texture** (exposed muscle, script-generated per Hard Rule 3; 11.7).
- Not lethal. A replacement skin (synthskin) restores `integument`.
- **Old packs:** if a pack replaces `body/default.json` and no part provides `integument`, loading logs a warning, because every player is then skinless.
- Removed skin becomes a natural body part item (12) with decay like other organs.

### 9.14 Missing Lungs (Decision v0.10)
- **Drowning instead of a grace timer:** while `respiration` is missing, the library sets `LivingBreatheEvent.setCanBreathe(false)` (NeoForge, verified in `_refs`) on land as well as in water. Vanilla then drains the air bar with its normal bubble HUD and, once the air is gone, `LivingDrownEvent` deals vanilla drowning damage every second (2 by default, overridable via `damage` in the rule, applied through `LivingDrownEvent.setDamageAmount`).
- **Time before damage** follows the player's maximum air: the `oxygen_bonus` attribute and air-related implants (e.g., an oxygen tank using the `air` action, 8.2) buy time; refilling air works only through actions, not by surfacing.
- **Water Breathing:** by default an active Water Breathing effect (potion, conduit, magic gills) counts as breathing, matching vanilla. The block flag `respect_water_breathing` (default `true`) turns this off.
- The rule stays **vital** (9.1): fatal warning, no `permanent` on lungs, respawn restore. Creative/Spectator suspension applies (9.7). Totems trigger normally.
- Block: `no_breathing` (`damage`, `respect_water_breathing`).

## 10. Hitbox (Decision)

- Implemented via **`EntityEvent.Size`** (available in NeoForge 1.21.x), specifying width, height, and eye height **per pose**.
- **Realistic proportions:** Standing legless is ~1.125 blocks tall (`1.8 × 20/32` model pixels). **Sneaking bends forward** below 1.0 block, allowing passage through 1-block gaps at crawl speed. Vanilla automatically transitions into crouch/crawl poses when overhead clearance is insufficient.
- Missing a single leg does not alter the hitbox.
- All per-pose dimensions live in `model/hitbox.json`.
- Dimensions are **multiplied by the Vanilla `scale` attribute**, seamlessly supporting Space Marine heights (`scale` 1.228 to 1.425).
- Call `refreshDimensions()` on **both server and client** after every procedure.
- **Legless mobs (M10b):** pose dimensions fit players only, so a mob keeps `mob_height_factor` (`model/hitbox.json`, default `0.625` = 20/32) of its own height and eye height, scale and baby size included. The model sinks by exactly what the hitbox loses. A legless rider sits on its mount at the new height. No forced pose, no speed change.

## 11. Rendering

### 11.1 Missing Parts (Refined in v0.9)
- **Third Person:** Hide missing model parts and offset the model downward when legless in `RenderPlayerEvent.Pre`, restoring state in `Post`.
- **First Person:** Cancel `RenderArmEvent` when the corresponding arm is missing.
- **Armor:** Leggings and boots cannot be worn when legless. **Chestplate sleeves for missing arms are hidden best-effort** via `HumanoidArmorLayer` arm-part visibility (verified in Spike 2; modded chestplates that bypass standard armor parts are left untouched).
- **Eyes and ears (v0.9):** Not auto-drawn onto player head skins (player skins have inconsistent eye pixel placement). Mods or resource packs may still render custom head overlays via replacements or render layers.

### 11.2 Replacement Limbs (Decision)
- Texture in **64×64 player-skin format**, sampling only the target limb's UV region.
- Slim (Alex) and wide (Steve) arm models work automatically.
- Placeholder: script-generated solid gray texture.
- **M5 format:** the implant's optional `visual` object: `texture` (only for replacements whose targets are all visible limbs), `arm_model` (`wearer`|`slim`|`wide`, default `wearer`), `outer_layer` (default `true`). A replacement without `visual.texture` renders as the natural limb.

### 11.3 Attachments (Decision)
- Visible extensions are declared as **simple cuboids in implant JSON** and rendered on a dedicated `RenderLayer` that tracks the host body part's transforms.
- Resource packs can later replace cuboids with custom models (Blockbench export).
- Mods can attach custom `RenderLayer`s to body parts via the Client API (see 17.2).
- **M5 format:** `visual.cuboids` is an object keyed by cuboid ID (so patches add/remove by ID). Each cuboid: `from` [x,y,z] and `size` [w,h,d] (> 0) in model pixels in the host bone's local space, `texture` + `texture_size` [w,h] (required), optional `uv` [u,v], `pivot`, `rotation` (degrees), `inflate`, `center` and `mirror`.
- **Centering (0.2.0):** with `"center": true`, x = 0 is the middle of the limb that is drawn instead of its bone, which is beside an arm's middle. The middle is read from the model, so it fits slim, wide and mob arms. Layers get it as `BodyPartRenderContext.limbCenterX()`.
- **Mirroring:** a cuboid with `"mirror": true` is modelled for the right side. On the left it is reflected across the bone's x axis, its texture included. The side is that of the host part, unless the part's slot sets its own `"side"` (`left`|`right`|`none`), as a slot on the head needs. An implant in a slot of another implant is on the side of that one (0.3.0). Default `false`: the same box on both sides.
- **Host bone (M5):** each body part has a data-driven `render_bone` (`head|body|left_arm|right_arm|left_leg|right_leg|none`, default `none`). An implant renders on the bone of the part its slot chain finally sits on.
- **Visibility = `visual` block (M5):** only active implants with a `visual` block (even `"visual": {}`) enter the appearance synced to other players (15.2), together with their host part, slot and inactive flag; everything else stays private.

### 11.4 Foreign Body Parts (Decision, Provisional)
- Natural parts with **player origin** render using **that player's skin**. **Implemented in M5** (Spike 3 GO); client config `render_foreign_skins` turns it off.
- **Conditional on clean feasibility.** Spike 3 acceptance criteria: custom `RenderLayer` with 0 Mixins, mixed slim/wide arms, offline-player skins with default-skin fallback, first-person view, and outer skin layer.
- **Plan B:** Foreign parts render with the wearer's own skin; origin appears in tooltips only.
- Parts with **mob origin**: own skin / placeholder for now (post-MVP open item).

### 11.5 Corpse
- Lying player model using the **deceased player's skin**, with zero custom assets.
- Reuses the exact same layers as living players: missing parts hidden, replacement textures, cuboid/mod attachments.

### 11.6 Concealment (Decision v0.10)
- Continuous block **`conceal`** (`implants`: tag/ID list, `parts`: part list, `show_as`: `natural` (default) or `hidden`) removes matching visible implants and replaced/missing parts from the **appearance sent to other players** (15.2). With `show_as: natural`, a concealed replaced or missing limb renders as a natural limb in the wearer's skin (synthskin over a cyberarm).
- Filtering happens **on the server** before the appearance is synced, so a modified client cannot reveal concealed implants. The owner always sees everything.
- The hitbox is not concealed (gameplay-relevant), and Vanilla-synced attributes may still leak (21).
- **Rules (M9a):**
  - `implants` removes matching implants from the appearance. A limb that is **replaced** by a match is concealed like a part in `parts`.
  - `natural`: the part looks natural and in its own skin, so nothing about the replacement is sent. An attachment on it needs its own entry in `implants`.
  - `hidden`: the part looks **missing** to others, whatever its real state, and everything attached to it disappears too. `hidden` wins if blocks disagree.
  - `anatomica:skin` conceals the skinless look with either value. Other internal parts have no effect, because they are never sent.
  - The block follows toggles, inactive reasons and `requirements` like every continuous block. When one flips, the new appearance is sent at the next runtime poll (a toggle: at once).
  - A model whose missing legs are concealed stands at normal height, while the hitbox stays legless.
  - A corpse has no environment to check `requirements` against, so its concealment stays on.
- A future Scan API (15.2) may reveal concealed implants to a scanning player through an inspection-like session.

### 11.7 Skinless Look (Decision v0.10)
- While `integument` is missing (9.13), the player and their corpse render with a **script-generated placeholder muscle texture** (Hard Rule 3; `scripts/generate_placeholders.py`) in 64×64 skin format instead of their skin; replacement-limb textures and attachments still render on top. A resource pack can replace the texture.
- **Implementation (M9a, Spike 18 GO):** head and torso join the limbs that the render pipeline redraws. The outer skin layer is not drawn. The texture is `anatomica:textures/entity/skinless.png`, and `BodyView.isSkinless()` tells other renderers about it.
- Concealment (`conceal` with `parts: ["anatomica:skin"]`) can hide the skinless look from others.

### 11.8 Mobs (M10b)
- Every mob renderer with a humanoid model runs the same pipeline (Spike 17). A mob without a body looks as in Vanilla.
- **Outer clothes** of drowned, strays and bogged follow the limb under them: no sleeve on a missing or replaced arm.
- **Armor** on missing limbs is hidden as for players, but without shoulder caps. **Held items** of a missing arm are not drawn; the mob still has them.
- Replacement limbs have player proportions, so they are wider than a skeleton's own arms.
- Layers and armor of other mods that bring their own model are left untouched.

## 12. Natural Body Parts as Items (Decision)

- Removed natural parts become items: you can hold your own arm, store it in a chest, or have it re-attached (see 7.2).
- Registered by the **library** so all consumer mods share the same items.
- Data Components: **side**, **origin** (player or mob type), **freshness**. The arm width (slim/wide) follows the origin player's resolved skin.
- **Arms and legs** with player origin render via a custom item renderer using the **origin player's skin** (M5: a 3D limb model; self/mob origins use the default skin).
- **Organs** (eyes, ears, heart, lungs, digestion, and skin since v0.10) use placeholder visuals initially.

### 12.1 Decay and Cooling (Refined in v0.9)
**Principle: Unperfused biological tissue decays unless cooled.**

- **Public `Freshness` Data Component:** Any item carrying this component decays — including third-party items (e.g., Space-Marine-Mod Tissue Sample and Gene-Seed). Stores `(remaining_ticks, decay_rate, last_updated_world_time)` for lazy `world_time` calculation across chests and unloaded chunks.
- **Auto-attached by the library:** natural body part items, implant items tagged `biological`, and **all biological contents inside a corpse**. Mechanical implants do not decay. Parts installed in a living body are perfused and do not decay.
- **Checkpoint-based lazy Cooling API (v0.9):** `FreshnessApi.setDecayRate(stack, rate, now)` (and equivalent on corpses) checkpoints elapsed decay into `remaining_ticks` and updates `decay_rate` (`0.0` = paused, `0.1` = 10× slower, `1.0` = normal) and `last_updated`. Cooling devices (e.g., Marine-Mod Cryo-Capsule and Cryo-Vault) simply call this on insert, extract, or power loss — zero chunk ticking needed.
- **Lazy conversion to `decay_result` (default: Rotten Flesh, v0.9):** Expired items cannot be installed and convert lazily into their configured `decay_result` on:
  1. Throttled player inventory tick,
  2. Opening any container (`PlayerContainerEvent.Open`),
  3. Public helper `FreshnessApi.resolve(stack, now)` called by procedures and machines.
  - Per-item option to **stay in a "spoiled" state** instead of replacing the item (useful for custom items like spoiled vials).
- **Asset-free display:** durability-style freshness bar on the item icon plus tooltip.
- **Anti-exploit purpose:** prevents stockpiling body parts by dying and respawning.
- Default durations and cooling defaults live in `model/decay.json`.

## 13. GUI Component (Decision)

- Reusable widget (part of the Client API, see 17.2): **3D player model** with **clickable body parts**, displaying slots (including category), states, functions, inactive implants, and procedure validation messages.
- Eyes and ears are individually selectable (e.g., small markers on the head or via a synchronized part list).
- Works for both living players **and corpses**.
- Consumer mods build their own screens (Apothecarium, Surgery Console) around this component, adding custom widgets such as the heartbeat minigame.
- **GUI markers (M6):** a part with a `render_bone` may define `"gui_marker": { "from": [x, y, z], "size": [x, y, z] }`, a clickable box in that bone's local model pixels. The size must be greater than 0 on every axis. The built-in eyes and ears have markers. Place a marker slightly in front of its bone's surface, because it wins only where its surface is at or in front of the bone's.
- Ray-picking on the rotated 3D model: **Spike 10 GO** (`docs/spikes/spike-10-gui-picking.md`). The posed bone boxes are recorded from the renderer and hit-tested in GUI depth order. Eye and ear markers win only where their surface is visible. Selection is either single or multiple (Shift+click adds), and clicking a selected part deselects it. A part list remains for internal organs and accessibility.
- **Widget (M6, `api.client.BodyWidget`, experimental):** `BodyWidget.create(x, y, width, height, target)` returns an `AbstractWidget` for a player or a corpse. It draws the target upright with its own renderer (a corpse stands up inside the widget), with drag rotation, scroll zoom, a part list and a detail panel. The panel shows kind, state, origin, slots with category and occupant, the part's default functions (active or lost), inactive implants with their reasons, and validation messages.
  - Bones map to parts through the schema: each `render_bone` belongs to its first `limb` or `region` part. Parts on that bone with a `gui_marker` are picked through the marker. The others (organs, systems) are listed under their bone owner while it or one of them is selected.
  - A missing limb stays pickable as a gray ghost outline, so a surgery screen can target it, but any present part in front of it wins.
  - Outlines: red for hovered, green for selected, yellow for `setHighlightedParts(...)`. API: `setSelectionMode`, `selectedParts`, `setSelectedParts`, `setOnSelectionChanged`, `setValidationMessages` / `clearValidationMessages`, `release()`.
  - A message belongs to a part when one of its arguments is the part ID or a slot address on the part (`ns:path#slot`). Messages that name no part are listed as body-wide.
- **Inspection sessions (M6, `api.inspection`, experimental):** the server decides who may see a full body. `AnatomicaApi.inspection().open(viewer, target)` requires a player or corpse target other than the viewer, in the same level, that the viewer currently tracks. While the session is open, the target's full `BodyState`, together with the latest `showValidation(...)` messages, goes **only to that viewer**: on open, on every body sync, and on `showValidation`.
  - The session ends on `close()`, when the viewer stops tracking the target (distance, dimension change, target removed), on the viewer's logout or respawn, and on the client's `BodyWidget.release()`. The viewer then drops the inspected body.
  - There is no client→server request to open a session; the consumer mod opens it from its own server logic (the example uses an `inspector` item).

### 13.1 HUD Extension API (Decision v0.10)
- The built-in HUD (M6: ability cooldowns, `pool` bars; config in 14.4) becomes a **shared layout** that consumer mods extend instead of drawing overlapping overlays.
- **`RegisterHudElementsEvent`** (mod bus, client only, `api.client`): mods register `HudElement`s with an ID, a size, an ordering weight and a visibility test in Java (`isVisible(BodyView)`). Built-in weights: abilities 0, resources 100, notifications 1000. In data, `visible_when` in `model/hud.json` gates the **whole HUD** with a static built-in body condition on the owner's synced body (same restrictions as deficit conditions in 9.1, e.g., "a `hud` function is present", like Cyberware's hudjack). The library stacks elements in its anchor box, keeps them clear of the hotbar, and hides them on F1 and for spectators.
- **Notifications:** `AnatomicaApi.notifications().send(player, Notification)` (server) and a client-side equivalent show short, timed, asset-free entries (icon item stack, translatable text, color) in the HUD box; duration and maximum count are in `model/hud.json`. The client equivalent is `ClientNotifications.show`. The library itself reports when an implant stops working (with the reason, also power loss, 6.2) or works again, if the client config `[hud] notify_inactive` is on (default `true`). The client finds this by comparing two body syncs, so login and respawn report nothing.
- Data-driven implants can show their own HUD element without code via a `hud` block in the implant JSON: an object of entries with `"type": "resource"` (`resource`), `"toggle"` or `"cooldown"` (`ability` of the same implant). Such an ability shows without a hotkey.
- **Resource bars:** a resource definition takes `"hud": "auto"` (default: shown while an implant uses the pool or it is not full), `"always"` or `"never"`. An implant's `hud` block shows the resource in any case; each resource appears once.

## 14. Data Model (Decision: Enchantment-Style Data-Driven)

### 14.1 Principle
- **Implants are data-driven definitions** (`anatomica:implant`): kind (`replacement`/`extension`), target, matching slot categories, tags, conditions, provided slots, provided functions, maturation counters, death behavior, resource costs/rates, effects, visible cuboids, texture, custom model data; since v0.10 also `variants` (5.1), `upkeep` (6.2), `items` (14.2.1), `hud` blocks (13.1) and `stacking` (8.2).
- The **natural body**, **functions**, **deficit rules**, **slot categories**, and **resources** are likewise data-driven.
- **Modpacks and datapacks can add custom implants without code.**
- Loaded via a server-side `SimplePreparableReloadListener` (`AddReloadListenerEvent`) so composable `*_patches/` merge before Codec validation and `/reload` updates data live, then synced to clients via `OnDatapackSyncEvent` and a dedicated network payload. Stored implant references use resilient `ResourceLocation` IDs so missing mods never break deserialization.
- **The JSON schema carries its own version number** (see 17.5).

### 14.2 Generic Implant Item
- **One generic item** `anatomica:implant` referencing its registry definition via a Data Component (like an Enchanted Book).
- Distinct item models via **`custom_model_data`** in the implant definition; until textured, every implant uses the same placeholder gray box.
- Mods may also register dedicated custom items backed by an implant definition. **v0.10:** the implant Data Component type is public API (`api.item`), and because installed instances keep the whole item (15.1), removal returns the consumer's own item type, not the generic item.
- **`item`** in a definition (or a variant) names the item the implant is when it did not come from one: `createImplant`, mob loot, corpses, the creative tab, and removal after `/anatomica install`. It gets the implant component unless it already counts as this implant. An unknown item is reported and the generic one used.

### 14.2.1 Any Item as an Implant (Decision v0.10)
- An implant definition may list **`items`**: item IDs or `#item_tags` (e.g., `minecraft:spider_eye`) that count as this implant without carrying the implant component. Procedures accept such stacks as implant sources; the installed instance stores the original item (15.1), so removal returns a spider eye.
- If several definitions claim the same item, the one with the lexically first ID wins and a load warning names the conflict. An item that carries the implant component always uses that component.
- `items` is a true list and patchable with `$add`/`$remove` (14.5).

### 14.2.2 Attaching by Use (0.2.0)
- Using an item can attach it to its user without tools or a surgeon. This is **off by default**. An implant opts in with **`"attach_on_use": true`** in its definition (a variant can differ). Natural body parts are switched on for the whole world by adding `anatomica:body_part` to the item tag **`anatomica:attach_on_use`**, which ships empty.
- The item goes to the first free place in body order, or to the last one while sneaking. It never replaces anything. Without a free place the user gets a message and the item is used normally, so a spider eye stays edible.
- It is an ordinary procedure with the user as patient and surgeon and the cause `surgery`: conditions, spoilage and events apply. Using the item accepts every warning except a fatal one, which refuses the procedure. Reasons are shown above the hotbar. Who cannot use items (9.4) cannot attach them, and the fake players of machines never do.

### 14.3 Datapack vs. Config (Refined in v0.9)

| Location | Contents |
|---|---|
| **Datapack JSON** | Natural body, functions, deficit rules, grace period, legless locomotion, one-eye/one-ear parameters, hitbox dimensions, decay, corpse settings, slot categories, resources, implants, `two_handed` and `attach_on_use` item tags, all numeric tuning values |
| **NeoForge Config (TOML)** | Server: self-termination command toggle, compatibility flags. Client: render options, one-ear audio mode (one-sided vs. Mono), auto main-hand swap toggle, radial menu mode (`HOLD`/`TOGGLE`, v0.10) |

### 14.4 Directory Layout (Draft)
```text
data/anatomica/
├── anatomica/
│   ├── body/              Natural body: parts, regions, slots, removability, default functions
│   ├── function/          The 12 default functions
│   ├── deficit/           Deficit rules (condition, priority, replaces, effects)
│   ├── slot_category/     Slot categories (library ships none)
│   ├── resource/          Resources (library ships none): `mode` allocation|pool, base_max, overflow_tiers / base_regen_per_tick, initial
│   ├── resource_patches/  Targeted patches for resources (`"target": "<resource id>"`)
│   ├── implant/           Implant registry (mods and datapacks under their own namespace)
│   ├── body_patches/      Composable patches for the natural body
│   ├── deficit_patches/   Composable patches for deficit rules
│   ├── implant_patches/   Composable patches for implants (e.g., modpack balancing)
│   ├── corpse_patches/    Composable patches for corpse settings
│   ├── mob_loadout/       Humanoid mob bodies: entity type/tag → weighted part/implant sets (v0.10, 4.1); patches in mob_loadout_patches/, server-only
│   └── corpse.json        Corpse enable flag (OR-merged) & defaults (see 14.5, 16.2)
├── tags/item/
│   ├── attach_on_use.json Empty; body parts in it attach on use (14.2.2)
│   └── two_handed.json    Bow, crossbow
├── tags/anatomica/implant/  Implant tag files, merged with inline tags (v0.10, 5.2)
├── damage_type/
│   ├── self_termination.json   Damage type for /anatomica die
│   └── vital_failure.json      Death at the end of a vital grace timer
└── model/
    ├── hitbox.json        Dimensions per pose and body state
    ├── hopping.json       Crawl speed, hop height, hop impulse when legless
    ├── sight.json         Black screen half: width, soft edge
    ├── hearing.json       One-sided audio, Mono
    ├── decay.json         Decay durations, cooling defaults, result item
    ├── procedure.json     Grace period (default 200 ticks), validation defaults
    ├── warning.json       Grace warning vignette: pulse ticks, max alpha, color
    ├── runtime.json       Runtime poll interval, owned mob effect duration and refresh threshold
    ├── abilities.json     Double-sneak window, minimum interval between ability packets
    ├── power.json         Default upkeep restart threshold (v0.10, 6.2)
    ├── death.json         keep_implants: follow_keep_inventory|always|never (v0.10, 16.1)
    ├── skin.json          no_skin damage multiplier and damage-type filter (v0.10, 9.13)
    ├── hud.json           visible_when for the whole HUD, duration and number of notifications (v0.10, 13.1)
    └── view.json          FOV multiplier limits, default zoom transition ticks, vignette tuning (v0.10, 8.6)
```
Server config `serverconfig/anatomica-server.toml` (M4): `allow_self_termination` (default `true`). Client config adds `hearing_mode`, `auto_main_arm` and `grace_vignette`, and (M5) `[rendering] render_foreign_skins` and `render_attachments` (both default `true`). M6 adds `[hud] enabled` (default `true`), `anchor` (`TOP_LEFT`, `TOP_RIGHT`, `BOTTOM_LEFT` or `BOTTOM_RIGHT`; default `TOP_LEFT`), `offset_x` and `offset_y` (GUI pixels inward from the corner, default 4). The HUD shows bound ability cooldowns and `pool` resource bars, and hides with F1, for spectators, and when there is nothing to show. A box that would overlap the hotbar and the status bars above it (NeoForge `Gui.leftHeight`/`rightHeight`) moves up above them. v0.10 adds `[radial] mode` (`HOLD` default, or `TOGGLE`), `[radial] entries_per_page` (2–16, default 8) and `[hud] notify_inactive` (default `true`).

Consumer mods and datapacks place files under **their own namespace** using the same subdirectories, e.g., `data/spacemarine/anatomica/implant/...` or `data/mypack/anatomica/deficit_patches/...`.

### 14.5 Loading and Composable Patching Rules (Refined in v0.9)
- Loaded via Codecs; invalid values produce clear error messages naming file and field.
- Unknown fields are ignored; `_source` and `_assumption` are permitted as inline documentation.
- Unknown attributes in effects are skipped with a warning (see 8.1).
- **Composable patches (`*_patches/`, v0.9):** Applied **after** base loading and **before** Codec validation, in datapack load order:
  - **Mergeable collections** (e.g., `parts`, `slots`, `effects`) are structured as **JSON objects keyed by ID**, merged recursively (`null` removes a key) so multiple mods patching the same body or deficit never clobber one another.
  - **True lists** (e.g., `tags`, `replaces`) support explicit patch operations (`$add`, `$remove`, `$replace`) alongside full list replacement.
- **Corpse enablement (`corpse.json`):** Each mod may ship its own `corpse.json`. `enabled` is **OR-merged** across all namespaces (if any mod enables corpses, they are active); numeric settings such as `max_lifetime` follow standard patch merging (`corpse_patches/`).

## 15. Persistence and Sync (Decision)

### 15.1 Persistence (Refined in v0.9)
- **Data Attachment with storage format version** and stepwise migration. **The initial storage format is finalized before first release** and documented in the Implementation Plan.
- Persisted fields: state and origin of every part, markers (body and parts), installed implant instances (Instance ID UUID, Slot Address, dual timestamps, maturation counters, `disabled_until`, charge, and the optional `ability_cooldowns` map of ability ID → ready-at `world_time`, written only when not empty — added in M3 within format v1, as nothing had shipped), resource states, ability hotkey assignments (any number since v0.10, 8.3), active per-deficit grace timers. `charge` stays reserved (no built-in uses it, and it does not travel with the item). `disabled_until` becomes the persisted inactive reasons with optional expiry in v0.10 (8.4).
- **Item round-trip (v0.10, still format v1 since nothing has shipped):** every installed instance stores the **whole source item** as an opaque encoded stack (`:core` keeps it as bytes/JSON without MC types), plus its variant ID (5.1), its persisted inactive reasons (8.4) and toggle states (8.3). Removal returns exactly that item (the consumer's own item type, custom name, enchantments, mod data), updated with the instance's current state.
- **Cooldowns travel with the item (v0.10):** on removal, remaining ability and `prevent_death` cooldowns are written onto the item as ready-at `world_time` values and restored on reinstall, so removing and reinstalling an implant cannot refresh a death save. The same applies to maturation progress and the implant's hotkeys (8.3).
- **Stored items of unknown mods** stay preserved as opaque data; if the item type is gone on removal, the definition's `item` or else the generic implant item is returned with the definition ID.
- **Not persisted:** running procedures (aborted on disconnect/stop, see 7.3), computed functions and active deficit rules (always recomputed), attributes (transient), and Vanilla main-hand preference (never mutated in `options.txt`, always read from `ClientInformation` — v0.9).
- **Missing implant definitions:** Saved entries are preserved intact and ignored at runtime; if the mod returns, nothing is lost.
- **Unknown replacements behave as natural parts**, preventing a modpack update from suddenly rendering players armless.

### 15.2 Sync
- **Owner:** Receives the complete body (including markers, maturation counters, functions, inactive reasons, toggle states, hotkeys, grace timers) for client-side deficits, view blocks (8.6) and UI.
- **Owner resources (M6.1):** Resource definitions stay server-only, so the owner sync also carries a **resource snapshot** computed by the server (pool current, max and net rate; allocation demand, capacity and tier). The client advances pools linearly from the snapshot's world time; any change that alters a rate or maximum commits the body and resends the snapshot.
- **Other players:** Receive **`appearance` only**: missing/replaced parts, foreign-part origins, visible attachments, after **concealment** filtering (11.6). **Internal implants and markers are never sent to other clients.**
- **Server-only data (v0.10):** effect `requirements` (8.2) join `conditions`, `resources`, `maturation` and `on_death` as keys stripped from the client projection of an implant.
- **Mob bodies (v0.10):** tracking players receive the mob's appearance only: when they start tracking it, on every change and after a reload. A removed body is sent as a natural appearance. On a client a mob has a body only while it looks different from a natural one.
- **Corpse:** A player operating on a corpse receives the corpse's full body for the procedure screen.
- **Future:** Scan API (e.g., for a cyber-eye or autosenses).

## 16. Death and Corpse (Decision)

### 16.1 Death Behavior
- **Driven by `keepInventory`** (modpack choice):
  - With `keepInventory`: implants remain in the body by default.
  - Without `keepInventory`: player respawns with a **natural self-origin body**; implants route to the death location by default (dropped as items or placed into the corpse).
- **Overridable per implant** (`on_death` field, separate entries for `keepInventory` on/off and for mobs): `keep`, `drop`, `destroy`, `corpse`.
- **Partial-drop event:** A mod can emit a subset of an implant's contents on death without removing the implant itself. Example (Space-Marine-Mod with `keepInventory`): the Progenoid Gland stays in the player, while only the **matured gene-seed** enters the corpse and the maturation counter resets.
- **Markers always survive death.** A missing part marked `permanent` remains `missing` even without `keepInventory` (Magic-Mod sacrifice).
- **Inactive reasons** clear on death, except `toggled_off` (see the v0.10 entry below).
- **Totem on lethal deficits:** Triggers normally; the function remains missing afterward and the grace timer restarts from full duration.
- **Routing (M4):** `on_death: {"keep_inventory": …, "no_keep_inventory": …, "mob": …}` with defaults `keep` / `corpse` / the `no_keep_inventory` entry. `corpse` falls back to `drop` while corpses are disabled; a Void death loses everything that would drop or enter a corpse. Implants with an unknown definition always stay (15.1). An implant in a slot of a leaving implant leaves with it. Without `keepInventory`, natural parts go into the corpse only — they are never dropped as items (death farming). Grace timers are cleared. `ImplantDeathEvent` (per implant, before routing) can change the routing and add partial drops, which go into the corpse or drop at the death position. The routed body is written in `LivingDeathEvent` (LOWEST, after procedure auto-abort); `PlayerEvent.Clone` only copies it.
- **Death-farming body parts:** Naturally capped by decay (12.1).
- **Respawn vital restore (decision v0.10, fixes a death loop):** After routing, for every **`vital`** deficit rule (9.1) that would be active on the respawned body, the missing parts whose default functions it needs are set to **natural (self origin)**, regardless of `keepInventory` and as a safety net even if a `permanent` marker slipped through (4.5). Without this, a player who lost a heart (or whose replacement heart was routed away) respawned without one and died again after every grace timer. A **kept replacement** that leaves a vital rule active (for example a heart with `"inherit_functions": false` and no `circulation`) leaves the body as if routed `corpse` (falling back to `drop`), overriding `keepInventory`, `on_death: keep` and `ImplantDeathEvent`; the natural part then comes back. Together with the validation error for `permanent` on vital parts (4.5), no respawn can start inside a vital deficit. GameTests cover both `keepInventory` settings, including a replaced heart routed away and missing lungs.
- **Mobs (M10a):** implants join the mob's loot (`LivingDropsEvent`) if `doMobLoot` is on, always with the `mob` routing: `corpse` becomes `drop`, `keep` is lost with the mob. `ImplantDeathEvent` fires as for players. Missing parts and natural parts never drop.
- **Drop chance (v0.10):** `on_death` routings accept an object form `{"route": "drop", "chance": 0.5}`; a failed roll destroys the implant. Works for `drop` and `corpse`. The roll happens before `ImplantDeathEvent`, which sees the outcome and can change it.
- **Keep-implants rule (v0.10):** `model/death.json` `keep_implants`: `follow_keep_inventory` (default, today's behavior), `always` (use the `keep_inventory` routings), or `never` (use the `no_keep_inventory` routings), so a server can keep items but not implants, or the other way round. It affects implant routing only; part states and the natural-body respawn still follow `keepInventory`.
- **Inactive reasons on death (v0.10):** `disabled`, `unpowered` and mod-defined reasons clear; `toggled_off` stays with a kept implant (8.4).
- **Pools after a death with `keepInventory` (M8):** a pool that left a kept implant `unpowered` at death starts again at its initial value. Otherwise a kept heart without power would restart the grace timer right after every respawn, the same loop the vital restore prevents.

### 16.2 Corpse (Refined in v0.9)
- **Part of the library** (4th content-free exception, see 2), shared by Space-Marine-Mod (organ harvesting) and Cyber-Mod (implant looting).
- **Active only when enabled by a mod or datapack** (`anatomica/corpse.json`, OR-merged, see 14.5). Otherwise, implants drop as items per 16.1.
- Stores a **copy of the body** at time of death (only parts/implants routed to `corpse` by `on_death`) and acts as a `body_holder` (4.1).
- **Harvesting via Procedure API** (`remove` and `extract`). Required tools (e.g., Reductor) and extraction duration are defined by consumer mods.
- **All biological contents decay lazily** inside the corpse (12.1). Coolable via the Cooling API (which also pauses corpse lifetime).
- **Invulnerable**, including against lava, fire, and explosions.
- **M4:** Entity `anatomica:corpse`; the library's `corpse.json` ships `enabled: false`. One clock (`aged`, `decay_rate`, `last_updated`) ages lifetime and contents together, so a decay rate of 0 (cooled, `CorpseService.setDecayRate`) pauses both; parts taken out keep only the freshness the corpse has left them. `play_time` is frozen at death for procedures on the corpse. Loose items (partial drops) are handed to a player who interacts with the corpse, and drop when its lifetime ends.
- **Void death:** No corpse spawns; contents are lost, matching normal Void item loss.
- Vanilla inventory drops normally; the corpse covers anatomical contents only.
- **Lifecycle, Multi-Death & Cleanup (v0.9):**
  - **Lazy max lifetime:** Configurable `max_lifetime` in `corpse.json` via `world_time` (default e.g. `72000` ticks / 1 hour; `0` = infinite), **paused while cooled**, working identically in unloaded chunks.
  - **Auto-despawn:** Automatically despawns once no non-rotted parts or implants remain (or when `max_lifetime` expires).
  - **Multiple deaths:** A player may have multiple active corpses simultaneously (bounded by lifetime/decay).
  - **Manual cleanup:** Public `corpse.discard()` API method for mods plus admin command `/anatomica corpse clear` (no opinionated gameplay disposal mechanic baked into the library).

## 17. Public API (Decision)

Goal: Third-party mods not yet conceived can integrate cleanly without touching internals or putting a body into an invalid state.

### 17.1 Principles
1. **Anatomy changes only through procedures.** Parts, implants, and markers mutate exclusively through the Procedure API — including library commands and internal logic — guaranteeing validation, cascades, sync, and events always fire. Three library-internal transitions are the only exceptions, each with its own event: death routing and the respawn restore (16.1, `ImplantDeathEvent`) and mob loadout assignment (4.1, `MobBodyAssignEvent`).
2. **Runtime values use dedicated methods.** Resources, inactive reasons, toggle states, hotkeys, and freshness/cooling are mutated via dedicated API methods with corresponding events.
3. **Read-only immutable views.** External mods never touch the Data Attachment directly; they inspect bodies through `BodyView` (4.7) and `ImplantInstance` records.
4. **Strict API surface:** Only interfaces, records, events, and constants belong to the API. Implementations reside in `internal` packages annotated with `@ApiStatus.Internal`; experimental APIs carry `@ApiStatus.Experimental`.

```java
BodyView body = AnatomicaApi.body(player).orElseThrow();
boolean seesLeft = body.hasFunction(Functions.LEFT_SIGHT);

Procedure op = Procedure.builder(patient)
    .surgeon(player).at(pos)
    .source(machineSource).sink(machineSink)
    .step(Steps.install(implantStack, BodyParts.LEFT_ARM))
    .build();
ValidationResult check = AnatomicaApi.procedures().validate(op);
RunningProcedure running = AnatomicaApi.procedures().start(op, check.warnings());
running.complete(); // or running.abort()

// Runtime values & freshness
AnatomicaApi.runtime().disable(player, instanceId, Duration.ofSeconds(10));
FreshnessApi.setDecayRate(sampleStack, 0.0, level.getGameTime());
```
Identifier names are illustrative; final signatures are fixed in the Implementation Plan.

### 17.2 Extension Points
| Mechanism | Surface | Purpose |
|---|---|---|
| **Data (JSON)** | Implants, functions, deficit rules, slot categories, resources, patches, tags | Content and balancing without code |
| **Registries** | `anatomica:effect_type`, `anatomica:condition_type`, `anatomica:procedure_step_type` | Custom effect building blocks, conditions, and procedure steps |
| **Events** (NeoForge Event Bus) | Procedure: validate (add messages), start (cancelable), progress, complete, abort, risk, totem; all carry the `ProcedureCause` (v0.10) · Body: inactive start (cancelable, with reason) / end (v0.10, replaces disable start/end), maturation stage reached, `ResourceDepletedEvent`, ability activate (cancelable) / activated / released (0.2.0), toggle changed (v0.10), `FunctionChangeEvent`, `DeficitEvent.Activated` / `Deactivated` · Death: `ImplantDeathEvent` (mutable routing, partial drops) · Mobs: `MobBodyAssignEvent` (v0.10, cancelable, mutable loadout) | Hooking into all lifecycles |
| **Client** | Custom `RenderLayer` registration per body part, embeddable GUI component, `RegisterHudElementsEvent` and notifications (v0.10, 13.1), `RegisterAbilityKeysEvent` and `AbilityKeys` (0.2.0, 8.3) | Custom rendering, screens and HUD |
| **Data hooks (v0.10)** | `requirements` with vanilla predicates, built-in action set incl. `run_function` and `procedure`, lifecycle hooks, before-damage hook, toggles, upkeep, variants, `items` binding, implant tag files, mob loadouts, `conceal`, `fov`/`zoom`, implant `hud` blocks | Datapack and modpack authors get the same reach as code where feasible |

- **Client layers (M5, `api.client`, experimental):** `RegisterBodyPartLayersEvent` (mod bus, client only) with `forPart(partId, layer)` and `forImplant(implantId, layer)`. A `BodyPartRenderLayer` receives a `BodyPartRenderContext` (entity, `BodyView`, part, optional `VisibleImplant`, side (0.3.0), posed bone, pose stack already in bone space, buffers, light, overlay, partial tick, first person). Layers run for players (third and first person) and corpses, after the limb and JSON cuboids. `BodyView.visibleImplants()` also works on appearance-only views. `render(model, texture, modelledFor)` (0.3.0) centers a model on the limb and mirrors it on the other side. The **side** is that of the body slot an implant finally sits in, following slots of other implants, or else of the part. It is part of the appearance, and JSON cuboids and `cover_sight` use the same one. A layer whose implant is unknown or has no `visual` block never runs; the client logs a warning after each data sync.

- **Body widget and inspection (M6, experimental):** `api.client.BodyWidget` and `api.inspection.{InspectionService, BodyInspection}` (see 13).

- **All hooks use NeoForge Events** rather than bespoke callback registries: familiar to modders, cancelable, and prioritizable.

### 17.3 Outside the API
- Data Attachments, networking packets, internal storage codecs, and rendering internals. Relying on them may break on any update.

### 17.4 Artifacts (Decision)
- **`anatomica-api`**: public API jar only; external mods compile against it (`compileOnly`).
- **`anatomica`**: full runtime mod.
- **Optional integration:** A mod may compile against `anatomica-api` and invoke it only when `anatomica` is loaded at runtime.
- 0.1.0 ships the API jar with sources and Javadoc on the GitHub release. A Maven host is an open item.

### 17.5 Versioning (Decision)
- The API remains marked `@ApiStatus.Experimental` until the **Cyber-Mod (decision v0.10)** validates the abstractions as the second consumer, at which point **1.0** is released. Deprecated aliases kept for the v0.10 renames (`ImplantDisableEvent`, `ImplantInstance.disabled()`) are removed at 1.0.
- From 1.0 onward, **Semantic Versioning** applies: breaking changes only in major versions, with deprecations at least one minor version prior to removal.
- **What may grow (0.3.0):** records that Anatomica hands out can gain components, enums and sealed types can gain members, and interfaces marked `@ApiStatus.NonExtendable` can gain methods in minor versions. The mod-author guide lists the records that mods may construct.
- Three independent version numbers: **API**, **JSON schema**, and **storage format** (15.1).

### 17.6 Safeguards and Documentation (Decision)
- **Test content in the repository is an example mod that compiles exclusively against `anatomica-api`.** Any accidental dependency on internals breaks the build automatically.
- **Javadoc is mandatory** on the entire public API.
- Dedicated **"Getting Started"** guides for mod authors and datapack authors. (M6: `docs/guides/getting-started-mod-authors.md`, `docs/guides/getting-started-datapacks.md`; changes in `CHANGELOG.md`.)
- All API changes recorded in the changelog.

### 17.7 Extensive-API Principle (Decision v0.10)
- The library aims to give **mod authors and modpack/datapack authors all the tools and hooks they need up front**, rather than adding them only when a first-party consumer asks. Features from the Cyberware gap analysis (Sections 4.1, 4.2, 5.1, 5.2, 6.2, 6.3, 7.4, 7.7, 8.1–8.4, 8.6, 9.13, 9.14, 11.6, 11.7, 13.1, 14.2.1, 16.1) are therefore in scope before 1.0.
- Guardrails: every new surface still needs Javadoc, a datapack guide entry, a GameTest or `:core` test, and a feature in `verify-anatomica`; risky mechanisms get a spike first (Section 23); the 0-Mixin and no-magic-numbers rules apply unchanged.

## 18. Guidance for Consumer Mods

- **One body, multiple mods:** Multiple mods can operate on the same player simultaneously. Mutual exclusions (e.g., Custodes path vs. cybernetic implants) are expressed through conditions, tags, and markers. Use the shared tags `anatomica:mechanical` and `anatomica:biological` (5.2) so other mods can exclude yours without knowing your IDs.
- **Deficits are global (decision v0.10):** The deficit rules (9) are one rule set for the whole world and every consumer mod. A datapack patch changes them for everyone. Consumer mods should not assume a deficit behaves differently for "their" players; mod-specific consequences belong in implants and markers instead.
- **Magic-Mod Blank value:** Derived via `BodyView` tag counts. The library has no concept of magic.
- **Paired parts:** Implants requiring both eyes check both `left_eye` and `right_eye` via conditions (e.g., Occulobe). Single-sided implants target `left_eye` or `right_eye`.
- **Custom decaying items:** Attach the public `Freshness` Data Component (12.1); opt into the "stay spoiled" flag if conversion to Rotten Flesh is undesirable.

## 19. Commands and Uninstallation

### 19.1 Commands
All subcommands live under `/anatomica` with permission level 2, except `die`. Every command that modifies anatomy goes through the Procedure API (17.1). Commands targeting an installed implant accept a **Slot Address**, **Instance UUID**, or **Implant ID** (returning a clear disambiguation error if multiple copies of that implant ID are installed).

| Command | Purpose |
|---|---|
| `mob assign <targets> <loadout>\|clear <targets>` | (v0.10) Give mobs a body from a loadout file (its chance, entities and spawn types are ignored), or remove it without drops |
| `inspect [target]` (players, and mobs with a body) | Dump complete body: part states, origins, functions, active deficits (with the rules they replace), markers, implant instances (UUID, slot, inactive reasons, variant, toggle states, hotkeys, `on_death` routing), slots, resources, maturation counters, timestamps, active modifiers, vital grace timers (ticks and seconds) |
| `set <part> natural\|missing [target]` | Directly set part state for playtesting (instant procedure bypassing condition checks) |
| `reset [target] [--markers]` | (v0.10) Restore a natural self-origin body as an instant procedure (cause `command`): every part natural, every implant **destroyed** (no items returned, so no duplication). Markers stay unless `--markers` is given. Clears inactive reasons, grace timers and pools |
| `install <implant> [target_slot] [target]` | Install implant directly, with validation |
| `remove <instance\|slot\|implant\|part> [target]` | Remove implant or part, with validation |
| `validate <steps…> [target]` | Validate a procedure and print messages without executing |
| `marker add\|remove <id> [part] [target]` | Add or remove a body/part marker |
| `disable <instance\|slot\|implant> <duration> [target]` | Trigger temporary disable (playtesting) |
| `enable <instance\|slot\|implant> [target]` | End a disable early |
| `maturation <instance\|slot\|implant> set <value> [counter] [target]` | Set maturation counter (playtesting); the counter may be omitted if the implant has one |
| `resource <id> set <value> [target]` | Set a `pool` resource (allocations are derived and rejected) |
| `ability activate <ref> <ability>\|bind <key> <ref> <ability>\|unbind <ref> <ability> [target]` | Debug: activate an ability, or assign/clear a hotkey (key name with optional modifiers, e.g. `ctrl+e`). Key conflicts are only checked in the menu |
| `corpse clear [<targets>\|radius <r>]` | Manually discard corpses for admin cleanup (v0.9); no argument clears every loaded corpse |
| `data dump <implant\|deficit\|corpse\|body\|slot_category\|decay\|procedure\|resource\|runtime\|abilities\|power\|death\|skin\|view\|hud\|mob_loadout>` | Print fully loaded and patched definition |
| `die` | Self-termination, **usable by all players**, Totem triggers, server-config toggleable; reports failure during spawn protection |

### 19.2 Uninstallation (Decision: No Uninstall Command)
- **No `uninstall` command is needed:**
  - **Removing a single content mod:** Unknown implants stay preserved and ignored; unknown replacements behave as natural parts. Re-adding the mod restores everything.
  - **Removing Anatomica itself:** Data Attachments are discarded, attributes are transient, library items and corpses (unknown entity type) vanish, and Vanilla or other mods' items keep their stack but lose Anatomica components (e.g. `Freshness` resets). Cleanup is lazy: data is dropped when its chunk or player is next loaded and saved. Anatomica never edits `options.txt`, but Vanilla writes its `key_key.anatomica.*` key-binding line (only the radial menu key since v0.10) while the mod is installed. They are ignored after removal and dropped at the next options save. `config/anatomica-*.toml` files remain.
- **Spike 13: GO** (`docs/spikes/spike-13-uninstallation.md`). Zero residue in loaded and re-saved chunks and players, and no cleanup command is needed.
- Documentation covers backing up the world, removing the mod, and what is lost: `docs/guides/uninstalling.md` (M6).

## 20. Consumer Mod Requirements (Alignment Check 2026-12-11)

| Requirement | From | Satisfied In |
|---|---|---|
| Totem returning partial vitality to a running minigame | Marine | 7.6 (`custom_handling`), 7.3 |
| Corpse with body copy, harvesting via Procedure API | Marine | 16.2, 4.1 |
| Tissue sample with origin for non-removable systems | Marine | 4.6 (public `Origin` component; item owned by Marine-Mod) |
| Tissue sample and gene-seed decay (with optional non-conversion) | Marine | 12.1 (public `Freshness` component + Cooling API) |
| "Unmodified body" condition and permanent Astartes-path marker | Marine | 4.5, 4.7, 5 |
| Cooldowns between surgeries | Marine | 6.1, 5 |
| Online-playtime maturation (Progenoid Glands, growth) | Marine | 6.1 |
| Secondary heart prevents death without primary heart | Marine | 4.4 |
| Only matured gene-seed routed to corpse on death | Marine | 16.1 (partial-drop event) |
| Occulobe requires both natural eyes | Marine | 5 (condition on both eyes), 18 |
| Hearing with silence/one-ear deficit | Magic | 4.2, 9.2, 9.11 |
| Machine-less sacrifice procedure consuming the removed part | Magic | 7.1, 7.4 |
| Sacrifices persist across death | Magic | 4.5, 16.1 |
| Sacrificing a single eye (Odin) | Magic | 4.2, 9.10 |
| Blank value computed from tags of replaced/installed parts | Magic | 4.7 |
| Future: biological implants crafted from mob parts | Magic | 4.6 (mob origin already persisted) |
| Resistance attributes on implants without hard dependency | Combat | 8.1 |
| EMP / Cyberpsychosis implant disabling & capacity overflow | Cyber | 6, 8.4 |
| Power: implants stop working when energy runs out, by priority, without flicker | Cyber | 6.2, 8.4 |
| Toggleable implants (night vision, claws) | Cyber | 8.3 |
| Situational effects (sunlight, health, armor weight, mob effects) | Cyber | 8.2 (`requirements`) |
| Damage reduction, cancel and reflection (thorns, dodge, missing skin) | Cyber | 8.1 (`on_incoming_damage`), 9.13 |
| Scavenged vs. manufactured quality | Cyber | 5.1 |
| Hidden cyberware (synthskin) | Cyber | 11.6 |
| HUD implants and power-outage notifications | Cyber | 13.1 |
| Cyberzombies with visible ware and drops | Cyber | 4.1, 16.1 |
| Implant items keep their data (battery charge, names) and cooldowns | All | 15.1 |
| Combat dismemberment without custom procedure code | Combat, Cyber | 7.7 |
| Free power in Creative | Cyber | 6.3 |
| Any number of hotkeys for ware, assigned in the radial menu | Cyber | 8.3 |
| Missing lungs drown the player | Cyber | 9.14 |
| Zoom and FOV implants (binocular eyes, wide-angle eyes) | Cyber | 8.6 |
| Clean, stable API for third-party mods | All | 17 |

## 21. Consciously Accepted Limitations

- **One-sided effects:** Effects from a single-sided implant (e.g., cyber-eye Night Vision) apply to the full screen (8.5).
- **Modified clients & F1:** Client-side deficits (black screen half, one-sided audio) can be bypassed by modified clients, and F1 hides the one-eye overlay just like Vanilla's carved pumpkin blur. This is inherent to client-side rendering and not treated as a bug.
- **Inference of hidden implants:** Vanilla syncs certain attributes (e.g., movement speed, scale) to all nearby clients. This also applies to concealed implants (11.6) and to the hitbox.
- **Hotkeys outside Vanilla Controls (v0.10):** ability hotkeys live in the radial menu, not in the Vanilla Controls screen, so Vanilla's conflict list does not show them; the radial menu shows conflicts instead (8.3).
- **Requirements re-check delay (v0.10):** Continuous effects with `requirements` follow world changes (e.g., sunlight) at the runtime poll interval, not instantly.
- **Extra health of mobs (v0.10):** attribute modifiers are not saved, so a mob whose implants raise its max health loses the health above its natural maximum when it loads again.
- **Self-termination with `keepInventory`:** Acts as a free teleport to spawn; modpack authors control `/anatomica die` via config.
- **Harvesting fresh parts via death:** Possible, but not stockpileable due to decay (12.1).
- **Compatibility (out of MVP scope):**
  - Player-model replacement mods (Figura, CPM, EMF): missing limbs may not render accurately.
  - Animation mods (e.g., Better Combat): may re-show hidden arms during custom animations.
  - Curios / Accessories: gloves on missing hands or Totems in Curios slots are unhandled without explicit integration.
  - Pehkui / `scale`: handled natively by multiplying hitbox dimensions by `scale` (see 10).

## 22. Open Items

**Playtest tuning (values in datapack JSON):**
- [ ] Confirm legless hitbox dimensions in playtest (standing ≈ 1.125, sneaking < 1.0)
- [ ] Tune legless crawl speed, hop height, and horizontal hop impulse in playtest
- [ ] Tune per-part decay durations and default corpse `max_lifetime` in playtest

**Technical verification & pre-release:**
- [ ] One ear missing: behavior on music and non-positioned sounds (Spike 4)
- [ ] Maven hosting for `anatomica-api` (0.1.0 ships jars on the GitHub release)
- [ ] Re-verify "Anatomica" name availability on CurseForge and Modrinth before release

**v0.10 follow-ups:**
- [x] Fix the stale Javadoc in `ProcedureConfig` (`vitalGraceTicks` is used since M4; fixed in M6.1)
- [ ] Write the Cyber-Mod specification (second consumer, unlocks 1.0)
- [ ] Tune `model/power.json`, `model/skin.json` and mob loadout weights in playtest

**Post-MVP:**
- [ ] Rendering of parts with mob origin
- [ ] Resource-pack model replacement for implant cuboids (Blockbench export, 11.3)
- [ ] Scan API (reveals concealed implants, 11.6), Curios integration
- [ ] Mob bodies beyond appearance + effects + drops (procedures on living mobs, mob deficits)

## 23. Spikes (by Priority)

**First (highest technical risks):**
1. **Vertical slice "Legless Player":** `EntityEvent.Size` per pose including eye height, `refreshDimensions` on both sides, sync to observing clients, automatic crouch transition into 1-block gaps, ground crawl in 1-block tunnels, low hops with forward impulse without rubberbanding, interaction with `scale` (Space Marine height), 2-player multiplayer test, GameTest.
2. **Rendering missing parts:** `RenderPlayerEvent`, `RenderArmEvent`, armor layers, best-effort hiding of chestplate sleeves for missing arms.
3. **Foreign body parts:** Acceptance criteria from 11.4, else fall back to Plan B.
4. **0-Mixin deficits:**
   - Item use, armless empty-hand block interaction, flat-1 headbutt ignoring held weapon, mouth-slot (Hotbar Slot 0) pickup, `BreakSpeed`, `anatomica:two_handed`, `no_digestion` (0 nutrition while keeping potions/special effects), ejecting items from locked slots including full inventory, Creative/Spectator suspension
   - **Automatic main-hand swap:** Server-side `Player.setMainArm(HumanoidArm)` without touching `options.txt`, clean coexistence with Vanilla `ClientInformation` packets (fallback: in-memory-only client option)
   - **Missing eyes:** Black half-screen (1 eye) or full-screen (both eyes) overlay via `RegisterGuiLayersEvent` (hiding on F1)
   - **One ear:** Sound wrapper via `PlaySoundEvent` (mirrored position, Mono mode), moving sounds, music and non-positioned sounds
   - **Both ears:** Complete silence (mute all sounds), hiding subtitles layer
5. **Corpse:** Lying player model with skin and body layers, persisting body copy, procedures on corpses, lazy decay of contents, lazy `max_lifetime` (paused while cooled) + auto-despawn when empty/rotted, invulnerability, Void death, `corpse.discard()`.

**Next:**
6. **Procedures with duration:** Sequential virtual-body validation, body locking, `lock()`/`unlock()` source hooks, abort on logout/death/server stop, `custom_handling` Totem, atomic re-validation & commit on `complete()`.
7. **Clocks:** Reading `minecraft:play_time` lazily, maturation counters, cooldowns, and `disabled` durations across logout and server restart.
8. **Datapack registries and composable patches:** Loading, ID-keyed deep-merge + `$add`/`$remove`/`$replace` list ops, OR-merged `corpse.json`, client sync, generic implant item, `custom_model_data`, skipping unknown attributes.
9. **Active abilities:** 4 fixed ability keybinds (replaced by free hotkeys in Spike 19) + 1 radial menu key, server-stored bindings, Vanilla input triggers via packet.
10. **GUI component:** 3D model inside a Screen, ray-picking including individual eyes and ears, corpse support, part-list fallback. **GO** (`docs/spikes/spike-10-gui-picking.md`).
11. **Death, Totem, and self-termination:** `on_death` variants, partial-drop event, `permanent` marker, `/anatomica die` custom damage type, per-deficit vital grace timers persisted across save/load + client warning. **GO** (`docs/spikes/spike-11-death-totem.md`).
12. **Decay & Cooling:** Checkpoint-based lazy `Freshness` component & `FreshnessApi.setDecayRate()`, bar & tooltip, lazy conversion on player tick / `PlayerContainerEvent.Open` / `FreshnessApi.resolve()`, "stay spoiled" option, test cryo-container.
13. **Uninstallation:** Test world — remove example content mod first, then remove Anatomica; verify zero leftover state (including `options.txt`). **GO** (`docs/spikes/spike-13-uninstallation.md`).

**v0.10 (before the matching milestone):**
14. **Predicate and effect bridge:** Build a `LootContext` for an implant holder (which parameter set works without an enchanted item, see `LootContextParamSets` in `_refs`), evaluate `minecraft:predicate` references and inline loot conditions; check whether `EnchantmentEntityEffect` instances can be applied without an enchanted `ItemStack` (fallback: same JSON shapes, own implementation). Measure the cost of re-checking requirements on the runtime poll.
15. **Before-damage hook:** `LivingIncomingDamageEvent` scale/add/cancel/reflect from several implants, interaction with armor, Totem, `prevent_death` and invulnerability frames; reflect without recursion.
16. **Power upkeep:** lazy time-to-zero and restart thresholds across priorities, no flicker, interaction with toggles and `ResourceDepletedEvent`, behavior across logout and unloaded chunks.
17. **Humanoid mob bodies:** body attachment and appearance sync for Zombie/Skeleton/Piglin, missing-part and implant rendering through the shared pipeline on `HumanoidMobRenderer`-based renderers with 0 Mixins, hitbox, loadout spawning, drops.
18. **Skinless look and concealment:** swapping the player texture for the placeholder muscle texture without Mixins (first and third person, corpse), and server-side appearance filtering with `show_as: natural`.
19. **Radial menu and free hotkeys:** key and mouse capture through `InputEvent.Key`/`InputEvent.MouseButton.Pre` without firing in screens or chat, modifier handling, conflict detection against all registered key mappings, hold/toggle modes with movement passing through, many-entry paging; zoom smoothing, scroll capture only while zoomed, and sensitivity scaling (8.6). **GO** (`docs/spikes/spike-19-radial-hotkeys-zoom.md`).

Acceptance criteria per spike will be defined in the Implementation Plan.

## 24. Milestones

1. **M1 – Walking Skeleton:** Multi-artifact build (`anatomica-api`, `anatomica`, and API-only example mod). `AnatomicaApi` with `BodyView`. Data Attachment with final v1 storage format, data-driven natural body with the 11 functions, states, split owner/appearance sync, hitbox, legless locomotion, missing arm/leg rendering, `inspect` and `set` commands.
2. **M2 – Implants and Procedures:** Datapack registries, composable patches, slot categories, implant-provided functions, markers, origins (player & mob), conditions & condition types, duplicate implant instances (UUID + slot address), generic implant item, procedures with duration/context/events/virtual simulation/source locking, natural-part re-attachment & transplant, Totem modes, natural body part items, lazy decay & Cooling API, commands `install`, `remove`, `validate`, `marker`, `data dump`. Body part items keep their placeholder icon; the origin-skin item renderer ships with M5 skin-format rendering.
3. **M3 – Effects, Resources, and Time:** Effect building blocks, transient attributes (with optional external attributes), event hooks, `disabled` state, `allocation` & `pool` resources with soft-cap overflow tiers and `ResourceDepletedEvent`, clocks, maturation counters, cooldowns, active abilities with 4 fixed keybinds and radial menu. Deferred to M4: `on_death`/`prevent_death`, function and deficit events, vital grace timers, frozen corpse `play_time`; deferred to M6: a HUD for cooldowns and resources (M3 shows cooldowns in the radial menu only).
4. **M4 – Deficits, Death, and Corpse:** Deficit rules with priority/`replaces`, all standard deficits including one-eye/one-ear, server-side main-hand swap, two-handed items, armless mouth-slot/headbutt, `no_digestion`, Creative/Spectator suspension, independent vital grace timers + client warning, per-implant `on_death`, partial-drop event, corpse entity with lazy lifetime/cleanup, `/anatomica die` with Totem, `/anatomica corpse clear`.
5. **M5 – Visible Implants:** Origin-skin rendering for body part items, skin-format replacement textures, cuboid attachments, mod `RenderLayer` API, foreign body parts (if Spike 3 passes). Delivered: `visual` implant block, data-driven `render_bone`, visible implants in the appearance, shared part render pipeline (third/first person, corpses), `RegisterBodyPartLayersEvent`, 3D limb items, `[rendering]` client config.
6. **M6 – Polish & Hand-off:** GUI component, uninstallation verification, complete Javadoc and "Getting Started" guides, playtest. Delivered: inspection sessions (`api.inspection`), `BodyWidget` with eye/ear `gui_marker` picking, ghost limbs and a detail panel, the example inspector, the `[hud]` cooldown/resource HUD (clear of the hotbar), the uninstall, mod-author and datapack guides, and `CHANGELOG.md`. The widget, inspector and HUD passed a manual client playtest (2026-12-11). The public API is frozen at 1.0 once the Cyber-Mod confirms the abstractions hold (17.5).

**Planned (v0.10):**

- **M6.1 – Fixes before any consumer:** the `vital` deficit flag (9.1), respawn vital restore and the `permanent`-on-vital validation error with `keepInventory` GameTests (16.1, 4.5); drowning without lungs via `LivingBreatheEvent` (9.14); whole-item round-trip with the public implant component and consumer item types, cooldowns/maturation on the item (15.1, 14.2); `/anatomica reset` (19.1); stale `ProcedureConfig` Javadoc. **Space-Marine-Mod can start after M6.1** and runs in parallel with M7–M10, pulling their features in as they land. **Delivered (2026-12-11):** `vital` on deficit rules (explicit or implied by `lethal`); `VitalParts` drives the `permanent_on_vital` error, the `fatal` warning and a minimal respawn restore, which also overrides a slipped-through `permanent` and keeps its marker; `no_respiration` uses the `no_breathing` block; installed instances keep the source item as opaque `stored_item` (its NBT as chunked SNBT, since item JSON narrows typed NBT), and the library-internal `anatomica:implant_state` component carries running cooldowns, maturation progress (frozen outside a body) and hotkeys (restored into free slots); stored items are stripped from client body sync; `ItemService.implantComponent()`; `/anatomica reset [target] [--markers]` as one instant procedure (the `command` cause follows with `ProcedureCause` in M8).
- **M7 – Effects 2.0:** Spikes 14 and 15. Inactive state with reasons and the API/event renames (8.4); `requirements` with the vanilla predicate bridge (8.2); action set incl. `run_function`, `effect_immunity`; damage source in hooks and `on_incoming_damage` (8.1); lifecycle hooks; toggle abilities (8.3); copy-count scaling. **Delivered (2026-12-15):** Spikes 14 and 15 GO (`docs/spikes/spike-14-*`, `spike-15-*`). `ImplantInstance.inactiveReasons()`, `ImplantInactiveEvent` (the deprecated `ImplantDisableEvent` still fires for `disabled`), `RuntimeService.addInactiveReason`/`removeInactiveReason`, `ActivationResult.INACTIVE` and `REQUIREMENTS_NOT_MET` (`DISABLED` deprecated, no longer returned); `requirements` with body conditions and vanilla predicates (IDs resolved at test time, inline conditions via `LootItemCondition.DIRECT_CODEC`), re-checked each runtime poll; actions `damage`, `heal`, `remove_mob_effect`, `air`, `food`, `impulse`, `ignite`, `extinguish`, `run_function` (permission level 2, as the target), `play_sound`, `spawn_particles`, targets `self|attacker|target` (`other` kept); `effect_immunity`; `damage_types` filters, `on_incoming_damage` (results always apply, actions and reflect only for hits that pass invulnerability frames); `on_install`/`on_remove` after a procedure commits, `on_inactive`/`on_active` on the transitions, `on_respawn` (not after the End exit); toggle abilities with `AbilityEvent.Toggled`, `RuntimeService.setToggle`/`toggleState`, and a depleted pool switching off its draining toggles; level-based values with the copy count as level and `stacking: scaled` (only the first effective copy contributes continuous effects and hooks); inactive reasons and toggles travel with the item; example `reflex_plating` and `night_lens`. Not yet: `unpowered` (M8), `procedure` action (M8).
- **M8 – Power, Items and Data Surgery:** Spike 16. Upkeep with priority and hysteresis (6.2); free power in Creative/Spectator (6.3); attribute-based max (6); variants (5.1); `items` binding (14.2.1); implant tag files and shared tag vocabulary (5.2); death drop chance and `keep_implants` (16.1); instant procedure helper, `ProcedureCause`, drop sink and the guarded `procedure` action (7.7). **Delivered (2026-12-15):** Spike 16 GO (`docs/spikes/spike-16-power-upkeep.md`). `upkeep` with `model/power.json`, `unpowered` persisted (8.4), `Cause.POWER_RESTORED`; free power; `max_attribute`; `variants` with `stacking: scaled_per_variant` and the `anatomica:variant` component; `items`; implant tag files; `on_death` chance and `model/death.json`; `InstantProcedure`, `ProcedureCause`, `ProcedureItemSink.dropAt`, the `anatomica:procedure` action; `data dump power|death`; network protocol 6. Fixes to M4/M7: `on_death` actions now run (they were skipped because the holder is already at 0 health), and `damage` on the holder works with PvP or friendly fire off. Example `pulse_heart`, `spider_eye`, `escape_rig`, battery variant `scavenged`. Not yet: mob upkeep (M10).
- **M9 – Visibility and UI:** Spike 18. Concealment (11.6); removable skin, `integument`, `no_skin` and the skinless look (4.2, 9.13, 11.7); HUD extension API, notifications and implant `hud` blocks (13.1); radial menu rework with unlimited hotkeys, removal of the 4 fixed ability keybinds (8.3, Spike 19); `fov` and `zoom` view blocks (8.6). Split into two stages:
  - **M9a – Skin and concealment. Delivered (2026-12-15):** Spike 18 GO (`docs/spikes/spike-18-skinless-concealment.md`). Removable skin with `integument`, `no_skin`, the deficit block `damage_taken` and `model/skin.json` (9.13); skinless look on players and corpses (11.7); `conceal` with server-side filtering (11.6); `BodyView.isSkinless()`; `data dump skin`; network protocol 7. Redrawn limbs of glowing invisible players keep their outline.
  - **M9b – HUD, radial menu, hotkeys, `fov` and `zoom`. Delivered (2026-12-16):** Spike 19 GO (`docs/spikes/spike-19-radial-hotkeys-zoom.md`). Radial menu without a `Screen`, free hotkeys per instance (`RuntimeService.setHotkey`, `BodyView.hotkeys`; the 4 slots and their API are gone); `HudElement` and `RegisterHudElementsEvent`, `AnatomicaApi.notifications()` and `ClientNotifications`, implant `hud` blocks, resource `hud`, `model/hud.json`; `fov`, `zoom` and `model/view.json`; `data dump view|hud`; network protocol 8. Fix: rounding noise in a net rate no longer keeps a toggle from switching on. Example `binocular_eyes` and a HUD element.
- **M10 – Humanoid Mob Bodies:** Spike 17. Split into two stages:
  - **M10a – Bodies, loadouts, effects, drops. Delivered (2026-12-17):** Spike 17 server part GO (`docs/spikes/spike-17-mob-bodies.md`). `mob_loadout` with patches, the tag `anatomica:humanoid_mobs`, `AnatomicaApi.mobBodies()`, `MobLoadout`, `MobBodyAssignEvent`; effects, hooks, pools, upkeep and `prevent_death` on mobs; implants in the mob's loot; `mob assign|clear`, `inspect <mob>`, `data dump mob_loadout`. Breaking: `ImplantDeathEvent.holder()` is a `LivingEntity`. Example `cyber_zombie`.
  - **M10b – Appearance and hitbox. Delivered (2026-12-17):** Spike 17 client part GO. Mobs render through the shared pipeline, babies, outer clothes, armor and held items included (11.8); appearance sync to trackers (15.2); legless hitbox with `mob_height_factor` (10). Fix: the name tag of a legless player no longer sinks into the head.
- **1.0:** after the Cyber-Mod validates the API; deprecated aliases removed; storage format v1 and JSON schema frozen.
