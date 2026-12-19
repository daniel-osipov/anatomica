# Stage 1b: the living player's body, inventory and a chest with Anatomica items/components.
anatomica install anatomica_example:cyber_arm "anatomica:right_arm"
anatomica install anatomica_example:arm_blade
anatomica install anatomica_example:battery
anatomica set left_leg missing
anatomica marker add anatomica_example:spike13
give @s anatomica:implant[anatomica:implant="anatomica_example:overclock_chip"]
give @s minecraft:beef[anatomica:freshness={remaining_ticks:2000000L,decay_rate:0.0d,last_updated:0L}]
setblock ~2 ~ ~ minecraft:chest
item replace block ~2 ~ ~ container.0 with anatomica:implant[anatomica:implant="anatomica_example:heart_seed"]
item replace block ~2 ~ ~ container.1 with minecraft:beef[anatomica:freshness={remaining_ticks:2000000L,decay_rate:0.0d,last_updated:0L}]
item replace block ~2 ~ ~ container.2 with minecraft:stone
