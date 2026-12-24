# Getting Started: Mod Authors

Anatomica is a library. Your mod adds the content: implants, procedures, screens. This guide shows the API in the
order you usually need it. Every snippet comes from the example mod in `example/`, which compiles against the API
jar only. The full design is in [`docs/SPEC.md`](../SPEC.md).

> The API is **experimental** (`@ApiStatus.Experimental`) until a second consumer mod confirms it (SPEC 17.5).
> Expect breaking changes before 1.0 and check [`CHANGELOG.md`](../../CHANGELOG.md) when you update.

## 1. Set up the dependency

Anatomica ships two jars, plus sources and Javadoc:

| Jar | Use |
|---|---|
| `anatomica-api-<mc>-<version>.jar` | Compile against this: `compileOnly`. |
| `anatomica-api-<mc>-<version>-sources.jar`, `-javadoc.jar` | Attach them in your IDE. |
| `anatomica-neoforge-<mc>-<version>.jar` | The mod itself. Put it in `run/mods/` for development and require it at runtime. |

There is no Maven repository yet, but Gradle can take the jars straight from the GitHub releases:

```groovy
repositories {
    exclusiveContent {
        forRepository {
            ivy {
                url = 'https://github.com/daniel-osipov/anatomica/releases/download'
                patternLayout { artifact 'v[revision]/[module]-[revision].[ext]' }
                metadataSources { artifact() }
            }
        }
        filter { includeGroup 'io.github.danielosipov.anatomica' }
    }
}

dependencies {
    compileOnly 'io.github.danielosipov.anatomica:anatomica-api-1.21.1:0.3.0'
    runtimeOnly 'io.github.danielosipov.anatomica:anatomica-neoforge-1.21.1:0.3.0' // dev runs; instead of run/mods/
}
```

To use your own build, run `./gradlew :api:assemble :neoforge:assemble` in the Anatomica repository and use
`compileOnly files('libs/anatomica-api-1.21.1-0.3.0.jar')`.

Declare the dependency in `neoforge.mods.toml`:

```toml
[[dependencies.yourmod]]
    modId="anatomica"
    type="required"        # or "optional", see below
    versionRange="[0.3.0,0.4.0)" # before 1.0, a new minor version can break something
    ordering="AFTER"
    side="BOTH"
```

**Optional integration:** with `type="optional"`, only call the API when `ModList.get().isLoaded("anatomica")` is true,
and keep API references in classes that load only then. `AnatomicaApi.isAvailable()` tells you whether the runtime
registered itself.

Unknown JSON fields are ignored, so an older Anatomica loads your files and silently leaves out what it does not know. Raise
the lower bound of `versionRange` when you use a field that [`CHANGELOG.md`](../../CHANGELOG.md) lists as new.

Only use `io.github.danielosipov.anatomica.api.*`. Everything under `internal` can change in any release (SPEC 17.3).

## 2. Read a body

`BodyView` is an immutable snapshot of the body of a player, a corpse, or a mob that was given one.

```java
boolean canSeeLeft = AnatomicaApi.body(player)
        .map(body -> body.hasFunction(Functions.LEFT_SIGHT)
                && body.part(BodyParts.LEFT_ARM).map(part -> !part.isMissing()).orElse(false))
        .orElse(false);
```

- On the **server** every body is complete. `AnatomicaApi.body(mob)` is empty for most mobs.
- On a **client**, only the local player's own body is complete. Other players, corpses and mobs are
  *appearance-only* (`body.isAppearanceOnly()`): visible limbs and visible implants, nothing internal
  and nothing that an active `anatomica:conceal` effect hides. To show
  someone else's full body in a GUI, open an inspection (section 6). A mob has a body here only while it looks
  different from a natural one.
- Useful queries: `parts()`, `functions()`, `implants()`, `slots()`, `markers()`, `resources()`,
  `abilities(instanceId)`, `hotkeys(instanceId)`, `activeDeficits()`, `isBlind()`, `isSightCovered(sight)`, `isUnmodified()`, `isSkinless()`,
  `countImplantsWithTag(tag)`.

## 3. Add content with JSON

Implants, slot categories, resources, functions and deficit rules are datapack JSON under your namespace, for example
`data/yourmod/anatomica/implant/cyber_arm.json`. Your mod jar is a datapack, so put the files in
`src/main/resources/data/`. See [Getting Started: Datapacks](getting-started-datapacks.md).

To hand out an implant as an item:

```java
ItemStack arm = AnatomicaApi.items().createImplant(
        ResourceLocation.fromNamespaceAndPath("yourmod", "cyber_arm"));
```

`createImplant(id, "scavenged")` creates a variant of the implant, and `implantVariant(stack)` reads it back.

To give an implant its own item type, put the implant component on your item. Procedures accept any item that
carries it:

```java
ITEMS.registerItem("cyber_arm", props -> new Item(props.component(
        AnatomicaApi.items().implantComponent(),
        ResourceLocation.fromNamespaceAndPath("yourmod", "cyber_arm"))));
```

Then name it in the implant's JSON, `"item": "yourmod:cyber_arm"`. `createImplant`, mob loot and the creative tab use it
instead of the generic implant item.

Players attach the item with a right click if the implant's JSON has `"attach_on_use": true`, so your item class needs no
`use` method for that. Your mod can also switch it on for body parts, see "Attaching with a right click" in the datapack
guide.

An installed implant keeps the whole item it came from. Removal and death drops return that item, with its type,
name and data, and with the implant's running cooldowns, maturation progress and hotkeys stored on it. Reinstalling
the item restores them, so removing and reinstalling an implant cannot reset a `prevent_death` cooldown. If the item's
mod is gone, removal returns what `createImplant` makes (see the example's `ExampleImplantItems`).

## 4. Change a body: procedures

All anatomy changes go through procedures, so validation, cascades, sync and events always run (SPEC 7, 17.1).

For a player who operates on themselves, one call is enough. It does nothing and says why if it is not possible:

```java
ProcedureService procedures = AnatomicaApi.procedures();
ProcedureOutcome outcome = procedures.perform(
        procedures.onSelf(player).step(ProcedureStep.detach(address)).build(), WarningPolicy.REJECT_FATAL);
outcome.problem().ifPresent(text -> player.displayClientMessage(text, true));
```

`perform` takes any procedure that needs no time. `outcome.status()` tells `BUSY`, `INVALID`, `FATAL` and `CANCELLED` apart.
`REJECT_FATAL` accepts every other warning, those of other mods too; they are in `outcome.validation()`.

A procedure with a surgeon, a duration or a screen that shows the warnings first takes the steps one by one:

```java
Procedure op = Procedure.builder(patient)
        .surgeon(surgeon)
        .source(AnatomicaApi.procedures().inventorySource(surgeon))
        .sink(AnatomicaApi.procedures().inventorySink(surgeon))
        .step(ProcedureStep.replace(armStack, BodyParts.RIGHT_ARM))
        .build();
ValidationResult check = AnatomicaApi.procedures().validate(op);
if (check.isValid()) {
    RunningProcedure running = AnatomicaApi.procedures().start(op, check.warnings());
    running.complete(); // or keep it running for a durational procedure, then complete(...) or abort()
}
```

- The body can change while a procedure runs: an implant loses power, and removing the heart is fatal all of a sudden.
  `running.revalidate()` shows the warnings of now, and `running.complete(WarningPolicy.REJECT_FATAL)` stops instead of killing
  the patient. Plain `complete()` only stops for errors.

- Steps: `ProcedureStep.remove(part)`, `replace(stack, part)`, `addExtension(stack, slot)`, and more in
  `ProcedureStep`. Custom steps are registered in `AnatomicaRegistries.PROCEDURE_STEP_TYPE` (see `SwapHeartStep`).
- `AnatomicaApi.items().places(body, stack)` lists where an item fits, and `body.isFree(address)` tells whether nothing is there
  yet. With `attach(stack, address)` and `detach(address)` you do not need to tell parts and slots apart:

  ```java
  Optional<SlotAddress> place = AnatomicaApi.items().places(body, stack).stream().filter(body::isFree).findFirst();
  Optional<ProcedureStep> step = place.map(address -> ProcedureStep.attach(stack, address));
  ```
- `validate(op).lostFunctions()` names the functions the patient would lose, for example to refuse taking the last hand. A
  patient without hands cannot use items.
- `validate` never changes anything. Show its `ValidationMessage`s to the player. Warnings must be acknowledged by
  passing them to `start`. `result.isFatal()` means the result activates a vital deficit (no heart, no lungs), and
  `permanent_on_vital` is an error: a vital part can never be made permanently missing.
- `ProcedureItemSource` and `ProcedureItemSink` decide where items come from and go to. Use the inventory helpers
  above, `ProcedureItemSink.dropAt(level, pos)` or `ProcedureItemSink.CONSUME`, or implement them for a machine.

For a change without a surgeon or a duration, such as a trap that takes a leg, use an instant procedure:

```java
InstantProcedure bite = AnatomicaApi.procedures().applyInstant(player,
        List.of(ProcedureStep.remove(BodyParts.LEFT_LEG)),
        ProcedureItemSink.dropAt(player.level(), player.position()), ProcedureCause.INJURY);
if (bite.validation().isValid()) {
    bite.acknowledgeAll().apply(); // accepts every warning, fatal ones included
}
```

`apply()` throws a `ProcedureRejectedException` if a warning was not acknowledged. Every `ProcedureEvent` has a
`cause()`: `SURGERY` (default), `INJURY`, `EFFECT`, `COMMAND`, or your own `new ProcedureCause(id)`.

## 5. Runtime values and events

```java
// Shut an implant down for 200 ticks (e.g. when its energy pool runs dry).
AnatomicaApi.runtime().disable(holder, instanceId, 200);
// Your own reason, until you remove it; several reasons can apply at once.
ResourceLocation emp = ResourceLocation.fromNamespaceAndPath(MODID, "emp");
AnatomicaApi.runtime().addInactiveReason(holder, instanceId, emp, OptionalInt.empty());
AnatomicaApi.runtime().removeInactiveReason(holder, instanceId, emp);
// Switch a toggle ability without its costs or cooldown.
AnatomicaApi.runtime().setToggle(holder, instanceId, abilityId, false);
// Tell a player something in the HUD box.
AnatomicaApi.notifications().send(player, new Notification(new ItemStack(Items.REDSTONE),
        Component.translatable("yourmod.low_power"), 0xFFFFFF));
```

Players assign hotkeys to abilities themselves in the radial menu, so your mod needs no key mappings for them. If an ability
should have a key from the start, register a normal `KeyMapping` and connect it on the client's mod bus:

```java
@SubscribeEvent
static void onRegisterAbilityKeys(RegisterAbilityKeysEvent event) {
    event.register(FIRE_HOOK, ResourceLocation.fromNamespaceAndPath("yourmod", "hook")); // implant namespace + effect key
}
```

Anatomica then sends the activation, and needs no packet of yours. With two such implants, the first one that is ready
answers. `AbilityEvent.Released` follows every activation exactly once, when the key goes up or the player can no longer hold
it. On the client, `AbilityKeys.isHeld(instanceId, abilityId)` tells whether the key is still down.


Events are NeoForge events on `NeoForge.EVENT_BUS`. The example's `AnatomicaExampleMod` registers listeners for:

- `ProcedureEvent.Validate`: add your own errors and warnings.
- `ResourceDepletedEvent`, `ImplantDeathEvent`, `FunctionChangeEvent`, `DeficitEvent.Activated` / `Deactivated`.
- `ImplantInactiveEvent.Start` (cancelable, can change the duration) / `End`, `AbilityEvent.Toggled`. An implant without
  power gets the reason `InactiveReasons.UNPOWERED`; cancelling that one has no effect.

The complete table is in SPEC 17.2. The holder of most events can be a mob, so check `instanceof Player` before you rely on
a player.

### Mob bodies

```java
MobLoadout cyborg = MobLoadout.builder()
        .missing(BodyParts.LEFT_EYE)
        .implant(MobLoadout.Implant.of(CYBER_ARM).onto(BodyParts.RIGHT_ARM))
        .build();
if (AnatomicaApi.mobBodies().supports(mob)) {
    AnatomicaApi.mobBodies().assign(mob, cyborg);
}
```

`assignFrom(mob, loadoutId)` uses a `mob_loadout` file, and `clear(mob)` removes the body. `MobBodyAssignEvent` fires before
every assignment, spawns included: cancel it or change the loadout (see `ExampleMobBodies`).

Custom building blocks are registered with `DeferredRegister.create(AnatomicaRegistries.<REGISTRY>, MODID)`:
`EFFECT_TYPE` (`LeapEffectType`), `CONDITION_TYPE` (`TaggedAtMostCondition`), `PROCEDURE_STEP_TYPE`.

## 6. Build a screen: inspection and `BodyWidget`

The **server** decides who may see a full body. The client never asks for it. Open an inspection from your own
server logic. The example does it when an `inspector` item is used on an entity:

```java
BodyInspection inspection = AnatomicaApi.inspection().open(viewer, target); // target: a player or corpse the viewer can see
inspection.showValidation(AnatomicaApi.procedures().validate(plannedProcedure));
```

While the inspection is open, the viewer's client has the target's full body and your validation messages. It ends
on `close()`, when the viewer stops tracking the target (distance, dimension change, removal), on logout or respawn,
or when the client releases it.

On the client, embed the widget in your `Screen` (see `ExampleInspectScreen`):

```java
@Override
protected void init() {
    widget = BodyWidget.create(20, 40, width - 40, height - 70, target);
    widget.setSelectionMode(BodyWidget.SelectionMode.MULTIPLE); // Shift+click adds
    widget.setOnSelectionChanged(parts -> selected = List.copyOf(parts));
    addRenderableWidget(widget);
}

@Override
public void removed() {
    widget.release(); // tells the server the inspection is no longer needed
}
```

- **Interaction:** drag to rotate and scroll to zoom. A click selects a part; clicking a selected part deselects it;
  a click on empty space clears. Selection happens on release, so dragging never changes it.
- **Eyes and ears** are picked through small marker boxes. Organs inside the head or torso appear in the part list
  once the head or torso is selected. A missing limb stays clickable as a gray outline, so you can target it with a
  replacement.
- `setHighlightedParts(...)` adds a yellow outline, for example for the parts a planned procedure touches.
  `setValidationMessages(...)` overrides the messages from the server.
- Keep `isPauseScreen()` false. A paused integrated server stops syncing the inspected body.

## 7. Render on a body part

Register client render layers per part or per implant (see `ExampleClient`):

```java
@SubscribeEvent
static void onRegisterLayers(RegisterBodyPartLayersEvent event) {
    event.forImplant(ARM_BLADE, ExampleClient::renderBlade); // pose stack is already in bone space
}

private static void renderBlade(BodyPartRenderContext context) {
    context.render(BLADE, BLADE_TEXTURE, Side.RIGHT); // modelled for the right arm, mirrored on the left one
}
```

- The implant needs a `visual` block, which can be empty: `"visual": {}`. Without one its layer never runs, and the client's
  log says so.
- `context.render` puts x = 0 on the middle of the limb, slim or wide, and mirrors the model on the other side. Use
  `Side.NONE` for a model that is never mirrored.
- `context.side()` is the side of the implant's slot (`"side"` in `body_patches`), or else of the body part.
- If you draw with a render type of your own, mirror with `pose.scale(-1, 1, 1)` and turn culling off, because mirroring turns
  the faces around.

Layers run on players (third and first person), corpses and mobs. If your layer draws skin, check
`context.body().isSkinless()`: such a body shows muscle instead.

## 8. Add to the HUD

Implant JSON can already show toggles, cooldowns and resources (`hud` block, see the datapack guide). For anything
else, register an element instead of drawing your own overlay (see `ExampleClient`):

```java
@SubscribeEvent
static void onRegisterHudElements(RegisterHudElementsEvent event) {
    event.register(ResourceLocation.fromNamespaceAndPath(MODID, "implant_count"),
            RegisterHudElementsEvent.RESOURCES_WEIGHT + 1, new ImplantCount()); // implements HudElement
}
```

Anatomica stacks all elements in one box at the corner the player chose, keeps it off the hotbar and hides it with F1.
Lighter elements come first. Client code shows messages with `ClientNotifications.show(...)`.

## 9. What can change

After 1.0, these do not count as breaking changes, so write your code for them now:

- **Records** you get from Anatomica (`ImplantInstance`, `VisibleImplant`, `EffectContext`, `AbilityInfo`, ...) can gain
  components. Read them by name; do not construct or deconstruct them. Safe to construct: `ProcedureCause`, `Notification`,
  `ValidationMessage`, `SlotAddress`, `PartOrigin`, `Hotkey`, `MobLoadout` and the steps in `ProcedureStep`.
- **Enums and sealed types** can grow. Give a `switch` over them a `default` branch.
- **Interfaces** marked `@ApiStatus.NonExtendable` can gain methods. Do not implement them.

## 10. Test your integration

- Use the example's GameTests as a template (`ExampleApiGameTests`). They create a connected mock `ServerPlayer` and
  run real procedures.
- A new `ServerPlayer` cannot be hurt for 60 ticks (its private `spawnInvulnerableTime`). Let it tick that long before you
  test damage, or open the field with an access transformer.
- In game, use `/anatomica inspect`, `/anatomica validate ...` and `/anatomica data dump implant` to see what
  Anatomica loaded (SPEC 19.1).
