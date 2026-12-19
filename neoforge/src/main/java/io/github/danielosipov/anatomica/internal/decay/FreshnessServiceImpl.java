package io.github.danielosipov.anatomica.internal.decay;

import io.github.danielosipov.anatomica.api.decay.Freshness;
import io.github.danielosipov.anatomica.api.decay.FreshnessApi;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.data.ModelSections;
import io.github.danielosipov.anatomica.core.decay.FreshnessState;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.content.AnatomicaContent;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

/**
 * {@link FreshnessApi.Service} backed by the {@code anatomica:freshness} component and the core decay math.
 */
public final class FreshnessServiceImpl implements FreshnessApi.Service {
    public static final FreshnessServiceImpl INSTANCE = new FreshnessServiceImpl();

    private FreshnessServiceImpl() {}

    @Override
    public Optional<Freshness> get(ItemStack stack) {
        Objects.requireNonNull(stack, "stack");
        return Optional.ofNullable(stack.get(AnatomicaContent.FRESHNESS.get()));
    }

    @Override
    public void attach(ItemStack stack, long ticks, boolean staySpoiled, long now) {
        Objects.requireNonNull(stack, "stack");
        stack.set(AnatomicaContent.FRESHNESS.get(), FreshnessCodecs.toApi(FreshnessState.fresh(ticks, now, staySpoiled)));
    }

    @Override
    public void setDecayRate(ItemStack stack, double rate, long now) {
        state(stack).ifPresent(f -> stack.set(AnatomicaContent.FRESHNESS.get(), FreshnessCodecs.toApi(f.checkpoint(rate, now))));
    }

    @Override
    public Optional<Long> remaining(ItemStack stack, long now) {
        return state(stack).map(f -> f.remainingAt(now));
    }

    @Override
    public ItemStack resolve(ItemStack stack, long now) {
        Optional<FreshnessState> state = state(stack);
        if (state.isEmpty() || state.get().staySpoiled() || !state.get().isSpoiledAt(now)) {
            return stack;
        }
        return convert(stack, AnatomicaRuntime.body().serverDataPack().model(ModelSections.DECAY).decayResult());
    }

    /** Converts a spoiled, converting stack into {@code decayResult}. */
    public ItemStack convert(ItemStack stack, AnatomicaId decayResult) {
        ItemStack converted = BuiltInRegistries.ITEM.getOptional(IdConvert.toMc(decayResult))
                .map(ItemStack::new)
                .orElse(ItemStack.EMPTY);
        if (converted.isEmpty()) {
            AnatomicaMod.LOGGER.warn("decay_result '{}' is not an item; keeping spoiled stack", decayResult);
            return stack;
        }
        // The rotten remains of a larger stack never overstack an unstackable result.
        converted.setCount(Math.min(stack.getCount(), converted.getMaxStackSize()));
        return converted;
    }

    /** Resolves every slot of {@code container} in place; returns how many stacks converted. */
    public int resolveAll(Container container, long now) {
        int converted = 0;
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack stack = container.getItem(i);
            ItemStack resolved = resolve(stack, now);
            if (resolved != stack) {
                container.setItem(i, resolved);
                converted++;
            }
        }
        return converted;
    }

    private static Optional<FreshnessState> state(ItemStack stack) {
        Objects.requireNonNull(stack, "stack");
        return Optional.ofNullable(stack.get(AnatomicaContent.FRESHNESS.get())).map(FreshnessCodecs::toCore);
    }
}
