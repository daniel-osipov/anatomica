# Uninstalling Anatomica or a Content Mod

There is no uninstall command, and you don't need one. This guide covers what happens when you remove a mod that
adds implants, and when you remove Anatomica itself. Both cases were tested with a real world (Spike 13, SPEC 19.2).

## Before you start

1. **Back up the world** (the whole world folder, including `playerdata/`).
2. Remove content mods (mods that depend on Anatomica) **before** or **together with** Anatomica. They usually can't
   start without it.

## Removing a content mod (Anatomica stays)

Nothing is lost:

- The mod's implants stay in the body, **marked unknown and ignored**. They have no effects, abilities or slots.
  `/anatomica inspect` still lists them.
- A part replaced by an unknown implant acts as a **natural part** again. A cyber arm becomes a normal arm.
- Items of the removed mod's implants show `Unknown implant: <id>` and keep their data.
- **Adding the mod back restores everything**: the same implant instances, slots and markers.

## Removing Anatomica

What is removed when a world is next loaded and saved:

| Data | What happens |
|---|---|
| Bodies (player data) | Dropped. Every player is back to a normal Minecraft body. |
| Implants and body part items | Removed from inventories and containers. |
| Corpses | Removed (unknown entity). |
| Anatomica components on other items | Removed, but the item stays. For example, freshness on beef: the beef stays, as normal beef. |
| Attribute modifiers (speed, scale, ...) | Nothing to clean up: Anatomica never saves them. |

Things to know:

- **Cleanup is lazy.** Data is removed when its chunk or player is loaded and saved again. Chunks nobody visits, and
  players who never log in again, keep inert Anatomica data in the files. It is harmless, and it comes back to life
  if you reinstall Anatomica.
- **The log shows warnings** on the first start without Anatomica, such as
  `Encountered unknown or non-serializable data attachment anatomica:body. Skipping.`,
  `Skipping Entity with id anatomica:corpse` and `Tried to load invalid item`. They are expected.
- **Config files stay**: `config/anatomica-client.toml` and `<world>/serverconfig/anatomica-server.toml`. Delete them
  by hand if you want.
- **Key bindings in `options.txt`:** while Anatomica is installed, Minecraft saves its key bindings
  (`key_key.anatomica.*`) there. After removal, Minecraft ignores them and drops them the next time it saves the
  options. The entries `key_key.anatomica.ability_1` to `ability_4` of older versions disappear the same way when you
  update. Ability hotkeys are not in this file; they are part of the body.
- **Reinstalling later** restores nothing that was already removed. Use your backup if you change your mind.
