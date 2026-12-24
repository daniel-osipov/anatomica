# Mob bodies

Verify M10: humanoid mobs get a body from a **spawn loadout**, the API or a command. Attributes, hooks, pools and upkeep work on them, and implants join their loot. Example content: the loadout `anatomica_example:cyber_zombie` and a `MobBodyAssignEvent` listener that takes cyber arms from babies. Players see missing limbs and visible implants on the mob, and a legless mob is shorter.

## Sub-features

- `m10-loadouts` covers `anatomica/mob_loadout/` with `chance`, `spawn_types`, weighted `sets` and patches. Several matching files roll on their own and add up; what does not fit is left out.
- `m10-assign` covers one roll per spawn (saved), `MobBodyAssignEvent` (cancel, change), conversion, and mobs without a loadout, which keep no attachment.
- `m10-runtime` covers attribute modifiers, hooks, `prevent_death` and upkeep on a zombie. No deficits, abilities or procedures.
- `m10-drops` covers the `mob` routing of `on_death` (default: `no_keep_inventory`), implants that drop as their own `item`, `doMobLoot`, and `ImplantDeathEvent`.
- `m10b-looks` covers the appearance sent to tracking players (on tracking, on change, after a reload, after `mob clear`, with `conceal`) and the picture: limbs, skinless look, babies, outer clothes, armor, held items, name tags.
- `m10b-hitbox` covers `mob_height_factor`, also for babies, scaled, loaded and riding mobs.
- `m10-commands` covers `mob assign`, `mob clear`, `inspect <mob>` and `data dump mob_loadout [id]`.

## How to get to it (user POV)

- Players meet a zombie with an implant and loot it.
- Operators run `/anatomica mob assign <targets> <loadout>`, `/anatomica mob clear <targets>` and `/anatomica inspect <mob>`.
- Datapack authors write `mob_loadout` files; mod authors use `AnatomicaApi.mobBodies()` (see `docs/guides/`).

## Driving it with smoke_rcon.py & Gradle

Preconditions:

- `$VERIFY_DIR` is exported outside the repository (`mkdir -p "$VERIFY_DIR"`).
- Smoke server started cleanly via `smoke_rcon.py --state-dir "$VERIFY_DIR" start`, and `doctor` exited `0`.

- **Assign, inspect, loot.** Run:
  ```bash
  rc() { python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/mob-bodies.log" "$1"; }
  rc 'summon minecraft:zombie 0 200 0 {NoAI:1b,NoGravity:1b,PersistenceRequired:1b,Tags:["cy"]}'
  sleep 1
  rc 'anatomica inspect @e[tag=cy,limit=1]'
  rc 'anatomica mob assign @e[tag=cy] anatomica_example:cyber_zombie'
  rc 'anatomica inspect @e[tag=cy,limit=1]'
  rc 'kill @e[tag=cy]'
  sleep 1
  rc 'execute as @e[type=item] run data get entity @s Item'
  rc 'kill @e[type=item]'
  ```
  Expect `Zombie has no Anatomica body`, then `Gave a body to 1 mobs`. The second `inspect` lists either `cyber_arm` (with the modifier `servo_strength=2.0`) or a missing left arm with `guardian_chip`. The items include what `inspect` listed.
- **Clear.** Summon and assign again, then run `anatomica mob clear @e[tag=cy]` twice. Expect `Removed the bodies of 1 mobs`, then `No mob was changed`. Clean up with `kill @e[tag=cy]` and `kill @e[type=item]`.
- **Negative path.** `anatomica mob assign @e[tag=cy] anatomica_example:nope` answers `Unknown mob loadout anatomica_example:nope`.
- **Spawn roll from a datapack, with broken files.** `$VERIFY_DIR` and `rc` are the ones from above. Run:
  ```bash
  D=neoforge/run-smoke/world/datapacks/verify_mobs
  L=$D/data/verify/anatomica/mob_loadout
  mkdir -p "$L" "$D/data/verify/anatomica/mob_loadout_patches"
  printf '%s' '{"pack":{"pack_format":48,"description":"verify"}}' > "$D/pack.mcmeta"
  printf '%s' '{"entities":"minecraft:skeleton","chance":0,"spawn_types":["command"],"sets":[{"missing":["anatomica:left_arm"],"implants":[{"id":"anatomica_example:cyber_arm"}]}]}' > "$L/skeleton.json"
  printf '%s' '{"target":"verify:skeleton","chance":1}' > "$D/data/verify/anatomica/mob_loadout_patches/always.json"
  printf '%s' '{"entities":"minecraft:skeleton","chance":2,"sets":[{}]}' > "$L/bad_chance.json"
  printf '%s' '{"entities":"minecraft:husk","spawn_types":["naturel"],"sets":[{"implants":[{"id":"gone:arm"}]}]}' > "$L/typo.json"
  rc reload
  sleep 5
  grep "verify:\|Loaded Anatomica data:" neoforge/run-smoke/logs/latest.log | tail -5 | tee -a "$VERIFY_DIR/mob-bodies.log"
  rc 'summon minecraft:skeleton 0 200 0'
  rc 'summon minecraft:zombie 0 200 0'
  sleep 1
  rc 'anatomica inspect @e[type=skeleton,limit=1]'
  rc 'anatomica inspect @e[type=zombie,limit=1]'
  rc 'kill @e[type=!player]'
  rc 'kill @e[type=item]'
  rm -rf "$D" && rc reload
  ```
  Expect:
  - `Skipping mob loadout 'verify:bad_chance'` at `chance`: `Expected a number in [0, 1]`.
  - Warnings that `verify:typo` names the unknown implant `gone:arm` and the unknown spawn type `naturel`.
  - The load line reports `3 mob loadouts`: the example's, `skeleton` and `typo`.
  - The skeleton rolled, because the patch raised its chance from 0: `anatomica:left_arm=replaced(repl=anatomica_example:cyber_arm)`. The arm fills the part that the set removed.
  - `Zombie has no Anatomica body`: no loadout covers a zombie summoned by a command.
- **In-engine GameTests.** Stop the server, then run `set -o pipefail; ./gradlew :neoforge:runGameTestServer --console=plain 2>&1 | tee -a "$VERIFY_DIR/mob-bodies.log"`. Expect `All 160 required tests passed :)` and exit code `0`. The tests are `m10_*`, `m10b_*` and `example_m10_*`.
- **Pure Java.** `./gradlew :core:test --console=plain` covers `MobLoadoutTest`, `DeathRouterTest` and `LocomotionPolicyTest`.
- **Looks in a client on an invisible display (Linux with `mutter` and `Xwayland`; otherwise `blocked`).** Start server, display and client as in steps 1 to 4 of `hud-radial-zoom.md` (helpers `rc` and `ci`, evidence file `mob-bodies.log`), then run:
  ```bash
  D=neoforge/run-smoke/world/datapacks/look
  L=$D/data/look/anatomica/mob_loadout
  mkdir -p "$L"
  printf '%s' '{"pack":{"pack_format":48,"description":"verify"}}' > "$D/pack.mcmeta"
  E='"entities":"#anatomica:humanoid_mobs","chance":0'
  printf '%s' "{$E,\"sets\":[{\"missing\":[\"anatomica:right_arm\"],\"implants\":[{\"id\":\"anatomica_example:cyber_arm\",\"part\":\"anatomica:left_arm\"}]}]}" > "$L/arm.json"
  printf '%s' "{$E,\"sets\":[{\"missing\":[\"anatomica:left_leg\",\"anatomica:right_leg\"]}]}" > "$L/legless.json"
  printf '%s' "{$E,\"sets\":[{\"missing\":[\"anatomica:skin\"]}]}" > "$L/skinless.json"
  rc reload; sleep 5
  rc 'fill -12 199 -12 12 199 12 minecraft:smooth_stone'; rc 'time set 18000'; rc 'gamerule doMobSpawning false'
  rc 'gamemode spectator Tester'; rc 'effect give Tester minecraft:night_vision infinite 0 true'; rc 'tp Tester 0 200.2 7.5 180 5'
  for look in arm legless skinless; do
    rc 'kill @e[type=!player]'; sleep 1; rc 'kill @e[type=item]'; i=0
    for m in zombie husk drowned zombie_villager skeleton stray bogged wither_skeleton piglin zombified_piglin zombie piglin; do
      b=""; [ $i -ge 10 ] && b=",IsBaby:1b"
      rc "summon minecraft:$m $((i * 3 / 2 - 8)) 200 0 {NoAI:1b,Silent:1b,IsImmuneToZombification:1b,CustomName:'\"$look\"',CustomNameVisible:1b,HandItems:[{id:\"minecraft:iron_sword\",count:1},{id:\"minecraft:torch\",count:1}],ArmorItems:[{id:\"minecraft:iron_boots\",count:1},{},{id:\"minecraft:iron_chestplate\",count:1},{}]$b}"
      i=$((i + 1))
    done
    rc "anatomica mob assign @e[type=!player] look:$look"; ci sleep:1 down:F3 key:b up:F3 sleep:.5 shot:$look down:F3 key:b up:F3
  done
  rc 'anatomica mob clear @e[type=!player]'; ci sleep:1 shot:cleared; rm -rf "$D" && rc reload
  ```
  Expect:
  - `arm.png`: no right arm, no sleeve and no sword there. The left arm is gray with a torch, also on drowned, stray and bogged, without a piece of their clothes. The two babies keep a natural left arm, because the example's listener takes theirs.
  - `legless.png`: every body stands on the ground, the white hitbox ends at the top of the head (a husk and a baby's big head stick out a little, as in Vanilla), no boots, name tags right above the heads.
  - `skinless.png`: the whole mob shows muscle, babies with their usual big head.
  - `cleared.png`: plain vanilla mobs at full height.
  - `grep -i "exception" "$VERIFY_DIR/client.log"` shows no render error (library names such as `noexception` do not count).

  Stop everything as in step 9 there.
- **Playtest scenarios.** From the repository root, run `python3 -I $HOME/.claude/skills/playtest/scripts/playtest.py run mob-bodies`. They cover a mob with an implant and a legless mob, which must be low and touch the ground. Look at every picture.

## Gotchas

- `start` already force-loads the chunks around 0/0. Do not run `forceload remove` there, later journeys need them.
- `/summon` with NBT never rolls a loadout, because Vanilla skips the spawn step then. Without NBT it rolls as spawn type `command`, which `cyber_zombie` does not list. Use `mob assign`.
- The roll happens on the mob's first tick. A mob in a chunk that does not tick stays unrolled.
- `/kill` bypasses `prevent_death`, so a `guardian_chip` does not save the mob there.
- Zombies are immune to regeneration. `guardian_chip` heals them to 4 health, but its regeneration does nothing.
