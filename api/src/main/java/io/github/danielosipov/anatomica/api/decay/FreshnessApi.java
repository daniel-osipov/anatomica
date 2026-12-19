package io.github.danielosipov.anatomica.api.decay;

import io.github.danielosipov.anatomica.api.AnatomicaApi;
import java.util.Optional;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.ApiStatus;

/**
 * Freshness and cooling of item stacks (Spec 12.1). All times are world game time ({@code Level#getGameTime()}).
 * Cooling devices call {@link #setDecayRate} on insert, extract, and power loss; nothing needs to tick.
 */
public final class FreshnessApi {
    private FreshnessApi() {}

    /**
     * Returns the stack's freshness checkpoint.
     *
     * @param stack the stack
     * @return the component, or empty if the stack does not decay
     */
    public static Optional<Freshness> get(ItemStack stack) {
        return service().get(stack);
    }

    /**
     * Makes the stack decay, starting fresh at the normal rate.
     *
     * @param stack the stack to modify
     * @param ticks freshness in world ticks
     * @param staySpoiled whether it stays (marked spoiled) instead of converting once spoiled
     * @param now current world game time
     */
    public static void attach(ItemStack stack, long ticks, boolean staySpoiled, long now) {
        service().attach(stack, ticks, staySpoiled, now);
    }

    /**
     * Checkpoints elapsed decay and continues at {@code rate}. Does nothing if the stack does not decay.
     *
     * @param stack the stack to modify
     * @param rate {@code 0} paused, {@code 0.1} ten times slower, {@code 1} normal
     * @param now current world game time
     */
    public static void setDecayRate(ItemStack stack, double rate, long now) {
        service().setDecayRate(stack, rate, now);
    }

    /**
     * Returns the freshness left.
     *
     * @param stack the stack
     * @param now current world game time
     * @return remaining ticks, or empty if the stack does not decay
     */
    public static Optional<Long> remaining(ItemStack stack, long now) {
        return service().remaining(stack, now);
    }

    /**
     * Returns whether the stack has spoiled.
     *
     * @param stack the stack
     * @param now current world game time
     * @return {@code true} if it decays and has no freshness left
     */
    public static boolean isSpoiled(ItemStack stack, long now) {
        return remaining(stack, now).filter(left -> left == 0L).isPresent();
    }

    /**
     * Resolves lazy decay: returns the stack itself, or its decay result (same count) if it spoiled and does not
     * stay spoiled. Callers put the returned stack where the original was.
     *
     * @param stack the stack
     * @param now current world game time
     * @return the stack to keep
     */
    public static ItemStack resolve(ItemStack stack, long now) {
        return service().resolve(stack, now);
    }

    private static Service service() {
        return AnatomicaApi.freshnessService();
    }

    /**
     * Runtime implementation behind {@link FreshnessApi}.
     */
    @ApiStatus.Internal
    public interface Service {
        /**
         * See {@link FreshnessApi#get}.
         *
         * @param stack the stack
         * @return the component
         */
        Optional<Freshness> get(ItemStack stack);

        /**
         * See {@link FreshnessApi#attach}.
         *
         * @param stack the stack
         * @param ticks freshness in world ticks
         * @param staySpoiled whether it stays spoiled
         * @param now current world game time
         */
        void attach(ItemStack stack, long ticks, boolean staySpoiled, long now);

        /**
         * See {@link FreshnessApi#setDecayRate}.
         *
         * @param stack the stack
         * @param rate the decay rate
         * @param now current world game time
         */
        void setDecayRate(ItemStack stack, double rate, long now);

        /**
         * See {@link FreshnessApi#remaining}.
         *
         * @param stack the stack
         * @param now current world game time
         * @return remaining ticks
         */
        Optional<Long> remaining(ItemStack stack, long now);

        /**
         * See {@link FreshnessApi#resolve}.
         *
         * @param stack the stack
         * @param now current world game time
         * @return the stack to keep
         */
        ItemStack resolve(ItemStack stack, long now);
    }
}
