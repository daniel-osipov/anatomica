# Uninstallation (Spike 13)

Verify SPEC §19.2. Removing a content mod (`anatomica_example`) keeps its implants preserved and ignored, and re-adding the mod restores them. Removing Anatomica itself leaves no `anatomica*:` residue in the world: no player attachments, no corpse entities, no Anatomica items or components. The known exceptions are recorded below. Player attachments exist only after a real player joins, so the live journey uses three client runs that share one game directory. The Gradle wiring and the residue scanner are automated.

## Sub-features

- `run-isolation`: `:spikes:runSpike13Full` loads `anatomica` and `anatomica_example`, `runSpike13NoExample` loads `anatomica` only, and `runSpike13Vanilla` loads no mods. All three share `spikes/run-uninstall/` and use the empty `spike13` source set, so the classpath holds no `neoforge.mods.toml`.
- `content-mod-removal`: with the example mod removed, `inspect` still lists the `anatomica_example:*` implants, marked unknown/ignored. The replaced arm acts as natural. Re-adding the mod restores the same instances.
- `library-removal`: with Anatomica removed, the vanilla boot logs unknown attachment, entity, item and statistic warnings only. After a save, the world scan finds no `anatomica*:` hits. Anatomica items and corpses are gone. Vanilla items keep their stack and lose only the Anatomica component (the chest beef stays as plain beef), and the control item (`minecraft:stone`) is unchanged.
- `client-options`: while Anatomica is installed, vanilla writes the `key_key.anatomica.*` key-binding lines to `options.txt`. After removal they are ignored on load and dropped at the next options save.
- `residue-scanner`: `spikes/scripts/spike13.py` parses gzip NBT and Anvil `.mca` files and reports namespaced keys and values with their NBT paths.

## How to get to it (user POV)

- A server owner or player backs up the world, deletes `anatomica_example-*.jar` (or `anatomica-*.jar`) from `mods/`, and starts the game again.
- In development, the same steps are reproduced by the three Gradle client runs above, with the seed functions `spike13:corpse` and `spike13:player` from `spikes/spike13/datapack/`.

## Driving it with Gradle, spike13.py, and a manual client

Preconditions:

- `$RUN_ID` and `$VERIFY_DIR` are exported outside the repository (`mkdir -p "$VERIFY_DIR"`).
- No other Minecraft client is using `spikes/run-uninstall/`.
- For the live journey, a desktop session with a display (the client runs open a game window).

Automated:

- **Scanner unit tests.** `python3 -I spikes/scripts/test_spike13.py 2>&1 | tee -a "$VERIFY_DIR/uninstallation.log"` ends with `OK` (4 tests). These cover an attachment key path, a list-item ID, a value from another namespace, a clean file, gzip `.dat`, an Anvil `.mca` chunk, and `options.txt` lines.
- **Run isolation.** First run `./gradlew :spikes:createSpike13FullLaunchScript :spikes:createSpike13NoExampleLaunchScript :spikes:createSpike13VanillaLaunchScript -q --console=plain`, which must exit `0`. Then run:
  ```bash
  cd spikes/build/moddev
  for r in Full NoExample Vanilla; do
    echo "$r mods: $(grep -o "fml.modFolders=[^ \"']*" runSpike13$r.sh | cut -d= -f2 | tr ':' '\n' | cut -d'%' -f1 | sort -u | tr '\n' ' ')"
    echo "$r repo classpath: $(tr ':' '\n' < spike13${r}RunClasspath.txt | grep dev/anatomica | grep -v moddev/artifacts | sed 's|.*/spikes/||' | tr '\n' ' ')"
  done | tee -a "$VERIFY_DIR/uninstallation.log"
  cd -
  ```
  Expect `Full mods: anatomica anatomica_example`, `NoExample mods: anatomica`, and an empty `Vanilla mods:`. Every repo classpath must be exactly `build/classes/java/spike13 build/resources/spike13`. Any `neoforge`, `core`, `api`, `example` or `spikes/build/resources/main` entry is a **fail**, because FML would load those mods from the classpath anyway.
- **Negative path: the scanner must not trust the seed pack.** `scan_world` skips only `datapacks/spike13/`. A hit anywhere else, including a `.dat_old` backup, counts as residue.

Live journey (manual client; `blocked` headless). After each stage, quit the game completely, then run `python3 -I spikes/scripts/spike13.py snapshot <stage>`. Evidence goes to `spikes/run-uninstall/spike13-evidence/`; copy it into `$VERIFY_DIR` afterwards.

1. **Stage `1-full`:** run `./gradlew :spikes:runSpike13Full`.
   - Click Options → Done, which forces an options save.
   - Create the world **`spike13`** (Survival, cheats on).
   - Run `python3 -I spikes/scripts/spike13.py install-pack`, then `/reload` in game.
   - Run `/function spike13:corpse` (you die and respawn), then `/function spike13:player`.
   - Save and quit.
   - Expect: the `playerdata/*.dat` lines in `1-full-scan.txt` list the replaced right arm, the blade, the batteries and the marker with their instance UUIDs. This is the baseline for stage 3. The `entities/` lines list the corpse body copies. `1-full-options.txt` contains `key_key.anatomica.*` lines.
2. **Stage `2-noexample`:** run `runSpike13NoExample`, open the world, run `/anatomica inspect` and open the chest. Expect the example implants to be listed but ignored, and no crash.
3. **Stage `3-readded`:** run `runSpike13Full` again and repeat stage 2. Expect the same instance UUIDs, slots and marker as in stage 1.
4. **Stage `4-vanilla`:** run `runSpike13Vanilla`, open the world (accept the missing-mods warning), open the chest, click Options → Done, then quit.
   - Expect `4-vanilla-scan.txt` to have **no** `anatomica*:` hits, including the `.dat_old` backups (verified 2026-12-10).
   - Expect `4-vanilla-options.txt` to have no `anatomica` lines.
   - Expect `4-vanilla-notable.txt` to list only these: `-> MISSING` for both mods, `Encountered unknown or non-serializable data attachment anatomica:body. Skipping.`, `Skipping Entity with id anatomica:corpse`, `Tried to load invalid item` for each Anatomica item or component, `Invalid statistic … anatomica:implant`, and `Failed to load function spike13:*` (the seed pack's own commands).

## Gotchas

- **Command output inside `/function` is hidden.** Run `/anatomica inspect` by hand. The stage-1 baseline is the world scan, not chat.
- **The spikes mod must not be loaded** in these runs. Its Spike 1/4/5/11 hooks change death, size and corpse behaviour. That is why `anatomica_spikes` is not in `loadedMods`, and why the seed functions come in as a world datapack.
- **`loadedMods = []` alone does not remove a mod.** FML 4's `UserdevLocator` also loads every `META-INF/neoforge.mods.toml` it finds on the classpath. That is why the runs use the empty `spike13` source set.
- **`options.txt` is written by vanilla**, not by Anatomica. `Options.save()` writes every registered key mapping. Anatomica never edits the file itself.
- **Cleanup is lazy.** Anatomica data is dropped only when its chunk or player is loaded and saved again. Chunks nobody visits and players who never log in again keep inert `anatomica*:` tags. For a clean scan, keep the seed near spawn and use the same player.
- **Config files stay behind.** `config/anatomica-client.toml` and `<world>/serverconfig/anatomica-server.toml` are normal NeoForge config files and are not deleted on uninstall. The uninstall docs must mention them.
- **A world created by the dedicated smoke server has no player data**, so the headless RCON harness cannot cover this feature. Do not weaken the journey to world-only checks and report it as a `pass`.
