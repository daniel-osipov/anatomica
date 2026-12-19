package io.github.danielosipov.anatomica.example;

import io.github.danielosipov.anatomica.api.decay.FreshnessApi;
import java.util.function.LongSupplier;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;

/**
 * Example cooling container built only on {@link FreshnessApi}: items inside decay at {@code rate} (0 pauses), and
 * resume the normal rate when taken out. Third-party machines follow the same two calls.
 */
public final class CryoBox extends SimpleContainer {
    private final double rate;
    private final LongSupplier clock;

    public CryoBox(int size, double rate, LongSupplier clock) {
        super(size);
        this.rate = rate;
        this.clock = clock;
    }

    @Override
    public void setItem(int index, ItemStack stack) {
        FreshnessApi.setDecayRate(stack, rate, clock.getAsLong());
        super.setItem(index, stack);
    }

    @Override
    public ItemStack removeItem(int index, int count) {
        ItemStack out = super.removeItem(index, count);
        FreshnessApi.setDecayRate(out, 1.0, clock.getAsLong());
        return out;
    }

    @Override
    public ItemStack removeItemNoUpdate(int index) {
        ItemStack out = super.removeItemNoUpdate(index);
        FreshnessApi.setDecayRate(out, 1.0, clock.getAsLong());
        return out;
    }
}
