# Spike 9 — Active Abilities (4 keys + radial menu, C2S activation, Vanilla triggers)

**Status:** **GO (Verified in GameTest; keybinds/radial pending client playtest)**
**Superseded in M9b:** the four slots, the radial `Screen` and `ability_bindings` were replaced by free hotkeys; see [Spike 19](spike-19-radial-hotkeys-zoom.md).
**Implementation:** `spikes/.../Spike9Abilities.java`, `spikes/.../Spike9AbilitiesClient.java`
**GameTests:** `spike9_activationValidationAndRateLimit`, `spike9_vanillaTriggersAndServerDoubleSneak`

## Key Findings (NeoForge 1.21.1)
1. **Keys:**
   - `RegisterKeyMappingsEvent` (mod bus) registers 4 ability keys with `InputConstants.UNKNOWN` (unbound by default) and 1 radial key.
   - `ClientTickEvent.Post` drains them with `consumeClick()`.
   - The client sends a `playToServer` payload, which the server handles inside `enqueueWork`.
2. **Channel requirement:** the payload registrar is not `optional()`, matching the production `AnatomicaNetwork`. Anatomica is required on both sides anyway (items, rendering), so vanilla-client compatibility is not a goal.
3. **Mid-air jump (no mixin):**
   - The client sends on the rising edge of `options.keyJump.isDown()` while `!onGround`, not flying, not in water, not climbing, not riding and not gliding.
   - The server re-checks `onGround()`, `flying`, water and passenger. Grounded jumps are rejected.
4. **Server jump:** `ServerGamePacketListenerImpl.handleMovePlayer` calls `player.jumpFromGround()`, which goes through `CommonHooks.onLivingJump`. So `LivingJumpEvent` fires on the server for players, and the `on_jump` hook stays server-only.
5. **Attack:** `InputEvent.InteractionKeyMappingTriggered#isAttack()` fires for every left click, including air swings, which `AttackEntityEvent` misses. Use it only to trigger abilities. The `on_attack` hook uses server damage events.
6. **Double sneak:** detected **server-side** from `isShiftKeyDown()` rising edges in `PlayerTickEvent.Post`, inside a window of N ticks. The client's `DOUBLE_SNEAK` packet is always rejected, so it cannot be spoofed.
7. **Validation order:** spectator/dead → slot range → rate limit (`min_activation_interval_ticks`; the window is consumed by any packet) → binding → cooldown. Every rejection returns a result enum and logs at debug level; nothing throws.
8. **Radial screen:**
   - Asset-free: `GuiGraphics.fill`, `renderItem` and `drawCenteredString`; selection by mouse angle; `isPauseScreen()` is false.
   - **Hold-to-open** (chosen): `Screen#tick` closes the screen when `InputConstants.isKeyDown(window, radialKey)` turns false.
   - Keys 1–4 while hovering send a bind payload. The server stores the binding and echoes it to the client.

## Production Consequences
- Bindings live server-side on the body (`ability_bindings`). Cooldowns go in the per-instance `ability_cooldowns`, as the user decided.
- `model/abilities.json`: `double_sneak_window_ticks`, `min_activation_interval_ticks`.

## Manual Playtest Checklist (`./gradlew :spikes:runClient`)
- [ ] Controls → "Anatomica Spikes" shows Ability 1–4 unbound and Radial on R.
- [ ] Hold R, hover `glow`, press 1, release: tooltip shows `glow [1]`. Bind Ability 1 to a key; pressing it makes you glow, and pressing it again within 2 s does nothing (cooldown).
- [ ] Jump, then press jump again mid-air: the server log at debug level shows `trigger 0 -> true`.

## Verified Automated Checks
- `:spikes:runGameTestServer` → **All 15 required tests passed**.
