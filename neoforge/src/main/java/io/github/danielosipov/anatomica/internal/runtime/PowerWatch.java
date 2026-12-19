package io.github.danielosipov.anatomica.internal.runtime;

import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.resource.ResourceEnvironment;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.world.entity.LivingEntity;

/**
 * When a holder's pools, reasons and upkeep change next (Spec 6.2). Between two passes nothing is computed; a pass is
 * due at the predicted time, or as soon as anything the prediction relied on is different.
 */
final class PowerWatch {
    /** @param environment {@code null} until the holder's first tick */
    private record Prediction(BodyState state, AnatomicaDataPack pack, ResourceEnvironment environment, long nextEvent) {}

    private static final Map<LivingEntity, Prediction> PREDICTIONS = new WeakHashMap<>();

    private PowerWatch() {}

    static boolean due(LivingEntity holder, BodyState state, AnatomicaDataPack pack, ResourceEnvironment environment,
            long now) {
        Prediction p = PREDICTIONS.get(holder);
        if (p == null || now >= p.nextEvent() || p.pack() != pack || !environment.equals(p.environment())) {
            return true;
        }
        if (p.state() == state) {
            return false;
        }
        // A grace timer that counts down replaces the body every tick without touching power.
        if (!p.state().parts().equals(state.parts()) || !p.state().implants().equals(state.implants())
                || !p.state().resources().equals(state.resources())) {
            return true;
        }
        PREDICTIONS.put(holder, new Prediction(state, pack, environment, p.nextEvent()));
        return false;
    }

    /**
     * Remembers what {@code environment} predicts for {@code state}. Outside the end of a tick the environment itself
     * stays the last tick's, so the next tick still notices a difference.
     *
     * @return whether this is the end of a tick and the environment is not the last tick's
     */
    static boolean settled(LivingEntity holder, BodyState state, AnatomicaDataPack pack, ResourceEnvironment environment,
            long nextEvent) {
        Prediction p = PREDICTIONS.get(holder);
        ResourceEnvironment last = p == null ? null : p.environment();
        PREDICTIONS.put(holder, new Prediction(state, pack, environment.adoptAttributes() ? environment : last, nextEvent));
        return environment.adoptAttributes() && !environment.equals(last);
    }

    static void forget(LivingEntity holder) {
        PREDICTIONS.remove(holder);
    }
}
