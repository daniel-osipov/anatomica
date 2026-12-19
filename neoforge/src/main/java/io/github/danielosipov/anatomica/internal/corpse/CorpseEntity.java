package io.github.danielosipov.anatomica.internal.corpse;

import io.github.danielosipov.anatomica.core.body.BodyClock;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.corpse.CorpseClock;
import io.github.danielosipov.anatomica.core.corpse.CorpseLifecycle;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.ModelSections;
import io.github.danielosipov.anatomica.api.procedure.ProcedureEvent;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.procedure.ProcedureServiceImpl;
import io.github.danielosipov.anatomica.internal.runtime.RuntimeClocks;
import io.github.danielosipov.anatomica.internal.storage.BodyAttachments;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * A dead player's body (Spec 16.2, Spike 5). It holds the routed body as the normal body attachment, so procedures
 * work on it like on a player, plus loose items such as partial drops. It is invulnerable, and checks its lifetime
 * lazily: on its poll interval while loaded, which also covers the first tick after a chunk loads.
 *
 * <p>Corpse time: the body ages at the clock's decay rate, and {@code play_time} stays frozen at the moment of death.
 */
public final class CorpseEntity extends Entity {
    private static final EntityDataAccessor<Optional<UUID>> DATA_OWNER =
            SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<String> DATA_OWNER_NAME =
            SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.STRING);

    private long createdWorldTime;
    private long frozenPlayTime;
    private CorpseClock clock = CorpseClock.start(0L);
    private final List<ItemStack> items = new ArrayList<>();

    public CorpseEntity(EntityType<? extends CorpseEntity> type, Level level) {
        super(type, level);
        this.blocksBuilding = false;
    }

    /** A corpse for {@code owner} at its position, holding {@code body} and {@code loose} items. */
    public static CorpseEntity create(ServerLevel level, Player owner, BodyState body, List<ItemStack> loose) {
        CorpseEntity corpse = new CorpseEntity(CorpseContent.CORPSE.get(), level);
        corpse.moveTo(owner.getX(), owner.getY(), owner.getZ(), owner.getYRot(), 0.0F);
        corpse.entityData.set(DATA_OWNER, Optional.of(owner.getUUID()));
        corpse.entityData.set(DATA_OWNER_NAME, owner.getGameProfile().getName());
        long now = RuntimeClocks.worldTime(level.getServer());
        corpse.createdWorldTime = now;
        corpse.clock = CorpseClock.start(now);
        corpse.frozenPlayTime = owner instanceof ServerPlayer sp
                ? RuntimeClocks.of(sp).playTime() : 0L;
        loose.forEach(stack -> corpse.items.add(stack.copy()));
        corpse.setData(BodyAttachments.BODY, body);
        return corpse;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_OWNER, Optional.empty());
        builder.define(DATA_OWNER_NAME, "");
    }

    public Optional<UUID> owner() {
        return entityData.get(DATA_OWNER);
    }

    public String ownerName() {
        return entityData.get(DATA_OWNER_NAME);
    }

    public long createdWorldTime() {
        return createdWorldTime;
    }

    public CorpseClock clock() {
        return clock;
    }

    /** The clocks procedures on this corpse see: real {@code world_time}, frozen {@code play_time}. */
    public BodyClock bodyClock() {
        return BodyClock.fixed(worldTime(), frozenPlayTime);
    }

    public void setDecayRate(double rate) {
        clock = clock.withRate(rate, worldTime());
    }

    public List<ItemStack> items() {
        return items.stream().map(ItemStack::copy).toList();
    }

    private long worldTime() {
        return level().getServer() != null ? RuntimeClocks.worldTime(level().getServer()) : level().getGameTime();
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        return true;
    }

    @Override
    public boolean fireImmune() {
        return true;
    }

    @Override
    public boolean isPickable() {
        return true;
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide()) {
            long interval = AnatomicaRuntime.body().serverDataPack().model(ModelSections.RUNTIME).pollIntervalTicks();
            if (tickCount == 1 || tickCount % interval == 0) {
                evaluateLifecycle();
            }
        }
    }

    /** Despawns when the lifetime has run out (loose items drop) or nothing harvestable is left. */
    public void evaluateLifecycle() {
        if (isRemoved()) {
            return;
        }
        AnatomicaDataPack pack = AnatomicaRuntime.body().serverDataPack();
        long now = worldTime();
        if (clock.expired(pack.corpse().maxLifetimeTicks(), now)) {
            items.forEach(this::spawnAtLocation);
            items.clear();
            discard();
        } else if (items.isEmpty() && !CorpseLifecycle.hasHarvestable(getData(BodyAttachments.BODY), pack, clock, now)) {
            discard();
        }
    }

    /** A corpse that disappears (despawn, {@code corpse clear}) ends procedures on it, like a patient's death. */
    @Override
    public void remove(RemovalReason reason) {
        super.remove(reason);
        if (!level().isClientSide() && reason.shouldDestroy()) {
            ProcedureServiceImpl.INSTANCE.abortForPatient(getUUID(), ProcedureEvent.Abort.Reason.PATIENT_DIED);
        }
    }

    /** Hands loose items to the interacting player; the body itself is harvested through procedures. */
    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (items.isEmpty()) {
            return InteractionResult.PASS;
        }
        if (!level().isClientSide()) {
            for (ItemStack stack : items) {
                if (!player.getInventory().add(stack)) {
                    player.drop(stack, false);
                }
            }
            items.clear();
            evaluateLifecycle();
        }
        return InteractionResult.sidedSuccess(level().isClientSide());
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.hasUUID("owner")) {
            entityData.set(DATA_OWNER, Optional.of(tag.getUUID("owner")));
        }
        entityData.set(DATA_OWNER_NAME, tag.getString("owner_name"));
        createdWorldTime = tag.getLong("created_world_time");
        frozenPlayTime = tag.getLong("play_time");
        CompoundTag c = tag.getCompound("clock");
        clock = new CorpseClock(c.getLong("aged"), c.contains("rate") ? c.getDouble("rate") : CorpseClock.start(0L).decayRate(), c.getLong("last"));
        items.clear();
        ListTag list = tag.getList("items", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            ItemStack.parse(registryAccess(), list.getCompound(i)).ifPresent(items::add);
        }
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        owner().ifPresent(uuid -> tag.putUUID("owner", uuid));
        tag.putString("owner_name", ownerName());
        tag.putLong("created_world_time", createdWorldTime);
        tag.putLong("play_time", frozenPlayTime);
        CompoundTag c = new CompoundTag();
        c.putLong("aged", clock.agedTicks());
        c.putDouble("rate", clock.decayRate());
        c.putLong("last", clock.lastUpdated());
        tag.put("clock", c);
        ListTag list = new ListTag();
        for (ItemStack stack : items) {
            list.add(stack.save(registryAccess()));
        }
        tag.put("items", list);
    }
}
