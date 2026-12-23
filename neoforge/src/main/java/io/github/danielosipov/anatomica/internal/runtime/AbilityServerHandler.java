package io.github.danielosipov.anatomica.internal.runtime;

import io.github.danielosipov.anatomica.api.runtime.ActivationResult;
import io.github.danielosipov.anatomica.api.runtime.BindResult;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.ability.AbilityActivation;
import io.github.danielosipov.anatomica.core.ability.AbilityInput;
import io.github.danielosipov.anatomica.core.ability.HeldAbilities;
import io.github.danielosipov.anatomica.core.ability.Hotkey;
import io.github.danielosipov.anatomica.core.data.AbilityConfig;
import io.github.danielosipov.anatomica.core.data.ModelSections;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import io.github.danielosipov.anatomica.internal.network.AbilityPayloads;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/**
 * Server side of ability input (Spikes 9, 19): rate-limits and re-validates client packets, maps Vanilla inputs to
 * abilities, and detects double sneak from shift edges so it cannot be spoofed. Rejections are logged at debug
 * level and never throw.
 */
public final class AbilityServerHandler {
    private enum Kind { ACTIVATE, KEY, TRIGGER, HOTKEY }

    /** What a rate limit counts separately, so that one key can trigger several abilities in the same tick. */
    private record Limited(Kind kind, Object target) {}

    private record AbilityRef(UUID instanceId, AnatomicaId abilityId) {}

    private static final class Input {
        final Map<Limited, Long> last = new HashMap<>();
        final HeldAbilities held = new HeldAbilities();
        boolean wasShift;
        long lastShiftPress = Long.MIN_VALUE;
    }

    private static final Map<UUID, Input> INPUTS = new HashMap<>();

    private AbilityServerHandler() {}

    /** @param isHeld whether a key is down for it, so that {@link #onRelease} follows */
    public static void onActivate(ServerPlayer player, UUID instanceId, ResourceLocation abilityId, boolean isHeld) {
        if (!accept(player, Kind.ACTIVATE, instanceId, abilityId)) {
            return;
        }
        onRelease(player, abilityId, Optional.of(instanceId));
        ActivationResult result = isHeld ? hold(player, instanceId, abilityId, false)
                : RuntimeServiceImpl.INSTANCE.activateAbility(player, instanceId, abilityId);
        AnatomicaMod.LOGGER.debug("Ability {} of {} -> {}", abilityId, name(player), result);
    }

    /** A mod's key was pressed: the first implant that is ready answers. */
    public static void onActivateKey(ServerPlayer player, ResourceLocation abilityId) {
        AnatomicaId id = IdConvert.toCore(abilityId);
        List<AbilityActivation.Candidate> candidates = AbilityActivation.byInput(RuntimeServiceImpl.pack(),
                player.getUUID(), RuntimeServiceImpl.state(player), AbilityInput.KEYBIND);
        candidates.removeIf(candidate -> !candidate.abilityId().equals(id));
        if (candidates.isEmpty() || !accept(player, new Limited(Kind.KEY, id))) {
            return;
        }
        onRelease(player, abilityId, Optional.empty());
        for (AbilityActivation.Candidate candidate : candidates) {
            ActivationResult result = hold(player, candidate.instanceId(), abilityId, true);
            AnatomicaMod.LOGGER.debug("Key for ability {} of {} -> {}", abilityId, name(player), result);
            if (result == ActivationResult.SUCCESS) {
                return;
            }
        }
    }

    /**
     * A key went up. This is never rate-limited, because a lost release would leave the ability held; releasing what is
     * not held does nothing.
     *
     * @param instanceId the instance whose hotkey it was; empty for a mod's key
     */
    public static void onRelease(ServerPlayer player, ResourceLocation abilityId, Optional<UUID> instanceId) {
        Input input = INPUTS.get(player.getUUID());
        if (input != null) {
            release(player, input.held.release(IdConvert.toCore(abilityId), instanceId));
        }
    }

    private static ActivationResult hold(ServerPlayer player, UUID instanceId, ResourceLocation abilityId,
            boolean byKey) {
        boolean toggle = RuntimeServiceImpl.isToggle(player, instanceId, abilityId);
        ActivationResult result = RuntimeServiceImpl.INSTANCE.activate(player, instanceId, abilityId);
        if (result == ActivationResult.SUCCESS && !toggle) {
            INPUTS.computeIfAbsent(player.getUUID(), id -> new Input()).held
                    .press(new HeldAbilities.Held(instanceId, IdConvert.toCore(abilityId), byKey));
        }
        return result;
    }

    private static void release(ServerPlayer player, List<HeldAbilities.Held> released) {
        for (HeldAbilities.Held held : released) {
            RuntimeServiceImpl.INSTANCE.release(player, held.instanceId(), IdConvert.toMc(held.abilityId()));
        }
    }

    /** Lets go of what the player can no longer hold: everything when dead or spectating, and implants that stopped. */
    static void releaseLost(ServerPlayer player) {
        Input input = INPUTS.get(player.getUUID());
        if (input == null) {
            return;
        }
        boolean able = player.isAlive() && !player.isSpectator();
        release(player, input.held.releaseUnless(held ->
                able && AnatomicaRuntime.body().evaluate(player).isEffective(held.instanceId())));
    }

    public static void onTrigger(ServerPlayer player, int ordinal) {
        AbilityPayloads.Trigger[] values = AbilityPayloads.Trigger.values();
        if (ordinal < 0 || ordinal >= values.length || !accept(player, new Limited(Kind.TRIGGER, values[ordinal]))) {
            return;
        }
        switch (values[ordinal]) {
            case MID_AIR_JUMP -> {
                if (player.onGround() || player.getAbilities().flying || player.isInWater() || player.isPassenger()
                        || player.isFallFlying() || player.onClimbable()) {
                    AnatomicaMod.LOGGER.debug("Rejected mid-air jump from grounded {}", name(player));
                    return;
                }
                activateInput(player, AbilityInput.MID_AIR_JUMP);
            }
            case ATTACK -> activateInput(player, AbilityInput.ATTACK);
        }
    }

    public static void onAssignHotkey(ServerPlayer player, UUID instanceId, ResourceLocation abilityId,
            Optional<String> raw) {
        Optional<Hotkey> hotkey = raw.flatMap(Hotkey::tryParse);
        if (raw.isPresent() && hotkey.isEmpty()) {
            AnatomicaMod.LOGGER.debug("Rejected malformed hotkey '{}' from {}", raw.get(), name(player));
            return;
        }
        // The menu never sends these. On an item they would take the next owner's clicks.
        if (hotkey.filter(Hotkey::isMainMouseButton).isPresent()) {
            AnatomicaMod.LOGGER.debug("Rejected hotkey '{}' from {}", raw.get(), name(player));
            return;
        }
        if (!accept(player, Kind.HOTKEY, instanceId, abilityId)) {
            return;
        }
        BindResult result = RuntimeServiceImpl.INSTANCE.setHotkey(player, instanceId, abilityId,
                hotkey.map(IdConvert::toApi));
        AnatomicaMod.LOGGER.debug("Hotkey {} for {} of {} -> {}", raw.orElse("none"), abilityId, name(player), result);
    }

    /** Server-side double-sneak detection from shift rising edges. */
    static void onTick(ServerPlayer player, long now) {
        Input input = INPUTS.computeIfAbsent(player.getUUID(), id -> new Input());
        boolean shift = player.isShiftKeyDown();
        boolean rising = shift && !input.wasShift;
        input.wasShift = shift;
        if (!rising || player.isSpectator()) {
            return;
        }
        AbilityConfig config = RuntimeServiceImpl.pack().model(ModelSections.ABILITIES);
        boolean isDouble = input.lastShiftPress != Long.MIN_VALUE
                && now - input.lastShiftPress <= config.doubleSneakWindowTicks();
        input.lastShiftPress = isDouble ? Long.MIN_VALUE : now;
        if (isDouble) {
            activateInput(player, AbilityInput.DOUBLE_SNEAK);
        }
    }

    /** The player entity goes away, so it lets go of everything. */
    static void forget(ServerPlayer player) {
        Input input = INPUTS.remove(player.getUUID());
        if (input != null) {
            release(player, input.held.releaseUnless(held -> false));
        }
    }

    private static void activateInput(ServerPlayer player, AbilityInput input) {
        for (AbilityActivation.Candidate candidate : AbilityActivation.byInput(RuntimeServiceImpl.pack(),
                player.getUUID(), RuntimeServiceImpl.state(player), input)) {
            ActivationResult result = RuntimeServiceImpl.INSTANCE.activateAbility(player, candidate.instanceId(),
                    IdConvert.toMc(candidate.abilityId()));
            AnatomicaMod.LOGGER.debug("{} ability {} of {} -> {}", input, candidate.abilityId(), name(player), result);
        }
    }

    /** Also rejects anything that is not an ability or zoom of an installed implant. */
    private static boolean accept(ServerPlayer player, Kind kind, UUID instanceId, ResourceLocation abilityId) {
        AnatomicaId id = IdConvert.toCore(abilityId);
        boolean known = Optional.ofNullable(RuntimeServiceImpl.state(player).implants().get(instanceId))
                .flatMap(RuntimeServiceImpl.pack()::implant)
                .filter(def -> def.abilityAndZoomIds().contains(id)).isPresent();
        if (!known) {
            AnatomicaMod.LOGGER.debug("Rejected unknown ability {}/{} from {}", instanceId, abilityId, name(player));
            return false;
        }
        return accept(player, new Limited(kind, new AbilityRef(instanceId, id)));
    }

    /** Rejects dead or spectating players and repetitions faster than {@code min_activation_interval_ticks}. */
    private static boolean accept(ServerPlayer player, Limited limited) {
        if (player.isSpectator() || !player.isAlive()) {
            return false;
        }
        long now = RuntimeClocks.worldTime(player.server);
        int interval = RuntimeServiceImpl.pack().model(ModelSections.ABILITIES).minActivationIntervalTicks();
        Map<Limited, Long> last = INPUTS.computeIfAbsent(player.getUUID(), id -> new Input()).last;
        last.values().removeIf(tick -> now < tick || now - tick >= interval);
        if (last.putIfAbsent(limited, now) != null) {
            AnatomicaMod.LOGGER.debug("Rate-limited ability packet from {}", name(player));
            return false;
        }
        return true;
    }

    private static String name(ServerPlayer player) {
        return player.getGameProfile().getName();
    }
}
