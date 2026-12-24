# Getting Started: Datapacks

Anatomica is data-driven, much like enchantments. A datapack can add implants, slot categories, resources, functions
and deficit rules, and patch everything the library or other mods ship, without writing code. All numeric tuning
lives in JSON. The full reference is [`docs/SPEC.md`](../SPEC.md), sections 4–9 and 14.

## 1. Layout

Put your files under **your own namespace**, in an `anatomica/` subfolder:

```text
data/<your_namespace>/anatomica/
├── implant/            Implants (one file per implant; the file name is its ID)
├── slot_category/      Slot categories that implants can fit into
├── resource/           Resources: "allocation" (capacity) or "pool" (energy)
├── function/           Extra functions (the library ships the 12 defaults)
├── deficit/            Deficit rules: condition → effects
├── mob_loadout/        Bodies for humanoid mobs, rolled when they spawn
├── body_patches/       Patches for the natural body (add slots to parts, ...)
├── implant_patches/    Patches for implants of any mod
├── deficit_patches/    Patches for deficit rules
├── resource_patches/   Patches for resources
├── mob_loadout_patches/ Patches for mob loadouts
├── corpse_patches/     Patches for corpse settings
└── corpse.json         {"enabled": true} turns corpses on (any namespace enabling them wins)
```

Implant tags use the vanilla tag format and live next to the other tags of your namespace:
`data/<your_namespace>/tags/anatomica/implant/<tag>.json`. One file can tag implants of any mod. Use
`anatomica:mechanical` for machines and `anatomica:biological` for organic implants, so that mods agree.

Library-wide tuning (hitbox, legless hopping, decay, sight, hearing, procedure grace period, abilities, power, death, skin, view, HUD) lives in
`data/anatomica/model/*.json`. Override a file with a datapack that ships the same path.

`/reload` applies changes live. If a file is invalid, the log names the file and the field.

## 2. An implant

`data/mypack/anatomica/implant/cyber_arm.json`, a replacement arm with two mounts and an ability:

```json
{
  "schema_version": 1,
  "kind": "replacement",
  "targets": ["anatomica:left_arm", "anatomica:right_arm"],
  "tags": ["mypack:mechanical"],
  "provided_slots": {
    "forearm": { "category": "mypack:arm_mount" }
  },
  "effects": {
    "servo_strength": {
      "type": "anatomica:attribute_modifier",
      "attribute": "minecraft:generic.attack_damage",
      "amount": 2.0,
      "operation": "add_value"
    },
    "overdrive": {
      "type": "anatomica:active_ability",
      "input": "keybind",
      "cooldown": 200,
      "actions": {
        "surge": { "type": "anatomica:apply_mob_effect", "effect": "minecraft:strength", "duration": 100 }
      }
    }
  }
}
```

- `kind`: `replacement` takes the place of a part (`targets`), and `extension` goes into a slot (`slot_categories`).
- `effects`, `slots` and other collections are **objects keyed by ID**, so patches can change one entry.
- An extension that fits the mount above: `"kind": "extension", "slot_categories": ["mypack:arm_mount"]`. The slot
  category itself is a file `slot_category/arm_mount.json`, which can be just `{}`.
- Conditions (`"conditions": {...}`), maturation, resources (`"resources": {"mypack:energy": {"cost": 2}}`),
  `on_death` routing and visuals (`"visual"`: a skin texture or cuboids) are described in SPEC 5–8 and 11. The
  example mod's `implant/` folder has one file for each feature.

### Reactive effects, requirements and toggles

Hooks react to events, `requirements` gate any effect, and a toggle switches effects on and off:

```json
"effects": {
  "plate": {
    "type": "anatomica:on_incoming_damage",
    "damage_types": "#minecraft:is_projectile",
    "requirements": { "predicates": "mypack:crouching" },
    "scale": { "type": "lookup", "values": [0.5, 0.25], "fallback": 0.25 },
    "reflect": 0.5
  },
  "vision": { "type": "anatomica:mob_effect", "effect": "minecraft:night_vision" },
  "lens": {
    "type": "anatomica:active_ability",
    "mode": "toggle",
    "initially": "off",
    "controls": ["vision"],
    "drain_per_tick": { "mypack:energy": 0.25 }
  }
}
```

- `requirements`: `"body"` takes a condition (as in `conditions`), and `"predicates"` takes a vanilla predicate ID from
  `data/<ns>/predicate/`, an inline loot condition, or a list. Requirements are checked on the server only.
- Hooks: `on_attack`, `on_damage_taken` and `on_incoming_damage` (these three take a `damage_types` filter; only
  `on_incoming_damage` has `scale`, `add`, `cancel`, `reflect`), `on_death`, `on_jump`, `on_eat`, `on_tick`, and the
  lifecycle hooks `on_install`, `on_remove`, `on_inactive`, `on_active`, `on_respawn`. Actions target `self`,
  `attacker` or `target`.
- An ability runs `actions` when it is activated and `on_release` when the player lets go of the key. From the radial menu,
  or with an `input` other than `keybind`, `on_release` follows at once. It does not run if the implant stopped working in
  the meantime. Toggles have no `on_release`.
- Numbers may be level-based (`linear`, `clamped`, `lookup`, `fraction`, `levels_squared`, as in vanilla
  enchantments). The level is the number of copies of the implant on the body. `"stacking": "scaled"` at the top of the
  implant applies the effects once at that level instead of once per copy.
- The example mod's `reflex_plating.json` and `night_lens.json` use all of this.

### Hiding implants from other players

`anatomica:conceal` changes what **other** players see. The owner always sees the real body:

```json
"projection": {
  "type": "anatomica:conceal",
  "implants": ["#mypack:mechanical"],
  "parts": ["anatomica:left_arm", "anatomica:skin"],
  "show_as": "natural"
}
```

- `implants` takes implant IDs and `#tags`. A limb replaced by a match is hidden with it.
- `natural` shows an ordinary limb. `hidden` makes the limb look missing, with everything attached to it.
- `anatomica:skin` hides the skinless look.
- The server filters the data, so a modified client cannot undo it. The hitbox does not change.
- Let a toggle control the block to make it switchable (see the example's `holo_sleeve.json`).

### Zoom and field of view

```json
"effects": {
  "wide": { "type": "anatomica:fov", "multiplier": 1.1 },
  "zoom": { "type": "anatomica:zoom", "levels": [0.5, 0.25, 0.1], "overlay": "vignette" }
}
```

- `zoom` appears in the radial menu like an ability. Players give it a hotkey, hold the key and scroll through
  `levels`. With `"activation": "toggle"` one press switches it.
- Optional: `scroll`, `sensitivity` (`"auto"` or a factor), `transition_ticks`, `hide_hand`, `first_person_only`,
  `overlay` (`none`, `vignette`, `spyglass`) and `sounds` (`in`, `out`).
- `fov` is constant and follows the player's FOV Effects slider.
- Both run on the client, so they take no `requirements`. To make a zoom cost energy, let a toggle ability with
  `drain_per_tick` list it in `controls`.

### Covering the sight

```json
"dark": { "type": "anatomica:cover_sight", "side": "host", "coverage": 0.46, "soft_edge": 0.08 }
```

- Darkens the owner's screen like a missing eye, but the eye stays healthy: no function is lost and no deficit starts. It
  works in Creative too.
- `side` is `host` (default: the side of the part or slot the implant is on), `left`, `right` or `both`. A slot on the head
  has to name its side, see [Looks](#looks).
- `coverage` and `soft_edge` are fractions of the screen width; without them `model/sight.json` counts.
- With both halves covered or lost, the whole screen is black and Endermen ignore the player's look.
- Like `fov` and `zoom` it takes no `requirements`. Let a toggle control it to make it switchable.

### The HUD

Abilities with a hotkey show in the HUD by themselves. A `hud` block on the implant shows more:

```json
"hud": {
  "lens": { "type": "toggle", "ability": "lens" },
  "energy": { "type": "resource", "resource": "mypack:energy" }
}
```

The third type is `cooldown` (with `ability`). To show the whole HUD only with a certain implant, override
`data/anatomica/model/hud.json` and set `visible_when` to a body condition.

### Surgery from JSON

The action `anatomica:procedure` changes the holder's body from a hook or an ability:

```json
"cut": {
  "type": "anatomica:procedure",
  "steps": [{ "type": "remove", "part": "anatomica:left_arm" }],
  "sink": "drop"
}
```

- Steps: `remove`, `install` and `replace` (with `"implant": "mypack:cyber_arm"` and an optional `variant`, or
  `"natural": true`), `add_extension` and `remove_extension` (`"slot": "anatomica:torso#bay_a"`), `add_marker` and
  `remove_marker`. Items for install steps are created for you.
- `{ "type": "remove_extension", "slot": "self" }` takes out the implant whose effect runs the action, whatever slot it is in. With
  `"sink": "inventory"` an ability can put its implant back into the player's inventory.
- `sink` says where removed items go: `drop` (default), `consume` or `inventory`.
- A result that would kill the holder is refused unless you set `"allow_fatal": true`.
- Lifecycle hooks cannot run it, and nothing happens while another procedure is running. A refused procedure is only
  logged at debug level.
- See the example mod's `escape_rig.json`.

### Variants, and any item as an implant

```json
"variants": {
  "scavenged": { "resources": { "mypack:energy": { "max_bonus": 10 } } }
},
"items": ["minecraft:spider_eye", "#mypack:eyes"],
"item": "minecraft:spider_eye"
```

- A variant is a patch of the implant (see "Patching other content"). It cannot change `kind`, `targets` or
  `slot_categories`. Create one with
  `/give @s anatomica:implant[anatomica:implant="mypack:battery",anatomica:variant="scavenged"]`.
- `items` lists items that count as this implant as they are. Removing the implant returns the same item.
- `item` is the one item the implant is when it did not come from an item, for example as mob loot or after
  `/anatomica install`. Without it, that is the generic implant item. A variant can set its own.

### Attaching with a right click

By default, items do nothing when they are used. Two switches let players attach them to themselves:

- **An implant:** `"attach_on_use": true` in its JSON. A variant can set its own value.
- **Body parts:** add them to the item tag, in `data/anatomica/tags/item/attach_on_use.json`:

  ```json
  { "values": ["anatomica:body_part"] }
  ```

  This counts for the whole world. A pack that is loaded later turns it off again with `"replace": true` and empty `values`.

The item goes to the first free place, or to the last one while the player sneaks, so an arm goes to the left side first
and to the right one when sneaking. Nothing is ever replaced: the old arm has to come off first. Without a free place, the item
is used normally, so a spider eye can still be eaten. Conditions apply as in every procedure, spoiled parts are refused, and
so is anything that would kill the player.

### Looks

```json
"visual": {
  "texture": "mypack:textures/entity/hook_sleeve.png",
  "cuboids": {
    "hook": { "from": [-1.5, 7, -0.5], "size": [1, 3, 1], "mirror": true,
              "texture": "mypack:textures/entity/hook.png", "texture_size": [32, 32] }
  }
}
```

- `texture` is a 64×64 skin. Only the pixels of the replaced limb count. Transparent pixels stay empty, so a limb can end
  early, for example above a hook. A replacement without `texture` looks like the natural limb.
- Cuboids use the pixels of the limb's bone: for an arm, the shoulder is at y = -2, the hand ends at y = 10, and -z is
  forward. The middle of an arm is one pixel beside its bone, at x = -1 on the right and x = 1 on the left (0.5 for slim arms).
- With `"center": true`, x = 0 is the middle of the limb instead. Use it for anything around an arm: slim arms have another
  middle than wide ones, and the box then fits both. It combines with `mirror`.
- With `"mirror": true`, model the box for the right side; on the left it is mirrored. A slot on the head or torso can say
  which side it is on: `"slots": {"left_brow": {"category": "mypack:brow", "side": "left"}}`. An implant in a slot of another
  implant is on the side of that one.

### What happens on death

`"on_death": {"keep_inventory": "keep", "no_keep_inventory": {"route": "corpse", "chance": 0.5}}`: routes are `keep`,
`drop`, `corpse` and `destroy`. With a `chance`, a failed roll destroys the implant. `mob` is the route on a mob; without it,
`no_keep_inventory` counts there too. To keep implants independently of
`keepInventory`, set `keep_implants` in `data/anatomica/model/death.json` to `always` or `never`.

Give yourself the item:

```text
/give @s anatomica:implant[anatomica:implant="mypack:cyber_arm"]
```

To try an implant without surgery, use `/anatomica install mypack:cyber_arm` (operators only).

## 3. Resources

```json
{ "mode": "pool", "base_max": 20, "base_regen_per_tick": 0.02, "initial": "max" }
```

- A **pool** is energy that abilities spend (`"costs": {"mypack:energy": 10}`) and implants raise
  (`"max_bonus"`, `"regen_per_tick"`). A pool shows as a bar on the player's HUD while an implant uses it or it is not
  full; `"hud": "always"` or `"never"` changes that.
- An **allocation** is a capacity that implants use up (`"cost"`), with `overflow_tiers` whose effects apply while the
  capacity is exceeded. See `example/.../resource/capacity.json`.

- `"max_attribute": "mymod:max_energy"` adds the value of an attribute to the max, so gear and potions can raise it.

**Upkeep** makes an implant depend on a pool:

```json
"upkeep": { "resource": "mypack:energy", "per_tick": 0.1, "priority": 100, "restart_above": 0.25 }
```

When the pool is empty, draining toggles switch off first. Then implants lose power, lowest `priority` first: they
become inactive, and an unpowered heart counts as missing. They restart once the pool is filled to `restart_above`
(a fraction of its max). In Creative and Spectator, power is free.

## 4. Patching other content

A patch names its `target` and contains only the changes:

```json
{
  "target": "anatomica_example:battery",
  "tags": { "$add": ["mypack:power"] }
}
```

- Objects merge recursively. `null` removes a key, for example `"effects": {"plating": null}`.
- Lists support `$add`, `$remove` and `$replace`.
- Body patches have no `target`. They merge into the natural body:
  `{"parts": {"anatomica:torso": {"slots": {"bay_a": {"category": "mypack:torso_mount"}}}}}`.

## 5. Deficits

A deficit rule applies effects while its condition holds:

```json
{
  "schema_version": 1,
  "condition": { "type": "anatomica:functions_missing", "functions": ["anatomica:left_sight"] },
  "effects": { "sight": { "type": "anatomica:sight_loss", "side": "left" } }
}
```

Rules have a `priority` and can `replace` other rules (for example "both eyes missing" replaces the one-eye rules).
To make one leg missing also slow the player down, patch the built-in rule in `deficit_patches/` (see the example's
`limp.json`).

Mark a life-threatening rule with `"vital": true` (rules with a `lethal` block are vital anyway). Procedures that
activate a vital rule get a `fatal` warning, its parts cannot get the `permanent` marker, and a respawn restores them.
The built-in `no_circulation` (grace timer, then death) and `no_respiration` are vital. `no_respiration` uses the
`anatomica:no_breathing` block: the air bar drains everywhere and vanilla drowning damage follows. It takes an
optional `damage` per hit (default: vanilla) and `respect_water_breathing` (default `true`: Water Breathing still
counts as breathing).

The built-in `no_skin` uses `anatomica:damage_taken`: `scale` multiplies incoming damage from `damage_types` (empty: all)
except `except_damage_types`. Fields you leave out come from `model/skin.json`.

## 6. Mobs with implants

`data/mypack/anatomica/mob_loadout/cyber_zombie.json`:

```json
{
  "entities": ["minecraft:zombie", "#minecraft:skeletons"],
  "chance": 0.1,
  "spawn_types": ["natural", "structure"],
  "sets": [
    { "weight": 3, "implants": [{ "id": "mypack:cyber_arm", "part": "anatomica:left_arm" }] },
    { "weight": 1, "missing": ["anatomica:right_arm"],
      "implants": [{ "id": "mypack:battery", "variant": "worn", "chance": 0.5 }] }
  ]
}
```

- A matching mob gets one of the `sets` with the given `chance` when it spawns. Without `spawn_types`, every kind of spawn
  counts. Mobs that already exist are left alone.
- A replacement may name a `part`, an extension a `slot` (`"anatomica:torso#bay_a"`). Without it, the first place that fits
  is used. What does not fit is left out.
- Several matching files all roll, and the results add up.
- Only mobs in the entity type tag `anatomica:humanoid_mobs` can have a body. Add other mobs that use the player model.
- Effects, hooks and upkeep work on mobs. Missing parts have no consequences, and active abilities are never used.
- Players see missing limbs and implants with a `visual` block. A mob without legs is shorter: `mob_height_factor` in
  `model/hitbox.json` is the share of its height that is left.
- Implants drop by the `mob` route of `on_death`, or by `no_keep_inventory` without one. `corpse` means `drop` here, and
  `keep` means the implant is lost. Rare loot that players never lose: `"on_death": {"mob": {"route": "drop", "chance": 0.1}}`.
- Try it with `/anatomica mob assign @e[type=zombie,limit=1,sort=nearest] mypack:cyber_zombie`.

## 7. Checking your work

- `/anatomica data dump <implant|deficit|body|resource|slot_category|...>` prints what was loaded **after** all
  patches.
- `/anatomica inspect` shows the whole body of a player, or of a mob that has one, and `/anatomica validate ...` shows what a procedure would say
  without doing it.
- Unknown fields are ignored. Use `_source` or `_doc` for comments.
