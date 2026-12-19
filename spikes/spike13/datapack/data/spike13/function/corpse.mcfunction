# Stage 1a: a body with example content, then die so a corpse keeps a body copy and items.
gamerule keepInventory false
gamerule doImmediateRespawn true
anatomica install anatomica_example:battery
anatomica set left_eye missing
give @s anatomica:implant[anatomica:implant="anatomica_example:guardian_chip"]
anatomica die
