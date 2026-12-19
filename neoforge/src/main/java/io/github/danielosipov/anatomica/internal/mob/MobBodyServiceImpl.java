package io.github.danielosipov.anatomica.internal.mob;

import io.github.danielosipov.anatomica.api.body.SlotAddress;
import io.github.danielosipov.anatomica.api.mob.MobBodyAssignEvent;
import io.github.danielosipov.anatomica.api.mob.MobBodyService;
import io.github.danielosipov.anatomica.api.mob.MobLoadout;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.loadout.ImplantEntry;
import io.github.danielosipov.anatomica.core.loadout.Loadout;
import io.github.danielosipov.anatomica.core.loadout.LoadoutApplier;
import io.github.danielosipov.anatomica.core.loadout.LoadoutRoll;
import io.github.danielosipov.anatomica.core.loadout.MobLoadoutDefinition;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.body.BodyHolders;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import io.github.danielosipov.anatomica.internal.runtime.RuntimeClocks;
import io.github.danielosipov.anatomica.internal.runtime.RuntimeTicker;
import io.github.danielosipov.anatomica.internal.storage.BodyAttachments;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.neoforged.neoforge.common.NeoForge;

/** Assigns and removes mob bodies (Spec 4.1). Besides death routing the only writer of a body without a procedure. */
public final class MobBodyServiceImpl implements MobBodyService {
    public static final MobBodyServiceImpl INSTANCE = new MobBodyServiceImpl();
    public static final TagKey<EntityType<?>> HUMANOID_MOBS = TagKey.create(Registries.ENTITY_TYPE,
            ResourceLocation.fromNamespaceAndPath(AnatomicaMod.MOD_ID, "humanoid_mobs"));

    private MobBodyServiceImpl() {}

    @Override
    public boolean supports(Entity entity) {
        return entity instanceof Mob && entity.getType().is(HUMANOID_MOBS);
    }

    @Override
    public boolean assign(Mob mob, MobLoadout loadout) {
        Objects.requireNonNull(loadout, "loadout");
        requireSupported(mob);
        return assign(mob, loadout, Optional.empty());
    }

    @Override
    public boolean assignFrom(Mob mob, ResourceLocation loadoutId) {
        Objects.requireNonNull(loadoutId, "loadoutId");
        requireSupported(mob);
        MobLoadoutDefinition def = AnatomicaRuntime.body().serverDataPack().mobLoadouts()
                .get(IdConvert.toCore(loadoutId));
        if (def == null) {
            throw new IllegalArgumentException("Unknown mob loadout '" + loadoutId + "'");
        }
        return assign(mob, toApi(LoadoutRoll.rollSet(def, mob.getRandom()::nextDouble)), Optional.empty());
    }

    @Override
    public boolean clear(Mob mob) {
        requireServer(mob);
        mob.removeData(BodyAttachments.PENDING_LOADOUT);
        if (!BodyHolders.isActive(mob)) {
            return false;
        }
        // Committing a natural body first takes every modifier off and tells the clients.
        AnatomicaRuntime.body().commitBody(mob, BodyState.empty());
        mob.removeData(BodyAttachments.BODY);
        RuntimeTicker.forget(mob);
        return true;
    }

    boolean assign(Mob mob, MobLoadout loadout, Optional<MobSpawnType> spawnType) {
        if (loadout.isEmpty()) {
            return false;
        }
        MobBodyAssignEvent event = NeoForge.EVENT_BUS.post(new MobBodyAssignEvent(mob, spawnType, loadout));
        if (event.isCanceled()) {
            return false;
        }
        BodyState body = LoadoutApplier.apply(AnatomicaRuntime.body().serverDataPack(), mob.getUUID(),
                toCore(event.loadout()), RuntimeClocks.of(mob), UUID::randomUUID,
                reason -> AnatomicaMod.LOGGER.debug("Loadout of {}: {}", mob, reason));
        if (body.equals(BodyState.empty())) {
            return false;
        }
        give(mob, body);
        return true;
    }

    /** Stores {@code body}, which replaces any loadout still to be rolled. A mob at full health stays at full health. */
    void give(Mob mob, BodyState body) {
        mob.removeData(BodyAttachments.PENDING_LOADOUT);
        float before = mob.getHealth();
        boolean fullHealth = before >= mob.getMaxHealth();
        AnatomicaRuntime.body().commitBody(mob, body);
        // Listeners and, in the poll, hooks may hurt or kill the mob: never heal over that.
        if (fullHealth && mob.getHealth() >= Math.min(before, mob.getMaxHealth())) {
            mob.setHealth(mob.getMaxHealth());
        }
        RuntimeTicker.poll(mob);
        if (!mob.isAddedToLevel()) {
            RuntimeTicker.forget(mob); // it may never join, and only leaving the level cleans up
        }
    }

    static MobLoadout toApi(Loadout loadout) {
        MobLoadout.Builder builder = MobLoadout.builder();
        loadout.missing().forEach(part -> builder.missing(IdConvert.toMc(part)));
        loadout.implants().forEach(entry -> builder.implant(new MobLoadout.Implant(IdConvert.toMc(entry.implantId()),
                entry.variant(), entry.part().map(IdConvert::toMc),
                entry.slot().map(slot -> new SlotAddress.PartSlot(IdConvert.toMc(slot.partId()), slot.slotId())))));
        return builder.build();
    }

    private static Loadout toCore(MobLoadout loadout) {
        Set<AnatomicaId> missing = new LinkedHashSet<>();
        loadout.missingParts().forEach(part -> missing.add(IdConvert.toCore(part)));
        return new Loadout(missing, loadout.implants().stream().map(implant -> new ImplantEntry(
                IdConvert.toCore(implant.implantId()), implant.variant(), implant.part().map(IdConvert::toCore),
                implant.slot().map(slot -> new io.github.danielosipov.anatomica.core.implant.SlotAddress.PartSlot(
                        IdConvert.toCore(slot.partId()), slot.slotId())))).toList());
    }

    private void requireSupported(Mob mob) {
        requireServer(mob);
        if (!supports(mob)) {
            throw new IllegalArgumentException(mob.getType() + " is not in the entity type tag " + HUMANOID_MOBS.location());
        }
    }

    private static void requireServer(Mob mob) {
        if (Objects.requireNonNull(mob, "mob").level().isClientSide()) {
            throw new IllegalStateException("Mob bodies are assigned on the server only");
        }
    }
}
