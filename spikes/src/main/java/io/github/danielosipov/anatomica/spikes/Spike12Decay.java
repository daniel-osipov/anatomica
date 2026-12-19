package io.github.danielosipov.anatomica.spikes;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.core.component.DataComponentType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Spike 12: lazy, checkpointed freshness on any item stack, lazy conversion to a decay result, cooling via
 * {@link #setDecayRate}, and asset-free display.
 */
public final class Spike12Decay {
    /** {@code remaining} is measured in decay ticks as of {@code lastUpdated} (world game time). */
    public record Freshness(long remaining, float rate, long lastUpdated, boolean staySpoiled) {
        public static final Codec<Freshness> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.LONG.fieldOf("remaining_ticks").forGetter(Freshness::remaining),
                Codec.FLOAT.fieldOf("decay_rate").forGetter(Freshness::rate),
                Codec.LONG.fieldOf("last_updated").forGetter(Freshness::lastUpdated),
                Codec.BOOL.optionalFieldOf("stay_spoiled", false).forGetter(Freshness::staySpoiled)
        ).apply(i, Freshness::new));
        public static final StreamCodec<io.netty.buffer.ByteBuf, Freshness> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, Freshness::remaining,
                ByteBufCodecs.FLOAT, Freshness::rate,
                ByteBufCodecs.VAR_LONG, Freshness::lastUpdated,
                ByteBufCodecs.BOOL, Freshness::staySpoiled,
                Freshness::new);

        public long remainingAt(long now) {
            long elapsed = Math.max(0L, now - lastUpdated);
            return Math.max(0L, remaining - (long) Math.floor(elapsed * (double) rate));
        }

        public Freshness checkpoint(float newRate, long now) {
            return new Freshness(remainingAt(now), newRate, now, staySpoiled);
        }
    }

    /** Ticks between inventory sweeps; production reads this from {@code model/decay.json}. */
    static final int SWEEP_INTERVAL = 20;

    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, AnatomicaSpikesMod.MOD_ID);
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Freshness>> FRESHNESS =
            COMPONENTS.registerComponentType("freshness", b -> b
                    .persistent(Freshness.CODEC)
                    .networkSynchronized(Freshness.STREAM_CODEC));

    private Spike12Decay() {}

    public static void register(IEventBus modBus) {
        COMPONENTS.register(modBus);
    }

    public static ItemStack attach(ItemStack stack, long ticks, long now, boolean staySpoiled) {
        stack.set(FRESHNESS.get(), new Freshness(ticks, 1.0F, now, staySpoiled));
        return stack;
    }

    public static void setDecayRate(ItemStack stack, float rate, long now) {
        Freshness f = stack.get(FRESHNESS.get());
        if (f != null) {
            stack.set(FRESHNESS.get(), f.checkpoint(rate, now));
        }
    }

    public static boolean isSpoiled(ItemStack stack, long now) {
        Freshness f = stack.get(FRESHNESS.get());
        return f != null && f.remainingAt(now) == 0L;
    }

    /**
     * Returns the stack to keep in the slot: the same stack, or the decay result if it spoiled and may convert.
     */
    public static ItemStack resolve(ItemStack stack, long now) {
        if (!isSpoiled(stack, now) || stack.get(FRESHNESS.get()).staySpoiled()) {
            return stack;
        }
        return new ItemStack(Items.ROTTEN_FLESH, stack.getCount());
    }

    static int resolveContainer(Container container, long now) {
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

    public static void onContainerOpen(PlayerContainerEvent.Open event) {
        long now = event.getEntity().level().getGameTime();
        for (Slot slot : event.getContainer().slots) {
            ItemStack stack = slot.getItem();
            ItemStack resolved = resolve(stack, now);
            if (resolved != stack) {
                slot.set(resolved);
            }
        }
    }

    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % SWEEP_INTERVAL != 0) {
            return;
        }
        Inventory inv = player.getInventory();
        resolveContainer(inv, player.level().getGameTime());
    }

    public static void onTooltip(ItemTooltipEvent event) {
        Freshness f = event.getItemStack().get(FRESHNESS.get());
        if (f == null || event.getEntity() == null) {
            return;
        }
        long left = f.remainingAt(event.getEntity().level().getGameTime());
        event.getToolTip().add(Component.literal(left == 0 ? "Spoiled" : "Fresh: " + left / 20 + "s"
                + (f.rate() < 1.0F ? " (cooled x" + f.rate() + ")" : "")).withStyle(left == 0 ? ChatFormatting.DARK_RED
                : ChatFormatting.GREEN));
    }

    /** Stand-in cryo container: pauses decay while an item sits inside. */
    public static final class CryoContainer extends SimpleContainer {
        private final java.util.function.LongSupplier clock;

        public CryoContainer(int size, java.util.function.LongSupplier clock) {
            super(size);
            this.clock = clock;
        }

        @Override
        public void setItem(int index, ItemStack stack) {
            setDecayRate(stack, 0.0F, clock.getAsLong());
            super.setItem(index, stack);
        }

        @Override
        public ItemStack removeItem(int index, int count) {
            ItemStack out = super.removeItem(index, count);
            setDecayRate(out, 1.0F, clock.getAsLong());
            return out;
        }
    }
}
