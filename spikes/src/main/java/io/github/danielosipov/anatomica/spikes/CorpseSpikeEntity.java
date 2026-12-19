package io.github.danielosipov.anatomica.spikes;

import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/**
 * Spike 5: Invulnerable lying corpse entity with synced dead-player profile,
 * missing-parts mask, and lazy world_time lifetime/empty auto-despawn.
 */
public class CorpseSpikeEntity extends Entity {
    private static final EntityDataAccessor<Optional<UUID>> DATA_OWNER_UUID =
            SynchedEntityData.defineId(CorpseSpikeEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<String> DATA_OWNER_NAME =
            SynchedEntityData.defineId(CorpseSpikeEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Integer> DATA_MISSING_MASK =
            SynchedEntityData.defineId(CorpseSpikeEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> DATA_CREATED_TIME =
            SynchedEntityData.defineId(CorpseSpikeEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Long> DATA_MAX_LIFETIME =
            SynchedEntityData.defineId(CorpseSpikeEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Boolean> DATA_COOLED =
            SynchedEntityData.defineId(CorpseSpikeEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_REMAINING_CONTENTS =
            SynchedEntityData.defineId(CorpseSpikeEntity.class, EntityDataSerializers.INT);

    public CorpseSpikeEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.blocksBuilding = false;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_OWNER_UUID, Optional.empty());
        builder.define(DATA_OWNER_NAME, "Unknown");
        builder.define(DATA_MISSING_MASK, 0);
        builder.define(DATA_CREATED_TIME, 0L);
        builder.define(DATA_MAX_LIFETIME, 72000L);
        builder.define(DATA_COOLED, false);
        builder.define(DATA_REMAINING_CONTENTS, 1);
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
        if (!this.level().isClientSide()) {
            evaluateLifecycle(this.level().getGameTime());
        }
    }

    public void evaluateLifecycle(long nowWorldTime) {
        if (getRemainingContents() <= 0) {
            this.discard();
            return;
        }
        long max = getMaxLifetimeTicks();
        if (!isCooled() && max > 0L && (nowWorldTime - getCreatedWorldTime()) >= max) {
            this.discard();
        }
    }

    public Optional<UUID> getOwnerUuid() { return this.entityData.get(DATA_OWNER_UUID); }
    public String getOwnerName() { return this.entityData.get(DATA_OWNER_NAME); }
    public int getMissingMask() { return this.entityData.get(DATA_MISSING_MASK); }
    public long getCreatedWorldTime() { return this.entityData.get(DATA_CREATED_TIME); }
    public long getMaxLifetimeTicks() { return this.entityData.get(DATA_MAX_LIFETIME); }
    public boolean isCooled() { return this.entityData.get(DATA_COOLED); }
    public int getRemainingContents() { return this.entityData.get(DATA_REMAINING_CONTENTS); }

    public void setOwner(UUID uuid, String name) {
        this.entityData.set(DATA_OWNER_UUID, Optional.of(uuid));
        this.entityData.set(DATA_OWNER_NAME, name);
    }

    public void setMissingMask(int mask) { this.entityData.set(DATA_MISSING_MASK, mask); }
    public void setCreatedWorldTime(long time) { this.entityData.set(DATA_CREATED_TIME, time); }
    public void setMaxLifetimeTicks(long ticks) { this.entityData.set(DATA_MAX_LIFETIME, ticks); }
    public void setCooled(boolean cooled) { this.entityData.set(DATA_COOLED, cooled); }
    public void setRemainingContents(int count) { this.entityData.set(DATA_REMAINING_CONTENTS, count); }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.hasUUID("OwnerUuid")) {
            this.entityData.set(DATA_OWNER_UUID, Optional.of(tag.getUUID("OwnerUuid")));
        }
        if (tag.contains("OwnerName")) {
            this.entityData.set(DATA_OWNER_NAME, tag.getString("OwnerName"));
        }
        this.entityData.set(DATA_MISSING_MASK, tag.getInt("MissingMask"));
        this.entityData.set(DATA_CREATED_TIME, tag.getLong("CreatedWorldTime"));
        this.entityData.set(DATA_MAX_LIFETIME, tag.contains("MaxLifetime") ? tag.getLong("MaxLifetime") : 72000L);
        this.entityData.set(DATA_COOLED, tag.getBoolean("Cooled"));
        this.entityData.set(DATA_REMAINING_CONTENTS, tag.contains("RemainingContents") ? tag.getInt("RemainingContents") : 1);
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        getOwnerUuid().ifPresent(uuid -> tag.putUUID("OwnerUuid", uuid));
        tag.putString("OwnerName", getOwnerName());
        tag.putInt("MissingMask", getMissingMask());
        tag.putLong("CreatedWorldTime", getCreatedWorldTime());
        tag.putLong("MaxLifetime", getMaxLifetimeTicks());
        tag.putBoolean("Cooled", isCooled());
        tag.putInt("RemainingContents", getRemainingContents());
    }
}
