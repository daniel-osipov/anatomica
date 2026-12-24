# HUD, radial menu, hotkeys, and zoom

Verify M9b: abilities and zooms get **free hotkeys** stored per implant instance; the **radial menu** assigns them while the player keeps moving; the **HUD** takes elements from mods and from JSON `hud` blocks and shows notifications; **`anatomica:fov`** and **`anatomica:zoom`** change the owner's view. Example content: `anatomica_example:binocular_eyes`, `cyber_arm`, `battery`, `night_lens`.

## Sub-features

- `m9b-datapack-load` loads 17 implants, `model/view.json` and `model/hud.json`. Broken `fov`, `zoom` and `hud` blocks are skipped with an error that names the file and field.
- `hotkeys` covers `ability bind <key> <ref> <ability>` and `unbind`, travel on the item, one key for several abilities, the rate limit per ability, and rejected packets. Old slot bindings are dropped.
- `ability-release` covers a mod's own key (`key.anatomica_example.overdrive`, unbound by default), holding, `on_release` and the first ready implant.
- `radial-menu` covers hold and toggle mode, assigning, clearing, conflicts, pages, and movement while open.
- `hud` covers abilities, relevant pools, the example's element, and notifications.
- `zoom` covers holding, levels, vignette, hidden hand, mouse speed, and the radial switch. Several zooms on one key act as one switch.

## How to get to it (user POV)

- Players hold `R`, point at an ability and release, or press a key over it to set its hotkey.
- Operators run `/anatomica ability bind ctrl+e "<ref>" <ability>` and `/anatomica data dump view|hud`.
- Datapack authors use `fov`, `zoom` and `hud`; mod authors use `RegisterHudElementsEvent`, `AnatomicaApi.notifications()` and `RuntimeService.setHotkey` (see `docs/guides/`).

## Driving it with smoke_rcon.py & Gradle

Preconditions:

- `$RUN_ID` and `$VERIFY_DIR` are exported outside the repository (`mkdir -p "$VERIFY_DIR"`).
- Smoke server started cleanly via `smoke_rcon.py --state-dir "$VERIFY_DIR" start`, and `doctor` exited `0`.

- **Dump the tuning.** Run `anatomica data dump view` and `anatomica data dump hud` through `smoke_rcon.py cmd --evidence "$VERIFY_DIR/hud-radial-zoom.log"`. Expect `View: ViewConfig[fovMin=0.1, fovMax=1.5, zoomTransitionTicks=4, vignetteCoverage=0.35, vignetteAlpha=0.85]` and `HUD: HudConfig[visibleWhen=Optional.empty, notificationTicks=60, maxNotifications=4]`.
- **Negative path: broken blocks are skipped.** Run:
  ```bash
  R=.agents/skills/verify-anatomica/scripts/smoke_rcon.py
  D=neoforge/run-smoke/world/datapacks/verify_broken_m9b
  I=$D/data/verify/anatomica/implant
  mkdir -p "$I"
  B='"kind":"extension","slot_categories":["anatomica_example:torso_mount"]'
  printf '%s' '{"pack":{"pack_format":48,"description":"verify"}}' > "$D/pack.mcmeta"
  printf '%s' "{$B,\"effects\":{\"z\":{\"type\":\"anatomica:zoom\",\"levels\":[2]}}}" > "$I/bad_level.json"
  printf '%s' "{$B,\"effects\":{\"f\":{\"type\":\"anatomica:fov\",\"multiplier\":1.1,\"requirements\":{\"predicates\":\"a:b\"}}}}" > "$I/bad_requirements.json"
  printf '%s' "{$B,\"hud\":{\"h\":{\"type\":\"toggle\",\"ability\":\"nope\"}}}" > "$I/bad_hud.json"
  python3 -I $R --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/hud-radial-zoom.log" reload
  sleep 5
  grep "verify:\|Loaded Anatomica data:" neoforge/run-smoke/logs/latest.log | tail -4 | tee -a "$VERIFY_DIR/hud-radial-zoom.log"
  rm -rf "$D" && python3 -I $R --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/hud-radial-zoom.log" reload
  ```
  Expect:
  - `Skipping implant 'verify:bad_level'` at `effects.z.levels[0]`: `Expected a FOV factor in (0, 1]`
  - `Skipping implant 'verify:bad_requirements'` at `effects.f.requirements`: `fov, zoom and cover_sight run on the client and take no requirements`
  - `Skipping implant 'verify:bad_hud'` at `hud.h.ability`: `Expected the effect key of a toggle ability of this implant`
  - The `Loaded Anatomica data:` line still reports `17 implants`.
- **In-engine GameTests.** Stop the server, then run `set -o pipefail; ./gradlew :neoforge:runGameTestServer --console=plain 2>&1 | tee -a "$VERIFY_DIR/hud-radial-zoom.log"`. Expect `All 154 required tests passed :)` and exit code `0`. The M9b tests live in `M9bGameTests`.
- **Pure Java.** `./gradlew :core:test --console=plain` covers `HotkeyTest`, `HotkeyMatcherTest`, `HotkeyPolicyTest`, `RadialLayoutTest`, `ZoomMathTest`, `ViewPlanTest`, `HudLayoutTest`, `HudRowsTest`, `NotificationQueueTest` and `InactiveDiffTest`.
- **Client on an invisible display (Linux with `mutter` and `Xwayland`; otherwise `blocked`).** The checklist is in `docs/spikes/spike-19-radial-hotkeys-zoom.md`.
  1. In the background: `dbus-run-session -- sh -c 'mutter --headless --wayland --no-x11 --virtual-monitor 1280x720 --wayland-display wl-anat & echo $! > "$VERIFY_DIR/mutter.pid"; sleep 3; echo $$ > "$VERIFY_DIR/xwayland.pid"; WAYLAND_DISPLAY=wl-anat exec Xwayland :77 -geometry 1280x720 -ac'`.
  2. Give the client its own game directory, so `neoforge/run` stays untouched. Write `$VERIFY_DIR/client.init.gradle`:
     ```groovy
     allprojects { p -> if (p.path == ':neoforge') p.afterEvaluate { p.neoForge.runs.named('client') {
         gameDirectory = new File(System.getenv('VERIFY_DIR'), 'client')
         programArguments.addAll('--quickPlayMultiplayer', '127.0.0.1:25567', '--width', '1280', '--height', '720', '--username', 'Tester')
     } } }
     ```
     Put `onboardAccessibility:false`, `pauseOnLostFocus:false`, `skipMultiplayerWarning:true`, `tutorialStep:none`, `enableVsync:false`, `rawMouseInput:false`, `guiScale:2` and `soundCategory_master:0.0` in `$VERIFY_DIR/client/options.txt`, one per line.
  3. Start the client in the background: `env -u WAYLAND_DISPLAY DISPLAY=:77 ./gradlew -I "$VERIFY_DIR/client.init.gradle" :neoforge:runClient --console=plain > "$VERIFY_DIR/client.log" 2>&1`. It is ready when `grep "Tester joined the game" neoforge/run-smoke/logs/latest.log` finds a line (about a minute).
  4. Define the two helpers in every shell you use, then prepare the player. Both bindings must report `-> OK`.
     ```bash
     rc() { python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/hud-radial-zoom.log" "$1"; }
     ci() { python3 -I .agents/skills/verify-anatomica/scripts/client_input.py --display :77 --game-dir "$VERIFY_DIR/client" --out "$VERIFY_DIR" focus "$@"; }
     rc 'gamemode survival Tester'
     rc 'execute as Tester run anatomica install anatomica_example:binocular_eyes "anatomica:left_eye"'
     rc 'execute as Tester run anatomica install anatomica_example:cyber_arm "anatomica:right_arm"'
     rc 'execute as Tester run anatomica ability bind g "anatomica_example:cyber_arm" anatomica_example:overdrive'
     rc 'execute as Tester run anatomica ability bind v "anatomica_example:binocular_eyes" anatomica_example:zoom'
     ```
  5. **Hotkey, menu and held zoom.** Run:
     ```bash
     ci sleep:.5 key:g sleep:.3 shot:hotkey; rc 'data get entity Tester active_effects'
     ci down:r sleep:.4 abs:640,500 sleep:.3 shot:menu abs:640,360 sleep:.2 up:r sleep:.3 down:v sleep:.6 shot:zoom click:4 sleep:.5 shot:zoom_level up:v sleep:.5 shot:zoom_end
     ```
     Expect:
     - `hotkey.png`: the HUD row `[G] Overdrive` counts down from 10 s with a bar, and `active_effects` holds `minecraft:strength`.
     - `menu.png`: two entries with the keys `V` and `G`. The lower one is highlighted with a cooldown ring. The text in the middle names `Overdrive`, `Cyber Arm` and `Right Arm`. No crosshair.
     - `zoom.png`: `[V] Zoom ON`, a narrower view, a dark vignette and no hand. `zoom_level.png` is closer still, and the hotbar slot is unchanged.
     - `zoom_end.png`: `Zoom OFF`, normal view, hand visible.
  6. **Assigning in the menu.** Run `ci sleep:.3 down:r sleep:.4 abs:640,500 sleep:.3 key:e sleep:.3 shot:taken down:Control_L key:e up:Control_L sleep:.4 shot:assigned abs:640,360 sleep:.2 up:r`, then `rc 'anatomica inspect Tester'`. Expect `taken.png` to refuse `E` with a red line about the inventory key, `assigned.png` to show the new combination, and the `Hotkeys:` line to contain `ctrl+e=anatomica_example:overdrive`.
  7. **Edge path: a disabled implant.** Run `rc 'anatomica disable "anatomica_example:cyber_arm" 400 Tester'`, then `ci sleep:.3 shot:inactive`. Expect a red `inactive` after `Overdrive` in the HUD and the notification `Cyber Arm stopped working (disabled)`.
     Then wait for the implant, bind the example's own key with `key_key.anatomica_example.overdrive:key.keyboard.j` in `options.txt` before the client starts, and run `ci down:j sleep:.5`, `rc 'data get entity Tester active_effects'`, `ci up:j sleep:.2` and the query again. Expect `minecraft:strength` alone while `J` is down and `minecraft:glowing` (1 s) right after it goes up.
  8. **Edge path: two toggle zooms on one key.** They act as one switch: a press turns one on, the next turns it off. The example's zoom is a held one, so a temporary datapack makes it a toggle.
     ```bash
     D=neoforge/run-smoke/world/datapacks/verify_toggle_zoom
     I=data/anatomica_example/anatomica/implant
     mkdir -p "$D/$I"
     printf '%s' '{"pack":{"pack_format":48,"description":"verify"}}' > "$D/pack.mcmeta"
     sed 's/"type": "anatomica:zoom",/&"activation": "toggle",/' "example/src/main/resources/$I/binocular_eyes.json" > "$D/$I/binocular_eyes.json"
     grep -c '"activation": "toggle"' "$D/$I/binocular_eyes.json"
     rc reload; sleep 5
     rc 'execute as Tester run anatomica reset'
     rc 'execute as Tester run anatomica install anatomica_example:binocular_eyes "anatomica:left_eye"'
     rc 'execute as Tester run anatomica install anatomica_example:binocular_eyes "anatomica:right_eye"'
     for id in $(rc 'anatomica inspect Tester' | grep '^Installed' | grep -oE '[0-9a-f]{8}-[0-9a-f-]{27}'); do
       rc "execute as Tester run anatomica ability bind g $id anatomica_example:zoom"
     done
     ci sleep:.5 shot:two_a key:g sleep:.6 shot:two_b key:g sleep:.6 shot:two_c key:g sleep:.6 shot:two_d key:g
     rm -rf "$D" && rc reload
     ```
     Expect `1` from `grep`, two `-> OK` lines, and two `[G] Zoom` rows in the HUD: both `OFF` in `two_a.png`, exactly one `ON` in `two_b.png`, both `OFF` in `two_c.png`, exactly one `ON` in `two_d.png`.
  9. Stop only what you started, then check that nothing is left:
     ```bash
     for p in $(pgrep -u "$USER" java); do [ "$(readlink /proc/$p/cwd)" = "$(realpath "$VERIFY_DIR/client")" ] && kill "$p"; done
     python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" stop
     kill $(cat "$VERIFY_DIR/xwayland.pid" "$VERIFY_DIR/mutter.pid"); sleep 3
     ps -p "$(cat "$VERIFY_DIR/xwayland.pid"),$(cat "$VERIFY_DIR/mutter.pid")" -o pid,args; ls "$VERIFY_DIR"/*.png
     ```
     `ps` must print only its header. Gradle then reports `exit value 143` for the client. That is this stop, not a crash.
- **Playtest scenarios.** From the repository root, run `python3 -I $HOME/.claude/skills/playtest/scripts/playtest.py run hud-radial-zoom`. They cover hotkeys with modifiers, the menu in `TOGGLE` mode with pages, HUD anchor, `notify_inactive` and `enabled`, and an eye that narrows the view. Look at every picture.

## Gotchas

- `<ref>` and part arguments contain `:` and need quotes: `"anatomica_example:cyber_arm"`.
- `execute as ... run` swallows command errors. No output means the command failed; run `help` or check the quotes.
- The server listens on `127.0.0.1` only. `localhost` may resolve to IPv6 and is then refused.
- Screenshots of the X window lag behind by seconds. Use the game's own F2 (`shot:`).
- Without `guiScale:2` a fresh profile uses scale 3, where a toast covers the upper menu entry.
- Run one client and one display at a time, each run with a new `$VERIFY_DIR`. A second start overwrites the PID files, and both clients then share display and player.
- Effects with short durations (`overdrive` gives 5 s of Strength) are gone after a few RCON calls. Query right after the key press.
- Esc in the menu closes the menu. Esc without it opens the pause menu, and later input goes there.
- Singleplayer-only behavior (Esc must not pause the sounds) is not covered by a multiplayer client.
- Client settings can change while the game runs: `settings()` in `scenarios/_pack.py` edits `config/anatomica-client.toml` and puts it back.
