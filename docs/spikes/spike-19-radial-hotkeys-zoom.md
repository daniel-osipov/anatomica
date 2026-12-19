# Spike 19: Radial menu, free hotkeys and zoom

**Status:** GO (2026-12-16), with plan A. Confirmed by code reading, GameTests and a scripted client on an invisible display. **The open points of the checklist need a person.**
**Question (Spec 23, 8.3, 8.6):** Can a menu take keys and the mouse without Mixins while the player keeps moving, can any key or mouse button trigger abilities, and can the view zoom smoothly?

## Approach

- **Plan A (chosen):** the menu is a GUI layer without a `Screen`. `MouseHandler.releaseMouse()` frees the cursor; movement keys never notice.
- **Plan B (rejected):** a `Screen` plus polling movement keys in `MovementInputUpdateEvent`. `Minecraft.setScreen` calls `KeyMapping.releaseAll()`, so every movement key, toggle-sneak and toggle-sprint would have to be rebuilt by hand.

## Findings (read from `_refs`)

**Menu without a screen**

1. `MouseHandler.turnPlayer` only runs while the mouse is grabbed, so the camera rests while the menu is open. `continueAttack` also needs a grabbed mouse: mining stops.
2. With no screen open, a mouse press grabs the mouse again. Cancelling `InputEvent.MouseButton.Pre` prevents it, because it fires earlier. Only **presses** may be cancelled: swallowing the release of a button held before opening would leave its `KeyMapping` stuck.
3. **Esc:** `KeyboardHandler.keyPress` calls `Minecraft.pauseGame` first and `InputEvent.Key` afterwards. `ScreenEvent.Opening` for the `PauseScreen` is cancelled, and the menu closes in the key event. In singleplayer `pauseGame` also pauses all sounds, whether or not the screen opened. Closing through `grabMouse()` runs `setScreen(null)`, which resumes them.
4. **Focus loss** opens the same `PauseScreen`, but `Minecraft.isWindowActive()` is false then, so it is let through and the menu closes. GLFW also sends key releases on focus loss; a release without window focus must not activate the hovered entry.
5. Any other screen (chat, inventory, death) closes the menu and stays open.

**Hotkeys**

6. `InputEvent.Key` cannot be cancelled and fires **after** `KeyMapping.click`. Clicks are handled in the next tick, so a hotkey such as Ctrl+E removes the collected clicks with `consumeClick()` and releases the mapping.
7. `KeyMapping.click` also counts key **repeats**. Clicks have to be removed until the key is released, or holding Ctrl+E opens the inventory after all. For the same reason the menu key in `TOGGLE` mode only reacts to a new press.
8. Mouse buttons are cancelled in `MouseButton.Pre`, so Vanilla never sees them.
9. `InputEvent.Key` also fires with a screen open if the screen did not use the key. Hotkeys therefore check `Minecraft.screen == null` and ignore F3 combinations.
10. Esc, F1, F3 and F4 are hard-coded in `KeyboardHandler` and are no key mappings. They need their own entry in the conflict check. F2 and F11 return before the event and can never be hotkeys.
11. `InputConstants` is a client class. The server (command, storage) needs its own key names: `core/ability/Hotkey`.

**Zoom**

12. `GameRenderer.getFov` runs twice per frame. The call for the hand has `usedConfiguredFov() == false` and must not be scaled.
13. `MouseHandler.turnPlayer` turns by `(s * 0.6 + 0.2)^3 * 8`. Scaling the raw sensitivity `s` is not proportional; `ZoomMath.sensitivity` inverts the curve.
14. `ComputeFovModifierEvent.getNewFovModifier()` already contains the FOV Effects slider. The multiplier of a `fov` block is blended with the same slider before it is multiplied in. `GameRenderer` limits the result to `[0.1, 1.5]`.
15. Releasing a held zoom key is not reported while a screen uses the event. A held zoom polls the physical key each tick and also ends when a screen opens.

## Decisions

- Left and right mouse button are not assignable in the menu: left activates, right clears. The server rejects them in packets too; the command can still assign them.
- A modifier on its own is no hotkey, because it is always the first half of a combination.

## Automated evidence

`HotkeyTest`, `HotkeyMatcherTest`, `HotkeyPolicyTest`, `RadialLayoutTest`, `ZoomMathTest`, `ViewPlanTest`, `HudLayoutTest`, `HudRowsTest`, `NotificationQueueTest`, `InactiveDiffTest` and `M9bGameTests`. No GameTest has a client, so capture, drawing and the camera are only covered by the checklist.

The ticked points were checked with a real client on a dedicated server, driven by synthetic key and mouse input (recipe in `.agents/skills/verify-anatomica/features/hud-radial-zoom.md`). That run also showed two flaws, both fixed: the crosshair lay on the menu text, and a notification stretched the HUD bars. A mouse move of 300 px turned the player by 45° normally and by 4.5° at zoom level 0.1.

## Manual checklist

Setup in Survival: `/anatomica install anatomica_example:cyber_arm "anatomica:left_arm"`, `/anatomica install anatomica_example:binocular_eyes "anatomica:left_eye"`, `/anatomica install anatomica_example:battery`. `/anatomica reset` starts over.

Done by the scripted client:

- [x] Hold R: the menu opens, the cursor is free, and walking and jumping keep working.
- [x] Release R over an entry: it activates. Esc closes without activating and without a pause menu.
- [x] `[radial] mode = TOGGLE`: R opens and closes, a left click activates. Holding R does not flicker.
- [x] The window loses the focus with the menu open: nothing activates, and the game is usable afterwards.
- [x] Hover + G assigns G; hover + E shows the conflict and does not open the inventory; W only walks.
- [x] Ctrl+E as a hotkey: fires, and the inventory stays closed while the keys are held.
- [x] A side mouse button can be assigned. A hotkey while typing in chat does nothing.
- [x] One key on two abilities triggers both.
- [x] More entries than fit on a page: the wheel turns pages, and the hotbar does not move.
- [x] Zoom: hand hidden, vignette, wheel changes the level, the mouse slows down, and the wheel moves the hotbar again after zooming.
- [x] A held zoom ends on key release and when the inventory opens. From the menu it switches on and off.
- [x] HUD: the energy bar shows with a battery installed and is gone after a reset; the element of the example mod stacks below it; F1 hides everything.
- [x] `/anatomica disable` on an implant shows a message, and again when it is back. No message on login or respawn.

Done by a person:

- [x] Sneaking and sprinting while the menu is open.
- [x] Singleplayer: Esc in the menu does not stop the sounds.
- [x] A real Alt+Tab with the menu open.
- [x] A hotkey on a side mouse button triggers its ability.
- [x] Look and feel: the zoom transition, the strength of the vignette (`model/view.json`), the zoom sounds, and text on bright ground.
