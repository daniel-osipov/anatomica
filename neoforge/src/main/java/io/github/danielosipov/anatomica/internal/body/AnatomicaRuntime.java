package io.github.danielosipov.anatomica.internal.body;

import io.github.danielosipov.anatomica.core.body.BodyAppearance;
import io.github.danielosipov.anatomica.core.body.BodyChange;
import io.github.danielosipov.anatomica.core.body.BodyRuntime;
import io.github.danielosipov.anatomica.core.body.BodyRuntimePort;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.effect.EffectBlock;
import io.github.danielosipov.anatomica.core.effect.EffectPlan;
import io.github.danielosipov.anatomica.internal.deficit.BodyChangeObserver;
import io.github.danielosipov.anatomica.internal.deficit.DeficitEnforcement;
import io.github.danielosipov.anatomica.internal.inspection.InspectedBodies;
import io.github.danielosipov.anatomica.internal.inspection.InspectionServiceImpl;
import io.github.danielosipov.anatomica.internal.network.AnatomicaNetwork;
import io.github.danielosipov.anatomica.internal.runtime.EffectReconciler;
import io.github.danielosipov.anatomica.internal.storage.BodyAttachments;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

/**
 * Runtime singleton hosting the deep {@link BodyRuntime} backed by NeoForge Data Attachments and packets.
 */
public final class AnatomicaRuntime {
    private static final BodyRuntime<Entity> BODY = new BodyRuntime<>(new NeoForgeBodyPort());

    private AnatomicaRuntime() {}

    public static BodyRuntime<Entity> body() {
        return BODY;
    }

    private static final class NeoForgeBodyPort implements BodyRuntimePort<Entity> {
        @Override
        public UUID ownerId(Entity holder) {
            return holder.getUUID();
        }

        @Override
        public boolean isClientSide(Entity holder) {
            return holder.level().isClientSide();
        }

        @Override
        public boolean isLocalPlayer(Entity holder) {
            return holder instanceof Player player && player.isLocalPlayer();
        }

        @Override
        public BodyState readBody(Entity holder) {
            return BodyHolders.state(holder);
        }

        @Override
        public void writeBody(Entity holder, BodyState state) {
            holder.setData(BodyAttachments.BODY, state);
        }

        @Override
        public Optional<BodyAppearance> readClientAppearance(Entity holder) {
            return holder.getExistingData(BodyAttachments.CLIENT_APPEARANCE).flatMap(Function.identity());
        }

        @Override
        public void writeClientAppearance(Entity holder, Optional<BodyAppearance> appearance) {
            if (holder instanceof Mob && appearance.equals(
                    Optional.of(BodyAppearance.naturalDefault(BODY.dataPack(true).schema())))) {
                holder.removeData(BodyAttachments.CLIENT_APPEARANCE);
            } else {
                holder.setData(BodyAttachments.CLIENT_APPEARANCE, appearance);
            }
        }

        @Override
        public Optional<BodyState> readInspectedBody(Entity holder) {
            return holder.level().isClientSide()
                    ? InspectedBodies.get(holder.getId()).map(InspectedBodies.Inspected::state)
                    : Optional.empty();
        }

        @Override
        public void refreshHolder(Entity holder, BodyChange change) {
            if (holder instanceof Player player) {
                LeglessLocomotionHandler.refreshPlayer(player);
                EffectReconciler.reconcile(player);
            }
            if (holder instanceof ServerPlayer serverPlayer) {
                DeficitEnforcement.refresh(serverPlayer);
                BodyChangeObserver.post(serverPlayer, change);
            } else if (holder instanceof Mob mob && BodyHolders.isActive(mob)) {
                mob.refreshDimensions();
                EffectReconciler.reconcile(mob);
                BodyChangeObserver.post(mob, change);
            }
        }

        @Override
        public List<EffectBlock.Conceal> concealments(Entity holder) {
            if (holder instanceof LivingEntity living) {
                return EffectReconciler.plan(living).conceals();
            }
            // A corpse has no environment to check requirements against, so its concealment stays on.
            return EffectPlan.of(BODY.serverDataPack(), holder.getUUID(), readBody(holder)).conceals();
        }

        @Override
        public void refreshDimensionsOnly(Entity holder) {
            holder.refreshDimensions();
        }

        @Override
        public void sendOwnerBody(Entity holder, BodyState state) {
            if (holder instanceof ServerPlayer serverPlayer) {
                AnatomicaNetwork.sendOwnerBody(serverPlayer, state);
            }
            InspectionServiceImpl.INSTANCE.onBodySynced(holder, state);
        }

        @Override
        public void sendAppearanceToTrackers(Entity holder, BodyAppearance appearance) {
            if (!holder.level().isClientSide()) {
                AnatomicaNetwork.sendAppearanceToTrackers(holder, appearance);
            }
        }

        @Override
        public void sendAppearanceToWatcher(Entity watcher, Entity target, BodyAppearance appearance) {
            if (watcher instanceof ServerPlayer serverWatcher) {
                AnatomicaNetwork.sendAppearanceToWatcher(serverWatcher, target.getId(), appearance);
            }
        }
    }
}
