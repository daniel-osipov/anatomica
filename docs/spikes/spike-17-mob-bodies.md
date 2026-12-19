# Spike 17: Humanoid mob bodies

**Status:** GO (2026-12-17). Server part by code reading, GameTests and a measurement; client part by code reading, GameTests and screenshots of a real client.
**Question (Spec 23, 4.1):** Can zombies, skeletons and piglins own a body, rolled at spawn, without Mixins, without touching mobs that have none, and at a cost a server can pay?

## Approach

- `FinalizeSpawnEvent` only stores the spawn type in the saved attachment `pending_loadout`. The mob's first `EntityTickEvent.Pre` removes the mark, rolls, fires `MobBodyAssignEvent` and writes the body.
- The runtime (effects, hooks, pools, upkeep, `prevent_death`) works on any *active body holder*: a server player, or a server-side mob with a stored body.

## Findings (read from `_refs`)

1. **A spawn can run on a world generation thread** (`NaturalSpawner.spawnMobsForChunkGeneration`, structures). Rolling there would run mod listeners and predicates off the server thread. Marking the entity is safe.
2. **`EntityJoinLevelEvent` is too early.** A `location_check` in `requirements` may need a chunk that is still loading. The first tick is safe.
3. **A mob can be saved before its first tick**, so the mark must be saved too.
4. **`getData` creates and then saves a missing attachment.** Every read on a mob goes through `BodyHolders`, which checks first. Otherwise every zombie would get a body.
5. **Conversion makes a new entity** (`Mob.convertTo`) and copies no attachments. `LivingConversionEvent.Post` has both entities and fires after the new one's `finalizeSpawn`, so the kept body replaces the mark of a zombie villager.
6. **A dimension change saves and loads the mob**, so the body moves along without extra code.
7. **`LivingDropsEvent` runs after `LivingDeathEvent`.** `on_death` hooks see the whole body, and other mods see the implants in the drop list. It fires even if `doMobLoot` is off, so the rule must be checked.
8. **Undead are immune to regeneration** (Vanilla). An implant that grants it does nothing on a zombie.

## Measurement

200 zombies in one place, handler time for all of them, warmed up, one development machine:

| | Every tick | One runtime poll of all 200 |
|---|---|---|
| Without a body | 0.008 ms | none |
| `cyber_arm` | 0.08 ms | 4.6 ms |
| `cyber_arm`, `pulse_heart`, `battery` | 0.07 ms | 6.5 ms |

For comparison, the vanilla `tick()` of the same 200 zombies took 6 to 9 ms. A mob without a body costs almost nothing. The poll runs every 20 ticks and hit all mobs in the same tick. **Consequence:** the poll of a mob is shifted by its entity ID, which spreads it to about 0.3 ms per tick.

Confirmed on the dedicated server with `tick query` after the change: 200 zombies (`NoAI`) took 1.1 ms per tick without and 1.6 ms with `cyber_arm` and `guardian_chip`, P99 2.4 ms.

Natural spawning with a real client connected, loadout chance 1: 36 of 36 humanoid mobs in new overworld terrain and 48 of 48 in new Nether terrain had a body.

## Accepted

- Attribute modifiers are not saved (as for players). When a mob loads, Vanilla caps its health before our modifiers return, so extra health from implants is lost.
- Pools run on `world_time` while the mob is unloaded (as for offline players).
- Existing mobs have no mark and never roll.

## Client part (M10b)

### Findings (read from `_refs`)

1. **Every humanoid mob model is a `HumanoidModel`** with the same six bones, so the player pipeline works on its posed bones. Only piglins have the player's outer layers (they use `PlayerModel`); the others have just a hat.
2. **`RenderLivingEvent.Pre` also fires for players**, inside `RenderPlayerEvent`. The mob handler only takes `Mob`s, or players would sink twice.
3. **Outer clothes copy the pose, not the visibility** (`DrownedOuterLayer`, `SkeletonClothingLayer` draw a model of their own). Two Access Transformers open these models, and the same limbs are hidden there. Leaving the layer out (plan B) was not needed.
4. **Baby scaling happens inside `AgeableListModel.renderToBuffer`**, not on the pose stack. The pipeline repeats it for single bones. The numbers are the same for all `HumanoidModel`s, because their constructor passes constants.
5. **Entity type tags are unknown when renderers load**, so every `MobRenderer` with a humanoid model is prepared. A mob without a body has no appearance attachment, and the layers return at once.
6. **Armor and held items:** the vanilla layers are replaced by subclasses that reuse the vanilla armor models. Only the exact vanilla classes are replaced.
7. **One number for hitbox and model.** Model scales differ (wither skeleton 1.2, husk 1.0625) and cannot be read before the render. Sinking the model by the height the hitbox loses, `(1 - mob_height_factor) * height`, fits without knowing them: zombie 0.73 of 0.75 blocks of leg, wither skeleton 0.90 of 0.90, babies half of it. A husk floats 0.07.
8. **A loaded mob has its full size until something resizes it.** Nothing in Vanilla does, so it is resized when it joins the level.
9. **Riders:** the vanilla seat point lies 0.7 above a zombie's feet. A legless mob gets default attachments with the seat at the feet, as legless players do, and sits on its mount.
10. **Name tags** are drawn inside the lowered pose although they already follow the smaller hitbox. The offset is undone in `RenderNameTagEvent`. This also fixes legless players, whose tag sank into the head since M1.

### Checked on screen (1280×720; the last four with a second client connected)

- [x] Zombie, husk, drowned, zombie villager, skeleton, stray, bogged, wither skeleton, piglin, zombified piglin, baby zombie and baby piglin with a cyber arm and a missing arm, without legs, and without skin.
- [x] The same with armor and held items; hitboxes (F3+B); `mob clear`.
- [x] `arm_blade` (cuboid and mod layer) on adults and babies.
- [x] A legless skeleton on a spider; name tags; an invisible mob seen by a spectator.
- [x] Unchanged: the player in third person with a cyber arm, missing arm, armor and no legs, and their corpse.
- [x] Invisible and glowing mobs: the outline has no missing arm.
- [x] `conceal` on a mob: whole limbs at normal height, while the hitbox stays legless.
- [x] A legless player's name tag, right above the head.
- [x] A legless drowned leaning in water, next to a whole one.
- [x] A dying legless player lies on the ground (fixed 2026-12-19 through `ModelTilt`, checked with `bot_view.py`).
- [ ] Not checked: piglin brute (same renderer as the piglin), a drowned in full swimming pose, armor of other mods.

## Automated evidence

`MobLoadoutTest`, `DeathRouterTest` (`:core`), `LocomotionPolicyTest`, `M10GameTests` (`m10_*`), `M10bGameTests` (`m10b_*`), `ExampleMobBodyGameTests` (`example_m10_*`). The measurement was a throwaway GameTest and is not in the repository.
