# Anatomica

A NeoForge 1.21.1 library for mods and modpacks that change the body: missing limbs, implants, replaced organs,
surgery, decay and corpses.

[![A player loses an arm, attaches a cyber arm with a blade, then loses both legs](docs/media/limbs.gif)](docs/media/limbs.mp4)

*The implants in the clips come from the [example mod](example). Click a clip for the video.*

Missing body parts are gameplay of their own. A player without legs is shorter and hops, a player without eyes sees
little, and a player without a heart has only seconds left. Implants replace parts or add to them, with effects,
abilities and resources defined in JSON.

Anatomica ships **no implants or surgery tools of its own**. Players need it when a mod or datapack uses it. Mod and
datapack authors build on it.

> **Status: 0.3.0, experimental.** The API and the JSON formats can still change before 1.0. Back up worlds you care
> about.

## Features

- **Bodies** for players and humanoid mobs, with 12 functions (sight, hearing, hands, breathing, …) and 15 deficits that
  apply when a function is missing
- **Implants in JSON:** replacements and extensions with attributes, mob effects, event hooks, toggles, abilities with
  hotkeys, power upkeep, variants and requirements based on vanilla predicates
- **Procedures:** instant or over time, with validation, risks and events
- **Looks:** missing and replaced limbs, attachments, concealment and a matching hitbox, in multiplayer too
- **Death:** corpses, per-implant routing, and natural parts that decay as items
- **UI:** radial ability menu, HUD, and a 3D body widget for your own screens
- **No mixins.** Removing the mod leaves vanilla bodies ([details](docs/guides/uninstalling.md))

| | |
|---|---|
| [![A player without legs hops across a meadow](docs/media/legless.gif)](docs/media/legless.mp4)<br>Without legs you hop | [![An implanted eye zooms in on a bee in three steps](docs/media/zoom.gif)](docs/media/zoom.mp4)<br>An eye that zooms in three steps |
| [![The radial menu switches on a night vision implant](docs/media/night.gif)](docs/media/night.mp4)<br>Radial menu, HUD and energy | [![The 3D body widget shows a player with a cyber arm and a missing leg](docs/media/inspect.gif)](docs/media/inspect.mp4)<br>3D body widget |

## Install

Requires Minecraft 1.21.1 and NeoForge 21.1. Put `anatomica-neoforge-1.21.1-0.3.0.jar` from the
[releases](https://github.com/daniel-osipov/anatomica/releases) into the `mods` folder of **both client and server**.

To see it in action, add `anatomica-example-1.21.1-0.3.0.jar` as well and run, as an operator:

```
/anatomica install anatomica_example:cyber_arm "anatomica:right_arm"
/anatomica set left_leg missing
/anatomica reset
```

## Build on it

| You make | Start here |
|---|---|
| A datapack or modpack | [Getting Started: Datapacks](docs/guides/getting-started-datapacks.md) |
| A mod | [Getting Started: Mod Authors](docs/guides/getting-started-mod-authors.md) and the mod in [`example/`](example) |

Mods compile against `anatomica-api-1.21.1-0.3.0.jar`. Its `-sources` and `-javadoc` jars are in the same release. There
is no Maven repository yet. The full design is in [`docs/SPEC.md`](docs/SPEC.md), changes are in the
[changelog](CHANGELOG.md).

## Build from source

Needs Java 21.

```bash
./gradlew assemble                         # jars in */build/libs
./gradlew :core:test :neoforge:test        # unit tests
./gradlew :neoforge:runGameTestServer      # in-game tests
./gradlew :neoforge:runClient              # client with the example mod
```

The multiplayer tests use simulated players from [Saddle](https://github.com/LuckJMG/saddle).

| Module | Content |
|---|---|
| `core` | Rules and data model, plain Java without Minecraft |
| `api` | Public API |
| `neoforge` | The mod; its jar includes `core` and `api` |
| `example` | Example mod, compiled against the API only |
| `spikes` | Technical experiments, not part of a release |

## License

[LGPL-3.0-or-later](COPYING.LESSER). Mods under any license may use Anatomica as a dependency.
