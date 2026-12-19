package io.github.danielosipov.anatomica.internal.client.ability;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.ability.AbilityActivation;
import io.github.danielosipov.anatomica.core.ability.AbilityDefinition;
import io.github.danielosipov.anatomica.core.ability.AbilityInput;
import io.github.danielosipov.anatomica.core.ability.Hotkey;
import io.github.danielosipov.anatomica.core.ability.Toggles;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.EvaluatedBody;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.effect.EffectBlock;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import io.github.danielosipov.anatomica.core.view.ViewPlan;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.client.AbilityClientInput;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import io.github.danielosipov.anatomica.internal.network.AbilityPayloads;
import io.github.danielosipov.anatomica.internal.storage.BodyAttachments;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** What the local player can trigger with a hotkey or from the radial menu: keybind abilities and zooms. */
public final class ClientAbilities {
    /** The ability or zoom {@code id} of {@code definition}, which is {@code instance}'s. */
    public record Entry(ImplantInstanceRecord instance, ImplantDefinition definition, AnatomicaId id) {
        public UUID instanceId() {
            return instance.instanceId();
        }

        /** Empty for a zoom. */
        public Optional<AbilityDefinition> ability() {
            return Optional.ofNullable(definition.abilities().get(id));
        }

        /** Empty for an ability. */
        public Optional<EffectBlock.Zoom> zoom() {
            return Optional.ofNullable(definition.zooms().get(id));
        }

        public Optional<Hotkey> hotkey() {
            return Optional.ofNullable(instance.hotkeys().get(id));
        }

        public boolean same(Entry other) {
            return other != null && other.instanceId().equals(instanceId()) && other.id().equals(id);
        }

        /** Whether a toggle or zoom is on; empty for a one-shot ability. */
        public Optional<Boolean> on() {
            return zoom().isPresent() ? Optional.of(ZoomController.isActive(instanceId(), id))
                    : ability().filter(AbilityDefinition::isToggle).map(a -> Toggles.isOn(instance, a));
        }

        /** Why it cannot be used, besides costs and cooldown; empty if it can. */
        public Set<AnatomicaId> inactiveReasons() {
            Set<AnatomicaId> out = new LinkedHashSet<>(instance.inactiveReasons().keySet());
            if (Toggles.isOff(definition, instance, Toggles.key(id))) {
                out.add(CoreIds.TOGGLED_OFF_REASON);
            }
            return out;
        }

        public long cooldownRemaining(long worldTime) {
            return AbilityActivation.cooldownRemaining(instance, id, worldTime);
        }

        /** The part of the cooldown still to wait, in [0, 1]. */
        public double cooldownFraction(long worldTime) {
            long total = ability().map(AbilityDefinition::cooldownTicks).orElse(0L);
            return total > 0L ? Math.min(1.0, (double) cooldownRemaining(worldTime) / total) : 0.0;
        }
    }

    private static EvaluatedBody plannedFor;
    private static AnatomicaDataPack plannedWith;
    private static ViewPlan plan = ViewPlan.NONE;

    private ClientAbilities() {}

    public static AnatomicaDataPack pack() {
        return AnatomicaRuntime.body().dataPack(true);
    }

    /** Entries of every attached implant that has any, one group per implant. */
    public static List<List<Entry>> groups(LocalPlayer player) {
        BodyState state = player.getData(BodyAttachments.BODY);
        Set<UUID> attached = AnatomicaRuntime.body().evaluate(player).activeInstanceIds();
        List<List<Entry>> groups = new ArrayList<>();
        for (ImplantInstanceRecord inst : state.implants().values()) {
            if (!attached.contains(inst.instanceId())) {
                continue;
            }
            List<Entry> group = new ArrayList<>();
            pack().implant(inst).ifPresent(def -> {
                def.abilities().forEach((id, ability) -> {
                    if (ability.input() == AbilityInput.KEYBIND) {
                        group.add(new Entry(inst, def, id));
                    }
                });
                def.zooms().keySet().forEach(id -> group.add(new Entry(inst, def, id)));
            });
            if (!group.isEmpty()) {
                groups.add(group);
            }
        }
        return groups;
    }

    /** FOV and usable zooms of the local player; recomputed only when the body or the data pack changed. */
    public static ViewPlan view(LocalPlayer player) {
        EvaluatedBody evaluated = AnatomicaRuntime.body().evaluate(player);
        if (evaluated != plannedFor || pack() != plannedWith) {
            plannedFor = evaluated;
            plannedWith = pack();
            plan = ViewPlan.of(plannedWith, player.getData(BodyAttachments.BODY), evaluated);
        }
        return plan;
    }

    /** Asks the server to activate an ability, or switches a zoom. */
    static void use(Entry entry) {
        if (entry.zoom().isPresent()) {
            ZoomController.toggle(entry);
        } else {
            send(new AbilityPayloads.Activate(entry.instanceId(), IdConvert.toMc(entry.id())));
        }
    }

    static void assign(Entry entry, Optional<Hotkey> hotkey) {
        send(new AbilityPayloads.AssignHotkey(entry.instanceId(), IdConvert.toMc(entry.id()),
                hotkey.map(Hotkey::toString)));
    }

    private static void send(CustomPacketPayload payload) {
        var connection = Minecraft.getInstance().getConnection();
        if (connection != null) {
            AbilityClientInput.send(connection, payload);
        }
    }
}
