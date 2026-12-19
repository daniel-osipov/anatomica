package io.github.danielosipov.anatomica.internal.content;

import io.github.danielosipov.anatomica.api.body.PartOrigin;
import io.github.danielosipov.anatomica.api.decay.FreshnessApi;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.body.OriginRecord;
import io.github.danielosipov.anatomica.core.corpse.CorpseLifecycle;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.procedure.ItemPayload;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.corpse.CorpseEntity;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import io.github.danielosipov.anatomica.internal.data.UnknownVariants;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * Translates between items and what one body stores of them. Both directions depend on the body: its owner's parts are
 * stored as the body's own ({@code SELF}), and parts leaving a corpse have aged with it (Spec 16.2).
 */
public final class BodyItems {
    private final Entity holder;
    private final UUID owner;
    private final String ownerName;

    private BodyItems(Entity holder, UUID owner, String ownerName) {
        this.holder = Objects.requireNonNull(holder, "holder");
        this.owner = Objects.requireNonNull(owner, "owner");
        this.ownerName = Objects.requireNonNull(ownerName, "ownerName");
    }

    /** For the body of a living holder. */
    public static BodyItems of(LivingEntity holder) {
        return new BodyItems(holder, holder.getUUID(), holder.getScoreboardName());
    }

    /** For the body of a dead player; empty if the corpse belongs to nobody. */
    public static Optional<BodyItems> of(CorpseEntity corpse) {
        return corpse.owner().map(owner -> new BodyItems(corpse, owner, corpse.ownerName()));
    }

    /** The player or mob the body belongs to. */
    public UUID owner() {
        return owner;
    }

    /** What the body stores of {@code stack}; empty if it is neither an implant nor a body part. */
    public Optional<ItemPayload> toPayload(ItemStack stack) {
        ItemServiceImpl items = ItemServiceImpl.INSTANCE;
        Optional<OriginRecord> origin = items.origin(stack).map(OriginCodecs::toCore);
        if (items.implantId(stack).isPresent()) {
            // The instance keeps the whole item, and the state it carries returns into the body (Spec 15.1).
            AnatomicaId implantId = IdConvert.toCore(items.implantId(stack).get());
            Optional<String> variant = items.implantVariant(stack);
            UnknownVariants.check(AnatomicaRuntime.body().serverDataPack(), implantId, variant);
            return Optional.of(new ItemPayload.Implant(implantId, variant, origin,
                    StoredItems.store(stack, holder.level().registryAccess()), StoredItems.carry(stack)));
        }
        if (items.bodyPartId(stack).isPresent()) {
            OriginRecord partOrigin = origin
                    .filter(o -> !(o instanceof OriginRecord.Player p && p.uuid().equals(owner)))
                    .orElse(OriginRecord.SELF);
            return Optional.of(new ItemPayload.NaturalPart(IdConvert.toCore(items.bodyPartId(stack).get()), partOrigin));
        }
        return Optional.empty();
    }

    /**
     * The item that leaves the body now. A part of the body's own records the owner as its origin. It decays from here
     * on, with only the freshness a corpse has left it.
     */
    public ItemStack toStack(ItemPayload payload) {
        ItemServiceImpl items = ItemServiceImpl.INSTANCE;
        ItemStack stack = switch (payload) {
            case ItemPayload.Implant implant -> {
                ItemStack implantStack = implant.item()
                        .flatMap(item -> StoredItems.restore(item, IdConvert.toMc(implant.implantId()),
                                holder.level().registryAccess()))
                        .orElseGet(() -> items.createImplant(IdConvert.toMc(implant.implantId()), implant.variant()));
                implant.origin().ifPresent(o -> items.setOrigin(implantStack, OriginCodecs.toApi(o)));
                StoredItems.putCarry(implantStack, implant.carry());
                yield implantStack;
            }
            case ItemPayload.NaturalPart part -> {
                PartOrigin origin = part.origin() instanceof OriginRecord.Self
                        ? new PartOrigin.PlayerOrigin(owner, Optional.of(ownerName))
                        : OriginCodecs.toApi(part.origin());
                yield items.createBodyPart(IdConvert.toMc(part.partId()), origin);
            }
            case ItemPayload.Item item -> BuiltInRegistries.ITEM.getOptional(IdConvert.toMc(item.itemId()))
                    .map(i -> new ItemStack(i, item.count()))
                    .orElseGet(() -> {
                        AnatomicaMod.LOGGER.warn("Extract output item '{}' does not exist", item.itemId());
                        return ItemStack.EMPTY;
                    });
        };
        freshness(payload).ifPresent(ticks -> FreshnessApi.attach(stack, ticks, false, holder.level().getGameTime()));
        return stack;
    }

    private OptionalLong freshness(ItemPayload payload) {
        AnatomicaDataPack pack = AnatomicaRuntime.body().serverDataPack();
        return holder instanceof CorpseEntity corpse
                ? CorpseLifecycle.remainingFreshness(pack, payload, corpse.clock(), corpse.bodyClock().worldTime())
                : pack.decayTicksFor(payload);
    }
}
