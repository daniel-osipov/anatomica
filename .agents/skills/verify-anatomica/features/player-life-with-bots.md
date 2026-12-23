# A player's life with simulated players

Verify on a real dedicated server what RCON alone cannot reach: simulated players join, change their bodies with their own permissions, fight, walk, relog, die, leave a corpse and respawn, and everything survives a server restart. The players come from [Saddle](https://github.com/LuckJMG/saddle) 1.0.0, a test mod that `bot_journey.py` downloads and checks against a pinned SHA-256. It is never part of the build.

## Sub-features

- `permissions`: a player without operator rights cannot run `/anatomica set`.
- `install-and-set`: a player installs `cyber_arm` and removes an eye; `permanent` on the heart is refused with its reason in the chat.
- `ability-cooldown`: `overdrive` gives Strength, and its cooldown still runs after a relog.
- `relog-persistence`: parts and implant instance are the same after leaving and joining.
- `combat-and-legless`: a player hits another one; without legs a player walks less far and has lower eyes.
- `missing-parts`: eating with and without digestion (`on_eat`, effects without nutrition), and armless players: gates open, mining is slower, a sword hit becomes a headbutt, items cannot be used. Boots do not stay on without legs.
- `death-corpse-respawn`: a missing heart kills after its grace time, the corpse holds the implant instance, and the respawned body is natural.
- `restart-persistence`: a legless body and the corpse survive a server restart.
- `looks`: a real client sees foreign arms, skinless players, a skinless spectator and the hologram sleeve on simulated players.

## How to get to it (user POV)

- Operators and players run `/anatomica install|set|marker|ability` in Survival, fight, die, relog and restart the server.

## Driving it with bot_journey.py and bot_view.py

Preconditions:

- `$VERIFY_DIR` is exported outside the repository.
- TCP port `25568` is free. The journey has its own game directory (`$VERIFY_DIR/bot-server`), so `neoforge/run` and `neoforge/run-smoke` stay untouched. Do not run it together with another Gradle run of this repository.
- The first run in a `$VERIFY_DIR` needs network access to GitHub (about 150 KB). Without it, report `blocked`.

Steps:

- **Helpers.** `python3 -I scripts/test_bot_journey.py` ends with `OK`.
- **Journey.** It starts and stops the server twice and takes one to two minutes:
  ```bash
  python3 -I .agents/skills/verify-anatomica/scripts/bot_journey.py --state-dir "$VERIFY_DIR"
  ```
  Expect only `PASS` lines, then `All checks passed`, and exit code `0`. A `FAIL` line is followed by what was seen instead.
- **Negative paths** are part of the journey: the command without permission, `permanent` on a vital part, and the second activation during the cooldown (`ON_COOLDOWN`).
- **Looks (Linux with `mutter`, `dbus-run-session` and `Xwayland`; otherwise `blocked`).** Run it after the journey, not at the same time. It starts a server and a real client on an invisible display and takes about a minute:
  ```bash
  python3 -I .agents/skills/verify-anatomica/scripts/bot_view.py --state-dir "$VERIFY_DIR"
  ```
  Expect `All checks passed` and exit code `0`. This proves the setup and clean logs, not the looks. **Open every picture** in `$VERIFY_DIR`. `Slim` (blond, slim arms) stands on the left, `Wide` (purple hair, wide arms) on the right, and their left arms are on the right side of each body:
  - `natural.png`: two plain players.
  - `foreign_arms.png`: the left arms are swapped. `Slim` has a wide arm with a light sleeve, `Wide` a slim arm with a dark one.
  - `skinless_foreign_arms.png`: both are muscle all over, the foreign arms too. The arms have the width of the body they are on.
  - `spectators.png`: two translucent heads. `Wide` has no skin, but the head shows as in Vanilla.
  - `sleeve_off.png`, `sleeve_on.png`, `sleeve_off_again.png`: the left arm of `Wide` is gray metal, then natural, then gray again. The small arm in the right hand of `Wide` is a severed body part item.
  - `housings.png`: a darker box sits around the gray left arm of `Slim`, a skeleton and `Wide`, and sticks out equally far on both sides.
  - `housing_first_person.png`: the gray right arm with the same box around it.
  - `legless.png`, `legless_dying.png`: `Slim` stands without legs, then falls over and lies **on** the ground, not in it. `Wide` stays unchanged.
- **Watching.** Both scripts take `--watch`. A Minecraft window opens on the desktop, you are a spectator named `Viewer` and can fly around, the camera only jumps when the active player is more than 16 blocks away, the boss bar names the step, and the chat shows every result. Each step waits 2.5 seconds. Closing the window does not stop `bot_journey.py`; `bot_view.py` needs its client and fails. Use runs without `--watch` as proof.
- **Evidence.** `$VERIFY_DIR/bot-journey.log` holds every call and reply, `bot-server-1.log` and `bot-server-2.log` the two server runs. `bot_view.py` writes `bot-view.log`, `bot-view-server.log` and `bot-view-client.log`.

## Gotchas

- **Simulated players receive no Anatomica packets.** They negotiate no NeoForge channels, so `AnatomicaNetwork.sendIfSupported` sends nothing. This journey proves nothing about sync, HUD data, notifications or concealment; the GameTests do.
- They send no packets of ours either, so abilities are activated with the command, not with a hotkey.
- `op <name>` before the player's first join resolves to another UUID and gives no rights. Join first.
- Rejection reasons of a procedure go to the player's chat (`player.messages`), not to the command output, which only says `Procedure blocked`.
- Vanilla 1.21.1 can hang in `stop` right after a respawn, so the journey waits 45 ticks first.
- Saddle's client tools cannot press Anatomica's hotkeys: they only set the `KeyMapping`, while hotkeys, radial menu and zoom read the real key. Use `client_input.py`.
- To update Saddle, change `SADDLE_VERSION` and `SADDLE_SHA256` together; the hash is in the release's `SHA256SUMS.txt`.
- No command transplants a part. `bot_view.py` writes the foreign arm into the saved player data while the bot is offline.
- Plain dirt next to grass can turn into grass while a player mines it, and the action fails. Use `coarse_dirt`.
- A bot's default skin, and with it the arm width, follows from its name. Bots have no cape, so capes need a real account.
