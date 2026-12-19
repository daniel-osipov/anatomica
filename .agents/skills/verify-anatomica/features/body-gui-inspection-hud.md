# Body GUI, inspection sessions, and HUD

Verify the M6 client surfaces of SPEC §13 and §14.4. Server code opens an inspection
(`AnatomicaApi.inspection().open(viewer, target)`), which streams the target's full body and validation messages to
that one viewer. The client `BodyWidget` shows a player or corpse on a rotatable model with picking (eyes and ears via
`gui_marker`), a part list and a detail panel. The owner's HUD shows bound ability cooldowns and pool resource bars.
The session logic and the payload are covered by GameTests. The widget and the HUD are client-only and need a manual
client run.

## Sub-features

- `session-privacy`: an open inspection sends the full `BodyState` only to its viewer, for a player or a corpse. A
  bystander never receives it.
- `session-lifecycle`: a body sync resyncs the session. `StopTracking`, viewer logout or respawn, `close()` and the
  client `Release` end it. The viewer gets an empty state, except after its own release.
- `session-rejects`: self, non-body entities and targets the viewer does not track as an entity (a visible chunk is
  not enough, e.g. a spectator) are rejected with `IllegalArgumentException`.
- `validation-messages`: `showValidation` sends messages, which survive resyncs and stop after close. The
  `SyncInspected` codec round-trips state and messages.
- `widget-picking`: every bone part plus the four markers are pickable from any rotation and GUI scale. Markers can't
  be picked through the back of the head. A missing limb is a gray ghost that is still pickable.
- `widget-selection`: selection happens on release unless dragged. Clicking a selected part deselects it; a plain
  click replaces the selection; Shift adds in `MULTIPLE`; a click on empty space clears. List rows behave like model
  clicks.
- `widget-panel`: kind, state, origin, slots (category, occupant), functions (+/-), disabled implants, and validation
  messages per part and body-wide. Inner organs are listed under the selected head or torso.
- `hud`: ability rows `[key] name` with a cooldown bar or `off`, and pool bars. Hidden with F1, for spectators, when
  `[hud] enabled = false`, or when empty. `anchor` and `offset_x/y` move it. A box that would overlap the hotbar
  column, or the status bars above it, moves up above them.

## How to get to it (user POV)

- A player with `anatomica_example:inspector` right-clicks another player or a corpse. The server opens the inspection
  and validates "remove right arm", and the client opens `ExampleInspectScreen`.
- A mod author calls `AnatomicaApi.inspection().open(...)` server-side and `BodyWidget.create(...)` in a screen.
- The HUD appears for any player with a bound ability or a pool resource. With the example mod loaded every player has
  the `energy` pool (`base_max` 20), so a fresh Survival player sees `energy 20/20`; a battery raises it to 50.

## Driving it with GameTests and a manual client

Preconditions:

- `$RUN_ID` and `$VERIFY_DIR` are exported. Start the smoke server only for the item step, and stop it before running GameTests.
- For the client journey: a desktop session, and `./gradlew :neoforge:runClient` with the example mod loaded (two
  clients via a LAN world, or one client plus a corpse).

Automated:

- **Smoke server (item registration).** With a started smoke server, run
  `smoke_rcon.py --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/body-gui.log" 'give @a anatomica_example:inspector'`.
  Expect `No player was found`: the item ID parsed, so the inspector is registered. Negative path:
  `give @a anatomica_example:no_such_item` must answer `Unknown item 'anatomica_example:no_such_item'`. Stop the server
  before the GameTests.
- **Core logic.** Run `./gradlew :core:test --tests '*picking*' --tests '*HudPlacement*' --console=plain 2>&1 | tee -a "$VERIFY_DIR/body-gui.log"`.
  `BodyPickerTest`, `PickablePartsTest` (including `innerOwner`), `PartSelectionTest` and `HudPlacementTest` must
  pass. `HudPlacementTest` covers corner offsets, clamping, and the hotbar keep-out (negative path: a box beside the
  hotbar must not move).
- **Sessions.** Run `./gradlew :neoforge:runGameTestServer --console=plain 2>&1 | tee -a "$VERIFY_DIR/body-gui.log"`.
  Expect `All 140 required tests passed :)`. Passing tests are not logged by name, so also run
  `grep -c '@GameTest(' neoforge/src/main/java/io/github/danielosipov/anatomica/internal/gametest/InspectionGameTests.java | tee -a "$VERIFY_DIR/body-gui.log"`
  (prints `7`; they are part of the total). A failing test is logged by name. The seven are `m6_opensendsthefullbodytothevieweronlyandresyncs`,
  `m6_corpsescanbeinspected`, `m6_inspectionclosesonstoptrackinglogoutreleaseandclose`,
  `m6_showvalidationsendsmessagesuntilclosed`, `m6_inspectionrequirestrackingandabodytarget` (negative path: the
  production tracking check rejects a mock that never joined), `m6_openrequiresentitytrackingnotjustavisiblechunk`
  (negative path with real level players: a spectator in a chunk the viewer sees is rejected because the viewer does not
  track the entity; a normally tracked player opens) and `m6_syncinspectedpayloadroundtrips`.

Manual client (`blocked` headless; all seven steps passed in the user's playtest on 2026-12-11):

1. `/give @s anatomica_example:inspector`, then right-click a corpse (die once: the example enables corpses) or another player. The
   screen shows `Full body` once the sync arrives.
2. Hover every bone and the four markers from the front, back and sides, at GUI scales 1–5. The red outline matches
   the part under the cursor, and the eyes can't be picked from behind.
3. Click, then click again (deselects). Shift+click several parts, then a plain click on empty space (clears). Drag to
   rotate: the selection stays.
4. Select the torso: the organs appear under it in the list. Select a row: it gets the same outline and panel.
5. With the patient's right arm missing (`/anatomica set right_arm missing <patient>`), the arm is a gray ghost and
   the panel shows the `part_missing` error from the example validation on `Right Arm`.
6. Walk away until the target unloads: the screen falls back to `Outside only`. Close and reopen: no errors in the log.
7. HUD: the example's `Energy` pool shows as a bar. Run `/anatomica install anatomica_example:cyber_arm "anatomica:left_arm"`,
   hold `R`, hover `Overdrive` and press `G`. The row shows `[G] Overdrive`, and after the key is pressed a cooldown
   bar with seconds. F1 hides the HUD. Set `[hud] anchor` to `BOTTOM_RIGHT` in the config screen at a GUI scale where the
   box reaches the hotbar column: it sits above the hotbar (and the hearts and food in Survival), never on it.

## Gotchas

- **Mock players track nobody.** GameTests use their own `InspectionServiceImpl` with an always-true tracking seam.
  Only the negative test uses the production check.
- **The client never asks for a body.** There is no C→S open request; only `Release`. A screen that closes before
  the first sync still sends `Release`, and the server ignores it if no session exists.
- **Corpses stand up inside the widget.** `CorpseRenderer` draws the upright pose while `PickCapture` captures that
  corpse, so rotation and picking match the players.
- **Identity GUI pose.** The widget assumes the screen draws it without its own pose transform, as vanilla screens
  do. Captured boxes are in GUI coordinates.
- **Pause screens stop syncing** in singleplayer, so the example screen is not a pause screen.
- **GameTest logs name only failures.** The run log shows batch sizes (`defaultBatch:0`, `defaultBatch:1`, ...) and the total, never a passing test's name. Prove coverage with the total plus the `@GameTest(` count in the source, not by grepping the log for names.
- **A visible chunk is not entity tracking.** `open` checks `ChunkMap.getPlayersWatching(target)`. The earlier chunk
  check let a viewer inspect a spectator, or a corpse beyond its tracking range, and the session never closed.
- **Real tracking in GameTests needs a fake client.** Players added with `level.addNewPlayer` only count as seeing a
  chunk once it is sent. A mock connection is never ticked and never acknowledges batches. Each tick, the test calls
  `chunkSender.sendNextChunks(p)` and `onChunkBatchReceivedByClient(PlayerChunkSender.MAX_CHUNKS_PER_TICK)`. Pairing
  only refreshes when an entity changes section, so the test moves the targets 16 blocks. Remove the players in a
  `finally` block, or they leak into other tests.
- **Pools come from a server snapshot.** The HUD reads `BodyView.resources()` on the client. Resource definitions are
  server-only, so the owner body sync (since protocol `4`; `6` since M8) carries `OwnerResources` (pool current/max/rate, allocations) and
  the client advances pools from it. `m61_ownerclientviewshowspools` runs the real wire codecs, so it also covers a
  dedicated server, where singleplayer's in-memory connection would hide a missing field. If no bar appears in a
  manual run, check that test first.
- **Only keybind abilities appear in the HUD.** The battery's `discharge` uses `double_sneak` and cannot be bound.
  Use the cyber arm's `overdrive` (`input: keybind`) for the HUD row.
- **The hotbar keep-out comes from NeoForge `Gui.leftHeight`/`rightHeight`.** These are reset to 39 each frame and
  grow as health, armor, food and air render. The HUD layer is registered above `EFFECTS`, so they are final when it
  reads them. Moving the layer below the status layers would let the HUD overlap the bars again.
