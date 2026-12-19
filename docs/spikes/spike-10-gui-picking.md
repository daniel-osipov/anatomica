# Spike 10 — GUI Component: Ray-Picking on the 3D Model

**Status:** **GO (Verified in a manual client run, 2026-12-10).** Clicking on the rotated 3D player model selects the correct part, including the individual eyes and ears. A part list is not needed as a fallback. It stays useful for internal organs and for accessibility.
**Implementation:** `spikes/.../Spike10PickingClient.java`. Press **K** in `:spikes:runClient` to open the test screen.

## Approach
1. The screen draws the target with `InventoryScreen.renderEntityInInventory(...)`, using its own yaw and pitch (drag), scale (mouse wheel), and a lying pose (`L`, pitch 90°).
2. A `RenderLayer` added to both player renderers records, while the screen is drawing, every base bone's cubes through `ModelPart.visit(PoseStack, Visitor)`. It stores each cube's matrix in GUI pixels (`pose · scale(1/16)`) and its box from the public `Cube.minX..maxZ` fields. The boxes are the real posed model (animation, slim arms, scale), with no hard-coded part sizes. Hidden bones (`visible == false`, e.g. a missing arm) are skipped.
3. The GUI projection is orthographic, so the mouse is the line `(x, y, z)` for any `z`. Each box is hit-tested in its own local space (inverse matrix, slab test). The line parameter equals the GUI z, so the visible face is the box's exit `t`. Higher GUI z is nearer the viewer (ortho near 1000 / far 21000, GUI tooltips at z 400), so the hit with the highest z wins.
4. **Eye and ear markers** are extra boxes in the head bone's pixel space (eyes 2×1 px on the eye row, 0.5 px in front of the face; ears 0.75 px outside the sides). A marker wins only where its surface is **at or in front of** the bone surface that would otherwise win (0.01 GUI px tolerance).

## Key Findings (NeoForge 1.21.1)
1. **The vanilla model API is enough.** `ModelPart.visit` and the public `Cube` bounds give exact posed boxes. No access transformer and no copy of the renderer's transforms are needed: recording inside a render layer gets the renderer's own matrices for free.
2. **Picking matches what is drawn** for the head, torso, both arms and both legs, from front, back and side, at different zoom levels and in the lying (corpse) pose. Left/right follow the model: facing the model, `left_arm` is on the viewer's right. In the user's run at GUI scales 1–5, the label matched the part under the cursor, edges included, and the part in front won where parts overlap.
3. **Markers need the depth rule, not just "markers beat the head".** The first version let a marker win whenever the head was the front-most bone, which made the eyes selectable **through the back of the head**. Comparing surfaces fixes this. Ears stay selectable from behind, because they stick out past the head and are actually visible there.
4. **Marker placement must be exact.** The eye boxes first sat one row too high (`y -5..-4`). The eye row of the 64×64 skin is `y -4..-3` in head pixels, i.e. the 5th row of the 8-pixel face. In production these numbers come from `body/default.json` (`gui_marker`), not code.
5. **Interaction rules found while testing:**
   - **Select on mouse release, and only if the mouse was not dragged.** Selecting on press cleared the selection every time a rotation started on empty space.
   - **Clicking a selected part deselects it**, with or without Shift. A plain click on an unselected part replaces the selection; Shift+click adds it.
   - A plain click on empty space clears the selection.
   - Multi-select (e.g. both eyes, or all four markers) worked and felt natural.
6. **Highlighting:** the hovered part gets a red outline and selected parts a green one, both drawn on all 12 box edges. To stay thin at GUI scale 5, the lines are drawn in screen pixels: the pose is scaled by `1/guiScale`, and corners are multiplied by `guiScale`. Markers are shown only when hovered or selected, not all the time.

## Consequences for M6 (`BodyWidget`)
- `:core` `BodyPicker`: pure ray/box math with the depth rule for markers (finding 3), developed TDD. The client side only records the posed boxes through a render layer (finding 1).
- `PartDefinition.guiMarker` in `body/default.json` for the eyes and ears, with the head-bone pixel boxes from finding 4.
- Widget selection model: `SelectionMode.SINGLE` (default) and `MULTIPLE` (Shift+click adds), `selectedParts()` as a set, and the click/toggle/release rules from finding 5. `setHighlightedParts(...)` stays separate from the selection.
- Corpses: the lying pose works. The production widget still has to record boxes from `CorpseRenderer`'s model (M5 shared pipeline), not only from `PlayerRenderer`.
- Internal organs (non-visible `body`-bone parts) cannot be picked on the model. Picking the torso opens their sub-list (M6 plan).

## Verified Checks
- `:spikes:compileJava` clean, and `:spikes:runGameTestServer` 21/21 (no gameplay change).
- Manual `:spikes:runClient` sessions, from the user's playtest feedback and screenshots:
  - **Session 1:** all bones correct, including the lying pose and GUI scales 1–5. The marker issues of findings 3, 4 and 6 were found here.
  - **Session 2:** the marker fixes were confirmed: eye outline on the eye row, head selected from behind.
  - **Session 3:** 25 logged clicks (`[Spike10]` in `spikes/run/logs/latest.log`) covering every bone and all four markers, multi-selections up to `[left_eye, right_eye, left_ear, right_ear]`, and clears.
