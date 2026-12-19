package io.github.danielosipov.anatomica.internal.storage;

import io.github.danielosipov.anatomica.api.runtime.ResourceView;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.EvaluatedBody;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.hud.ResourceHud;
import io.github.danielosipov.anatomica.core.resource.ResourceContext;
import io.github.danielosipov.anatomica.core.resource.ResourceDefinition;
import io.github.danielosipov.anatomica.core.resource.ResourceEnvironment;
import io.github.danielosipov.anatomica.core.resource.ResourceMath;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import io.netty.buffer.ByteBuf;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.IntFunction;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ByIdMap;

/**
 * A body's resources as the server computed them at {@code worldTime} (Spec 13.1). Resource definitions and implant
 * resource uses are server-only (Spec 15.2), so the owner sync carries this snapshot and the owner's client advances
 * its pools, which are linear between body changes.
 *
 * @param worldTime the {@code world_time} the views were computed at
 * @param views every defined resource, keyed by resource ID
 * @param hud when the owner's HUD shows each of them (Spec 13)
 */
public record OwnerResources(long worldTime, Map<ResourceLocation, ResourceView> views,
        Map<ResourceLocation, ResourceHud.Rule> hud) {
    public static final OwnerResources NONE = new OwnerResources(0L, Map.of(), Map.of());

    private static final byte POOL = 0;
    private static final byte ALLOCATION = 1;

    public OwnerResources {
        views = Collections.unmodifiableMap(new LinkedHashMap<>(views));
        hud = Map.copyOf(hud);
    }

    /** Every resource {@code pack} defines, on {@code state} at {@code now}. */
    public static OwnerResources of(BodyState state, EvaluatedBody evaluated, AnatomicaDataPack pack,
            ResourceEnvironment environment, long now) {
        ResourceContext ctx = ResourceContext.of(pack, state, evaluated, environment);
        Map<ResourceLocation, ResourceView> out = new LinkedHashMap<>();
        for (ResourceDefinition def : pack.resources().values()) {
            ResourceLocation id = IdConvert.toMc(def.id());
            out.put(id, switch (def) {
                case ResourceDefinition.Allocation a -> {
                    ResourceMath.AllocationStatus st = ResourceMath.allocation(a, ctx);
                    yield new ResourceView.Allocation(id, st.used(), st.max(), st.tier());
                }
                case ResourceDefinition.Pool p -> {
                    ResourceMath.PoolStatus st = ResourceMath.pool(p, ctx, now);
                    yield new ResourceView.Pool(id, st.current(), st.max(), st.netRatePerTick());
                }
            });
        }
        Map<ResourceLocation, ResourceHud.Rule> hud = new LinkedHashMap<>();
        ResourceHud.rules(pack, state, evaluated).forEach((id, rule) -> hud.put(IdConvert.toMc(id), rule));
        return new OwnerResources(now, out, hud);
    }

    /**
     * The views at {@code now}. A pool with a stored record on {@code state} advances at its net rate; one without
     * stays at its initial value until the server first writes it, exactly as on the server.
     */
    public Map<ResourceLocation, ResourceView> at(BodyState state, long now) {
        Map<ResourceLocation, ResourceView> out = new LinkedHashMap<>();
        views.forEach((id, view) -> out.put(id, view instanceof ResourceView.Pool pool
                && state.resources().containsKey(IdConvert.toCore(id)) ? advance(pool, now - worldTime) : view));
        return Collections.unmodifiableMap(out);
    }

    private static ResourceView.Pool advance(ResourceView.Pool pool, long elapsed) {
        ResourceMath.PoolStatus st = ResourceMath.advance(
                new ResourceMath.PoolStatus(pool.current(), pool.max(), pool.netRatePerTick()), elapsed);
        return new ResourceView.Pool(pool.id(), st.current(), st.max(), st.netRatePerTick());
    }

    public ResourceHud.Rule rule(ResourceLocation id) {
        return hud.getOrDefault(id, ResourceHud.Rule.NEVER);
    }

    private static final IntFunction<ResourceHud.Rule> RULES = ByIdMap.continuous(ResourceHud.Rule::ordinal,
            ResourceHud.Rule.values(), ByIdMap.OutOfBoundsStrategy.ZERO);
    private static final StreamCodec<ByteBuf, Optional<String>> TIER = ByteBufCodecs.optional(ByteBufCodecs.STRING_UTF8);

    public static final StreamCodec<ByteBuf, OwnerResources> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public OwnerResources decode(ByteBuf buf) {
            long worldTime = buf.readLong();
            int size = ByteBufCodecs.VAR_INT.decode(buf);
            Map<ResourceLocation, ResourceView> views = new LinkedHashMap<>();
            Map<ResourceLocation, ResourceHud.Rule> hud = new LinkedHashMap<>();
            for (int i = 0; i < size; i++) {
                byte kind = buf.readByte();
                ResourceLocation id = ResourceLocation.STREAM_CODEC.decode(buf);
                hud.put(id, RULES.apply(buf.readByte()));
                views.put(id, switch (kind) {
                    case POOL -> new ResourceView.Pool(id, buf.readDouble(), buf.readDouble(), buf.readDouble());
                    case ALLOCATION -> new ResourceView.Allocation(id, buf.readDouble(), buf.readDouble(),
                            TIER.decode(buf));
                    default -> throw new IllegalArgumentException("Unknown resource view kind " + kind);
                });
            }
            return new OwnerResources(worldTime, views, hud);
        }

        @Override
        public void encode(ByteBuf buf, OwnerResources value) {
            buf.writeLong(value.worldTime());
            ByteBufCodecs.VAR_INT.encode(buf, value.views().size());
            value.views().forEach((id, view) -> {
                switch (view) {
                    case ResourceView.Pool pool -> {
                        buf.writeByte(POOL);
                        ResourceLocation.STREAM_CODEC.encode(buf, id);
                        buf.writeByte(value.rule(id).ordinal());
                        buf.writeDouble(pool.current());
                        buf.writeDouble(pool.max());
                        buf.writeDouble(pool.netRatePerTick());
                    }
                    case ResourceView.Allocation allocation -> {
                        buf.writeByte(ALLOCATION);
                        ResourceLocation.STREAM_CODEC.encode(buf, id);
                        buf.writeByte(value.rule(id).ordinal());
                        buf.writeDouble(allocation.used());
                        buf.writeDouble(allocation.max());
                        TIER.encode(buf, allocation.tier());
                    }
                }
            });
        }
    };
}
