# Visible implants

Verify that implants with a `visual` block (64×64 skin-format replacement texture, JSON cuboids) are the only implants other players learn about, that the appearance carries them with their host part and disabled flag, that the client draws foreign-skin and replacement limbs, cuboids and mod `BodyPartRenderLayer`s on players (third and first person) and corpses, and that arm/leg body part items render as a 3D limb with the origin skin.

## Sub-features

- `centered-cuboids`: `"center": true` (example `arm_blade`) puts a box on the middle of the arm, slim or wide; `LimbCenterTest` checks the numbers.
- `visual-datapack-load` parses `visual` (`texture`, `arm_model` wearer|slim|wide, `outer_layer`, ID-keyed `cuboids`) and body part `render_bone`; invalid cuboids or a skin texture on an extension or non-limb replacement are skipped with an error naming file and field; `implant_patches/` can add or remove cuboids by ID.
- `appearance-privacy` lists only active implants with a `visual` block (`BodyView.visibleImplants()`, wire `BodyAppearance.visibleImplants`), resolves the host part through implant-provided slots, and resyncs trackers when such an implant is disabled.
- `limb-rendering` draws natural limbs with a player origin in that player's skin (slim/wide from the resolved donor skin, config `render_foreign_skins`) and replacements with `visual.texture`; mob origins use the wearer's skin.
- `attachments` draw JSON cuboids on the host part's bone (config `render_attachments`), then mod layers registered via `RegisterBodyPartLayersEvent` (`forPart`, `forImplant`) — also in first person and on corpses. A cuboid with `"mirror": true` is reflected on the left side, which is the side of the host part or the `side` of its slot.
- `body-part-items` render arms and legs as 3D limbs with the origin skin; organs keep the flat placeholder.
- `commands`: `inspect` shows a "Visible Implants" line; `data dump implant` shows the merged `visual` block.

## How to get to it (user POV)

- Datapack authors add a `visual` object to `data/<ns>/anatomica/implant/*.json` and, for new body parts, `render_bone` in body patches.
- Mod authors subscribe to `RegisterBodyPartLayersEvent` (mod bus, client only) and read `BodyPartRenderContext`; `:example`'s `ExampleClient` draws the arm blade, retracted while disabled.
- Players see transplanted limbs in the donor's skin, the example cyber arm as a glowing core between steel rings, and the blade housing; removed limbs show up as 3D items.
- Client config `anatomica-client.toml` `[rendering]` toggles foreign skins and cuboids.

## Driving it with smoke_rcon.py & Gradle

Preconditions:

- `$RUN_ID` and `$VERIFY_DIR` are exported outside the repository (`mkdir -p "$VERIFY_DIR"`).
- Smoke server started cleanly via `smoke_rcon.py --state-dir "$VERIFY_DIR" start`, and `doctor` exited `0`.

Shorthand below: `R='python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/visible-implants.log"'`.

- **Dumps.** The dump is multi-line JSON; count matches with `grep -c`:
  - `$R 'anatomica data dump implant anatomica_example:arm_blade' | grep -c '"housing"'` → `1` (and `"visual"` → `1`).
  - `$R 'anatomica data dump implant anatomica_example:cyber_arm' | grep -c 'anatomica_example:textures/entity/cyber_arm.png'` → at least `1`.
  - Negative: `$R 'anatomica data dump implant anatomica_example:battery' | grep -c '"visual"'` → `0` (no visual block, so it stays private).
- **Negative path — broken cuboid is skipped.** Write `neoforge/run-smoke/world/datapacks/verify_broken_visual/` with `pack.mcmeta` (`pack_format` 48) and `data/verify/anatomica/implant/flat.json` = `{"kind":"extension","visual":{"cuboids":{"c":{"from":[0,0,0],"size":[1,0,1],"texture":"anatomica:textures/entity/placeholder_attachment.png","texture_size":[16,16]}}}}`, run `reload`, wait 4 s, then `grep "verify:flat\|Loaded Anatomica data:" neoforge/run-smoke/logs/latest.log | tail -2`. Expect `Skipping implant 'verify:flat'` at field `visual.cuboids.c.size` and `17 implants` still loaded. Remove the pack and `reload`.
- **In-engine GameTests.** Stop the server, then `./gradlew :neoforge:runGameTestServer --console=plain 2>&1 | tee -a "$VERIFY_DIR/visible-implants.log"`. Expect `All 160 required tests passed :)`, including `example_m5_onlyimplantswithavisualblockarevisible` and `example_m5_corpseshowsthevisibleimplantsitkeeps`.
- **Pure Java.** `./gradlew :core:test :neoforge:test --console=plain` (`ImplantJsonLoaderTest` visual tests, `CuboidSpecTest`, `BodySchemaJsonLoaderTest` render bones, `BodyEvaluatorImplantTest.appearanceListsOnlyActiveVisualImplantsOnTheirHostPart`, `BodyRuntimeTest.commitRuntimeSyncsTrackersWhenAVisibleImplantIsDisabled`, `BodyStreamCodecsVisualTest`, `ClientDataPackTest`).
- **API boundary.** `./gradlew :api:javadoc :example:compileJava` — `ExampleClient` compiles against `:api` only.
- **Client-only (blocked headless).** Manual `./gradlew :neoforge:runClient` with the example mod, two accounts or a `jeb_`-origin item:
  - Transplant a slim arm from another player onto a wide player → slim arm with the donor's skin and sleeve, third and first person; offline UUID → default skin, no errors.
  - `/anatomica install anatomica_example:cyber_arm "anatomica:right_arm"` → core and rings instead of the arm (no sleeve); `/anatomica install anatomica_example:arm_blade "<cyber arm instance>#forearm"` → housing cuboid follows the swing, blade drawn by the example layer; `/anatomica disable "anatomica_example:arm_blade" 200` → blade retracts, housing stays.
  - Mirroring: patch `anatomica_example:cyber_arm` with `{"visual":{"cuboids":{"peg":{"from":[-5,2,-1],"size":[2,2,2],"texture":"anatomica:textures/entity/placeholder_attachment.png","texture_size":[16,16],"mirror":true}}}}` and install it on both arms → each peg sticks out on the outer side.
  - Die with `keepInventory false` → corpse shows the cyber arm and housing.
  - Remove an arm with a procedure → item shows a 3D arm in the origin skin in GUI, hand and on the ground; organ items (check an eye and a heart: their `render_bone` is the head or body) stay the flat placeholder.
  - Toggle `[rendering] render_foreign_skins` / `render_attachments` off → own skin / no cuboids (mod layers still draw).
- **Playtest scenarios.** From the repository root, run `python3 -I $HOME/.claude/skills/playtest/scripts/playtest.py run visible-implants`. They cover foreign arms, `render_foreign_skins`, `render_attachments`, armor sleeves and mirrored boxes. Look at every picture.

## Gotchas

- Use `grep -c` for counts: `rg -c` prints nothing (not `0`) when nothing matches.
- Cuboids are authored in the host bone's local pixels. Only those with `"mirror": true` are mirrored on left-side hosts; the example housing is symmetric around x = 0 and needs none.
- An implant without a `visual` block is in no appearance at all, not even the local player's own, so a `forImplant` layer for it never runs. Give it `"visual": {}` to make it visible to layers without drawing anything.
