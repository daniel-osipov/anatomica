# Spike 13 — Uninstallation

**Status:** **GO (Verified in a manual client run, 2026-12-10).** Removing a content mod loses nothing. Removing Anatomica leaves no Anatomica data in any chunk or player that is loaded and saved again. No cleanup command is needed.
**Implementation:**
- Gradle runs `:spikes:runSpike13Full|NoExample|Vanilla` (`spikes/build.gradle`), which share the game directory `spikes/run-uninstall/`.
- Seed pack `spikes/spike13/datapack/` (`spike13:corpse`, `spike13:player`).
- Residue scanner `spikes/scripts/spike13.py` (gzip NBT, Anvil `.mca`, `options.txt`, config), with tests in `test_spike13.py`.
**Verification map:** `.agents/skills/verify-anatomica/features/uninstallation.md`

## Procedure
A single-player world `spike13` (a normal world with structures) was seeded with Anatomica and the example mod:
- **Player:** cyber arm replacing the right arm, an arm blade in its `forearm` slot, 2 batteries, the left leg missing, a body marker and the `energy` resource. The inventory held implant items.
- **Corpses:** 5 corpses (`anatomica die`), each with a body copy.
- **Ground:** a dropped implant item.
- **Chest:** an implant item, `minecraft:beef` with an `anatomica:freshness` component, and `minecraft:stone` as a control.

The world was then opened in turn with: both mods, then Anatomica only, then both again, then no mods. After each session the scanner reported every `anatomica*:` key and value in the world, `options.txt` and `config/`.

## Key Findings (NeoForge 1.21.1)
1. **Removing a content mod is lossless.**
   - With `anatomica_example` missing, `inspect` lists all 4 implants as `{unknown: kept}`, and the replaced arm evaluates as `natural` (still drawn).
   - The saved body is unchanged byte for byte after the save without the mod: the same instance UUIDs, slot addresses, marker and `energy` value.
   - Implant items show "Unknown implant" but keep their component.
   - Re-adding the mod restores everything: `right_arm=replaced`, the blade back on `<cyber_arm>#forearm`, both visible again, and energy at 80/80. The saved data is identical to the previous stage.
2. **Removing Anatomica drops all of its data on load, and the next save writes none of it back.** The scan after the vanilla session found **0 hits** in `level.dat`, `playerdata`, `entities`, `region` and `stats`, including both `.dat_old` backups. Vanilla and NeoForge logged:
   - `AttachmentHolder`: `Encountered unknown or non-serializable data attachment anatomica:body. Skipping.`
   - `EntityType`: `Skipping Entity with id anatomica:corpse` (×5). The corpses and their contents are gone.
   - `ItemStack`: `Tried to load invalid item … anatomica:implant` for every Anatomica item: inventory, chest, dropped, and inside corpses. Those stacks are gone.
   - `ServerStatsCounter`: `Invalid statistic … anatomica:implant`. The entry is dropped on the next save.
3. **Vanilla items keep their stack and lose only the Anatomica component.**
   - The chest beef that had `anatomica:freshness` loads as plain `minecraft:beef` with the same slot and count. Vanilla logs an `ERROR` (`Tried to load invalid item … missed input`), but `ItemStack` decodes with `resultOrPartial` and keeps everything else. The freshness state is lost, so the item is fresh again.
   - The control `minecraft:stone` is unchanged.
   - This also holds for other mods' items that carry the public `Freshness` or `Origin` component (SPEC §18).
4. **`options.txt` is written by vanilla, not by Anatomica.**
   - While Anatomica is installed, `Options.save()` writes one line per registered key mapping: `key_key.anatomica.ability_1..4` and `key_key.anatomica.radial_menu`.
   - After removal, `Options.load()` only reads keys that are registered, so the lines are ignored. The next options save drops them; the stage-4 file has **0** Anatomica lines.
   - The SPEC wording "never modified" was too strong. Anatomica itself never edits the file, and the leftover lines are harmless.
5. **Config files stay behind.** `config/anatomica-client.toml` and `config/anatomica-server.toml` remain after uninstall. They are normal NeoForge config files: inert without the mod, and reused if it is reinstalled.
6. **Cleanup is lazy.** Data is dropped only when its holder is **loaded** and then **saved**.
   - In this world every chunk and player with Anatomica data was near spawn, so all of it was rewritten.
   - Chunks nobody visits and players who never log in again keep their `anatomica*:` tags on disk. Vanilla never reads them, so they do no harm and need no cleanup.
   - The same applies to datapacks in the world that use `/anatomica` commands: their functions fail to load (`Failed to load function`), and they belong to the world owner.

## Consequences
- **No uninstall command.** SPEC §19.2 stays as decided, with its claims adjusted:
  - `options.txt` gets vanilla-written key-binding lines that disappear at the next options save;
  - config files remain;
  - cleanup is lazy, per chunk and per player;
  - vanilla or other mods' items lose only the Anatomica components (for example, freshness resets).
- **`docs/guides/uninstalling.md` (M6 docs)** must cover:
  - back up first;
  - remove content mods before, or together with, Anatomica;
  - what is lost: bodies, implants, corpses with their contents, Anatomica items, freshness and origin data on other items;
  - the config files to delete by hand if wanted.
- **The dev runs must use an empty source set.** FML 4's `UserdevLocator` loads every `META-INF/neoforge.mods.toml` on the classpath as well as the `loadedMods` folders. A run that should go without a mod therefore cannot use a source set whose classpath contains that mod.

## Verified Checks
- `python3 -I spikes/scripts/test_spike13.py`: 5 tests OK. They cover an empty or truncated region file, an attachment key path, a list item ID, a foreign namespace value, gzip `.dat`, an Anvil chunk and `options.txt`.
- Launch scripts: Full loads `anatomica` and `anatomica_example`, NoExample loads `anatomica`, and Vanilla loads no mods. All three have only the empty `spike13` source set on the classpath.
- Manual client stages `1-full` → `2-noexample` → `3-readded` → `4-vanilla`. Evidence is in `spikes/run-uninstall/spike13-evidence/` (gitignored).
  - World hits: 122 → 131 (one more dropped item picked up) → 131 → **0**.
  - `options.txt` Anatomica lines: 5 → 5 → 5 → **0**.
