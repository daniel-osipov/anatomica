# Changelog

All notable changes to Anatomica. The API is experimental until 1.0 (SPEC 17.5). Four versions are tracked
separately:

| Version | Current |
|---|---|
| Mod / API | `0.3.0` |
| JSON schema (`schema_version`) | `1` |
| Storage format (`BodyState.FORMAT_VERSION`) | `1` |
| Network protocol | `11` (client and server must match) |

## 0.3.0

The API and JSON changes are additive, and worlds load unchanged. The network protocol changed: client and server both need
0.3.0. Mods whose version range ends before 0.3.0 need an update of that range.

### Added
- `ProcedureService.perform(procedure, WarningPolicy)`: validates, starts and completes a procedure in one call and returns a
  `ProcedureOutcome` with a status and a text for the player, instead of throwing. `onSelf(player)` starts the builder for a
  player who operates on themselves.
- `RunningProcedure.complete(WarningPolicy)` stops a procedure that has become fatal since its start, and `revalidate()` shows
  the warnings of now. Plain `complete()` still only stops for errors.
- `ValidationResult.isFatal()`, the constants in `WarningCodes`, and `ProcedureRejectedException.reason()`.
- `BodyPartRenderContext.side()` and `render(model, texture, modelledFor)`: draw a model on the middle of a limb, mirrored on the
  other side.
- `"slot": "self"` for `remove_extension` in the action `anatomica:procedure`: an implant can take itself out of any slot.
- `SlotAddress.part`, `partSlot` and `implantSlot`.
- The client warns about a body part layer whose implant is unknown or has no `visual` block.

### Changed
- The guide says what can still grow after 1.0, and interfaces that only Anatomica implements are marked
  `@ApiStatus.NonExtendable`.

### Fixed
- An implant in a slot of another implant is on the side of that one. It used to have no side, or that of a body slot with the
  same name. This affects mirrored cuboids and `anatomica:cover_sight`.
- Procedures on a fake player no longer throw when the body is synced.
- Toggle abilities stay on after a relog and on a removed implant's item. The saved state was read back as off.
- An implant item with a forged `reached_stage` in `anatomica:implant_state` no longer runs the server out of memory.
- A body too large to sync no longer disconnects its owner at every login. The server logs an error and the client gets an
  empty body.
- A body change made by a listener while another change is applied reaches the owner's client.
- If a `ProcedureItemSink` throws, the other removed items still reach it, and `ProcedureEvent.Complete` and the lifecycle
  hooks run before the exception is passed on.
- A jump off the ground no longer starts `mid_air_jump` abilities; only a jump in the air does.
- F1 hides the darkness of missing or covered eyes and the red vital warning, like the rest of the HUD.
- A dead player who has not respawned yet can no longer be operated on (`patient_unavailable`). The respawned body was already
  decided, so the removed part was a copy.
- Whatever a mod's own effect or condition type throws while it reads JSON, only that implant is skipped and the log names the
  file. Anything but an `IllegalArgumentException` used to abort the whole reload.
- `ValidationResult.lostFunctions()` no longer throws if a listener adds a `function_lost` warning.
- A `ProcedureEvent.Start` listener that throws no longer leaves the body locked for every later procedure.
- `anatomica:procedure` without `allow_fatal` is also refused if it becomes fatal while it starts, and another mod's warning
  that differs at each validation no longer blocks it.

## 0.2.1

Only the example mod changed; the library works like 0.2.0. If you use the example mod, client and server both need 0.2.1 of it.

### Changed
- Example mod: the cyber arm, arm blade and night lens have their own art. The cyber arm and the night lens are items of their own
  (`anatomica_example:cyber_arm`, `anatomica_example:night_lens`).

## 0.2.0

The API and JSON changes are additive, and worlds from 0.1.0 load unchanged. Anatomica 0.1.0 ignores the new JSON fields
without a message, so require 0.2.0 if you use them. The network protocol changed: client and server both need 0.2.0.

### Added
- Implant field `item`: the item an implant is when it did not come from one (mob loot, `createImplant`, the creative tab).
  Variants can have their own.
- `on_death.mob`: a separate route and chance for implants on mobs. Without it, `no_keep_inventory` still applies.
- Cuboid field `mirror`: model a box for the right side and have it mirrored on the left. Slots of a body part can set their
  own `side`.
- Cuboid field `center` and `BodyPartRenderContext.limbCenterX()`: place gear on the middle of an arm, slim or wide.
- `ItemService.places(body, stack)`, `BodyView.isFree(address)`, `ProcedureStep.attach(stack, address)` and
  `detach(address)`: put an item where it fits without telling parts and slots apart.
- `RegisterAbilityKeysEvent`: give an ability a key of your mod's own, which works without assigning a hotkey first.
- `AbilityEvent.Released`, `on_release` actions in `active_ability`, and `AbilityKeys.isHeld` on the client: abilities know
  when their key goes up.
- Effect `anatomica:cover_sight`: darkens half of the owner's screen, or all of it, without a deficit.
  `BodyView.isSightCovered` and `BodyView.isBlind` tell mods about it.
- Implant field `attach_on_use`, and the item tag `anatomica:attach_on_use` for body parts: a right click attaches the item to
  its user. Both are off by default.
- `ValidationResult.lostFunctions()`. The `function_lost` warning behind it is now documented.

### Changed
- Endermen ignore the look of a player who sees nothing, whether the eyes are covered or missing.
- `BodyView.slots()` lists the slots of a part in the order of the body files.
- The guides cover Gradle setup from the GitHub releases, textures that end a limb early, and cuboid coordinates.

## 0.1.0

First release, for Minecraft 1.21.1 and NeoForge 21.1.

### Bodies
- Data-driven body of limbs, organs and skin with 12 functions and 15 deficit rules, readable through `BodyView`.
- Deficits for missing hands, legs, eyes, ears, digestion, lungs, heart and skin. Vital parts come back on respawn.
- Missing limbs are hidden, legless bodies are shorter and hop, and skinless bodies show their muscles.
- Humanoid mobs can have bodies. `mob_loadout` files give them implants and missing parts when they spawn, and their
  implants join the loot.

### Implants
- Replacements and extensions in JSON, with slot categories, tags, variants, patches and item bindings.
- Effects: attributes, mob effects and immunity, event and lifecycle hooks, damage changes before the hit,
  `prevent_death`, concealment, field of view and zoom.
- Actions such as `damage`, `heal`, `impulse`, `run_function` and `procedure`. Most effects accept `requirements` with
  body conditions and vanilla predicates.
- Active and toggle abilities with cooldowns, costs, free hotkeys and a radial menu.
- `allocation` and `pool` resources, power upkeep with priorities, and maturation over time.
- Replacement textures, JSON cuboids and render layers from mods.
- Implants keep their whole item, cooldowns, hotkeys and progress when they are removed.

### Procedures, death and decay
- Instant and durational procedures with validation, warnings, risks, causes and events.
- Corpses, and a `keep`, `drop`, `corpse` or `destroy` route for each implant, optionally with a chance.
- Natural parts are items that decay; mods can slow or stop this.

### Interface
- HUD for cooldowns and resources, notifications, `BodyWidget` for mod screens, and server-controlled inspections.
- `/anatomica` commands to inspect, change and reset bodies and to dump loaded data.

### For authors
- `anatomica-api` jar with sources and Javadoc, an example mod, and guides for datapacks, mods and uninstalling.

### Known limitations
- Mods that replace the player model (Figura, Customizable Player Models, Entity Model Features) may show missing limbs.
- Curios and Accessories slots are not handled.
- Procedures, deficits and abilities do not work on living mobs.
