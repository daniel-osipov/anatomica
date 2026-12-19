# Spike 18: Skinless look and concealment

**Status:** GO by code reading and GameTests (2026-12-15). Single-client checklist passed by hand (2026-12-16); the rest checked with simulated players and a real client (2026-12-19), **except a cape.**
**Question (Spec 23, 9.13, 11.6, 11.7):** Can the whole player be drawn with another texture without Mixins, and can the server hide body changes from other players?

## Approach

- **Skinless look:** the same mechanism as replacement limbs (Spike 3, M5). `RenderPlayerEvent.Pre` hides the vanilla bones, and `PartRenderPipeline` draws them again in a render layer with the muscle texture. New: head and torso join the four limbs.
- **Concealment:** the server filters `BodyAppearance` right before it is sent. The unfiltered appearance stays in use on the server (hitbox, locomotion) and for the owner.

## Findings (read from `_refs`)

1. **Other layers do not depend on `visible`.** Armor, cape, elytra, held items and head items read the *pose* of the parent bones (`copyPropertiesTo`, `translateAndRotate`), and `HumanoidArmorLayer` sets the visibility of its own model. Hiding head and torso does not hide them.
2. **Spectators have no layers.** `LivingEntityRenderer.render` skips every layer for a spectator, so a hidden head would never be drawn again. Bones that the pipeline redraws are therefore only hidden when the pipeline will really run: not for spectators, and not for a player who is invisible to the viewer.
3. **Glowing and invisible:** Vanilla then draws only an outline from its own model. Leaving the bones visible (finding 2) keeps that outline. The old code lost it for replacement limbs; this fixes them too.
4. **First person:** `RenderArmEvent` also fires for both hands holding a map, so the existing arm path covers all cases.
5. **Arm width:** one 64×64 texture fits slim and wide models, because the muscle pattern fills the whole image. The outer layer (hat, jacket, sleeves, pants) is not drawn: it shows clothing painted on the skin.
6. **Body widget:** `PickCapture` records hidden bones too, so every part stays clickable.
7. **Concealed legs need their own flag.** `legless` drives the hitbox on every client and must stay true. The model offset must not apply when the legs are shown as natural, otherwise they stand in the ground. `BodyAppearance.lowered` separates the two.
8. **What an observer can still see:** the smaller hitbox, and values Vanilla syncs itself, such as attributes (Spec 21).

## Automated evidence

`M9GameTests` (real packets to a second player), `ConcealmentTest`, `BodyRuntimeTest`, `BodyStreamCodecsVisualTest`. Rendering itself is not covered: no GameTest has a client renderer.

## Manual checklist (two clients)

Setup on the patient: `/anatomica set anatomica:skin missing`, `/anatomica install anatomica_example:cyber_arm "anatomica:left_arm"`, `/anatomica install anatomica_example:holo_sleeve`. Switch `Holo Sleeve` on in the radial menu. Test in Survival, because Creative suspends the damage. `/anatomica reset` starts over.

- [x] Remove the skin: muscle look in third person (F5); armor, elytra, held items and a worn pumpkin still draw correctly.
- [x] First person: both empty hands and a map show muscle arms.
- [x] A cyberarm stays visible on a skinless player.
- [x] Invisible, and invisible + glowing: outline as in Vanilla.
- [x] A skinless player's corpse shows muscle.
- [x] Slim and wide arms, and a foreign arm of the other width: the donor's skin with skin on, muscle without (2026-12-19, `bot_view.py`).
- [x] The head of a skinless spectator, seen by another spectator: translucent with the player's own skin, as in Vanilla (2026-12-19, `bot_view.py`).
- [ ] Not checked: a cape. Simulated players have none.
- [x] Second client (2026-12-17): with `holo_sleeve` on, the cyberarm looks like a natural arm; the owner still sees the cyberarm. Switching it off shows the cyberarm again (2026-12-19, `bot_view.py`).
