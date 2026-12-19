package io.github.danielosipov.anatomica.example;

import io.github.danielosipov.anatomica.api.mob.MobBodyAssignEvent;
import io.github.danielosipov.anatomica.api.mob.MobLoadout;
import net.minecraft.resources.ResourceLocation;

/** Example reaction to a mob body: a cybernetic arm does not fit a baby, so it comes without one. */
final class ExampleMobBodies {
    static final ResourceLocation CYBER_ARM =
            ResourceLocation.fromNamespaceAndPath(AnatomicaExampleMod.MOD_ID, "cyber_arm");

    private ExampleMobBodies() {}

    static void onAssign(MobBodyAssignEvent event) {
        if (!event.mob().isBaby()) {
            return;
        }
        MobLoadout.Builder fitting = MobLoadout.builder();
        event.loadout().missingParts().forEach(fitting::missing);
        event.loadout().implants().stream().filter(i -> !i.implantId().equals(CYBER_ARM)).forEach(fitting::implant);
        event.setLoadout(fitting.build());
    }
}
