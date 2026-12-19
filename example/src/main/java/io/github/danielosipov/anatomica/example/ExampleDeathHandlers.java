package io.github.danielosipov.anatomica.example;

import com.mojang.logging.LogUtils;
import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.api.body.DeficitEvent;
import io.github.danielosipov.anatomica.api.body.FunctionChangeEvent;
import io.github.danielosipov.anatomica.api.death.ImplantDeathEvent;
import io.github.danielosipov.anatomica.api.runtime.MaturationView;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;

/**
 * Example reactions to M4 events, using only the API.
 *
 * <p>A secondary heart that has fully matured gives up its seed when its holder dies: the seed becomes a partial
 * drop (into the corpse when there is one) and the heart starts maturing again, while the heart itself follows its
 * normal death routing.
 */
final class ExampleDeathHandlers {
    private static final Logger LOGGER = LogUtils.getLogger();
    static final ResourceLocation SECONDARY_HEART =
            ResourceLocation.fromNamespaceAndPath(AnatomicaExampleMod.MOD_ID, "secondary_heart");
    static final ResourceLocation HEART_SEED =
            ResourceLocation.fromNamespaceAndPath(AnatomicaExampleMod.MOD_ID, "heart_seed");
    private static final String SEED_COUNTER = "seed";

    /** Body events of watched holders, for the example GameTests: {@code "<kind> <ids>"} in order. */
    static final Map<UUID, List<String>> SEEN = new ConcurrentHashMap<>();

    private ExampleDeathHandlers() {}

    static void onImplantDeath(ImplantDeathEvent event) {
        if (!event.implantId().equals(SECONDARY_HEART)) {
            return;
        }
        AnatomicaApi.body(event.holder()).ifPresent(body -> {
            MaturationView seed = body.maturation(event.instanceId()).get(SEED_COUNTER);
            if (seed != null && seed.stage() == seed.stageCount()) {
                event.addPartialDrop(AnatomicaApi.items().createImplant(HEART_SEED));
                AnatomicaApi.runtime().setMaturation(event.holder(), event.instanceId(), SEED_COUNTER, 0L);
            }
        });
    }

    static void onFunctionChange(FunctionChangeEvent event) {
        record(event.holder().getUUID(), "functions +" + event.gained() + " -" + event.lost());
        LOGGER.debug("{} functions gained {} lost {}", event.holder().getName().getString(), event.gained(), event.lost());
    }

    static void onDeficitActivated(DeficitEvent.Activated event) {
        record(event.holder().getUUID(), "activated " + event.deficitId());
        LOGGER.debug("{} deficit {} activated", event.holder().getName().getString(), event.deficitId());
    }

    static void onDeficitDeactivated(DeficitEvent.Deactivated event) {
        record(event.holder().getUUID(), "deactivated " + event.deficitId());
        LOGGER.debug("{} deficit {} deactivated", event.holder().getName().getString(), event.deficitId());
    }

    private static void record(UUID holder, String entry) {
        List<String> log = SEEN.get(holder);
        if (log != null) {
            log.add(entry);
        }
    }
}
