package io.github.danielosipov.anatomica.core.death;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.body.BodyClock;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.CorePartState;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.body.OriginRecord;
import io.github.danielosipov.anatomica.core.body.PartRecord;
import io.github.danielosipov.anatomica.core.body.PoolResourceRecord;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.ModelSections;
import io.github.danielosipov.anatomica.core.deficit.VitalParts;
import io.github.danielosipov.anatomica.core.implant.ImplantCarry;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import io.github.danielosipov.anatomica.core.implant.SlotAddress;
import io.github.danielosipov.anatomica.core.procedure.ItemPayload;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.DoubleSupplier;

/**
 * Routes a body on death (Spec 16.1): which implants stay, drop, vanish, or move into the corpse, and what the
 * respawned holder and the corpse are left with.
 *
 * <p>Rules: implants with an unknown definition always stay (their mod may return, Spec 15.1). An implant whose host
 * slot belongs to a leaving implant leaves with it. Markers and permanent missing parts always survive. Without
 * {@code keepInventory} the respawned body is natural apart from those and kept replacements, and its natural parts go
 * into the corpse only — they are never dropped as items. Disabled states and grace timers are cleared. Finally, the
 * missing parts a {@code vital} deficit needs are restored regardless of {@code keepInventory} and {@code permanent}
 * ({@link VitalParts#restore}); a kept replacement that would leave a vital rule active leaves like an implant routed
 * {@code corpse}.
 */
public final class DeathRouter {
    private DeathRouter() {}

    /**
     * The {@code on_death} routing of every installed implant with a known definition. {@code model/death.json} decides
     * which of the two applies; a failed {@code chance} is {@code destroy}.
     *
     * @param random rolls in {@code [0, 1)}, one per implant with a chance below 1
     */
    public static Map<UUID, DeathRouting> defaults(BodyState state, AnatomicaDataPack pack, boolean keepInventory,
            DoubleSupplier random) {
        boolean keepsImplants = pack.model(ModelSections.DEATH).keepsImplants(keepInventory);
        Map<UUID, DeathRouting> out = new LinkedHashMap<>();
        for (ImplantInstanceRecord inst : state.implants().values()) {
            pack.implant(inst).ifPresent(def -> out.put(inst.instanceId(), def.onDeath().entry(keepsImplants).roll(random)));
        }
        return out;
    }

    /**
     * @param routing the routing per known implant (missing entries take the definition's {@code on_death}
     *        without rolling its chance)
     * @param corpseEnabled whether corpses are enabled ({@code corpse.json})
     * @param voidDeath whether the holder died in the Void: no corpse and no drops
     * @param ownerId the holder, for evaluating the respawned body
     * @param clock the holder's clocks at death, for the state dropped implants carry
     */
    public static DeathOutcome route(BodyState state, AnatomicaDataPack pack, Map<UUID, DeathRouting> routing,
            boolean keepInventory, boolean corpseEnabled, boolean voidDeath, UUID ownerId, BodyClock clock) {
        Objects.requireNonNull(ownerId, "ownerId");
        Objects.requireNonNull(clock, "clock");
        DeathOutcome outcome = build(state, pack, routing, keepInventory, corpseEnabled, voidDeath, ownerId, clock);
        // A kept replacement that leaves a vital rule active leaves the body as without keepInventory, in schema
        // order and only where that clears a vital rule; the natural part then comes back (death loop, Spec 16.1).
        Map<UUID, DeathRouting> requested = new LinkedHashMap<>(routing);
        for (AnatomicaId partId : pack.schema().parts().keySet()) {
            Set<AnatomicaId> vital = VitalParts.activeVitalRules(outcome.respawnBody(), pack, ownerId);
            if (vital.isEmpty()) {
                break;
            }
            Optional<UUID> kept = keptReplacement(outcome.respawnBody(), partId);
            if (kept.isEmpty()) {
                continue;
            }
            Map<UUID, DeathRouting> tentativeRouting = new LinkedHashMap<>(requested);
            tentativeRouting.put(kept.get(), DeathRouting.CORPSE);
            DeathOutcome tentative = build(state, pack, tentativeRouting, keepInventory, corpseEnabled, voidDeath,
                    ownerId, clock);
            Set<AnatomicaId> after = VitalParts.activeVitalRules(tentative.respawnBody(), pack, ownerId);
            if (vital.containsAll(after) && after.size() < vital.size()) {
                requested = tentativeRouting;
                outcome = tentative;
            }
        }
        return outcome;
    }

    /** {@link #defaults} for a mob: there is no respawn, so always the routing without {@code keepInventory}. */
    public static Map<UUID, DeathRouting> mobDefaults(BodyState state, AnatomicaDataPack pack, DoubleSupplier random) {
        Map<UUID, DeathRouting> out = new LinkedHashMap<>();
        for (ImplantInstanceRecord inst : state.implants().values()) {
            pack.implant(inst).ifPresent(def -> out.put(inst.instanceId(), def.onDeath().noKeepInventory().roll(random)));
        }
        return out;
    }

    /**
     * The implants a dying mob drops (Spec 16.1). Mobs leave no corpse, so {@code corpse} drops too. A kept implant is
     * lost with the mob, and natural parts never drop.
     *
     * @param routing the routing of every implant with a known definition ({@link #mobDefaults})
     */
    public static List<ItemPayload> mobDrops(BodyState state, AnatomicaDataPack pack, Map<UUID, DeathRouting> routing,
            BodyClock clock) {
        Map<UUID, DeathRouting> effective = new LinkedHashMap<>(routing);
        followHosts(state, effective);
        List<ItemPayload> drops = new ArrayList<>();
        for (ImplantInstanceRecord inst : state.implants().values()) {
            DeathRouting r = effective.get(inst.instanceId());
            if (r == DeathRouting.DROP || r == DeathRouting.CORPSE) {
                drops.add(dropped(inst.withInactiveReasons(Map.of()), pack, clock));
            }
        }
        return drops;
    }

    private static ItemPayload dropped(ImplantInstanceRecord inst, AnatomicaDataPack pack, BodyClock clock) {
        return new ItemPayload.Implant(inst.implantId(), inst.variant(), inst.origin(), inst.storedItem(),
                ImplantCarry.capture(inst, pack, clock));
    }

    private static Optional<UUID> keptReplacement(BodyState respawn, AnatomicaId partId) {
        PartRecord part = respawn.parts().get(partId);
        return part == null || part.state() != CorePartState.REPLACED ? Optional.empty()
                : part.replacementInstanceId().filter(respawn.implants()::containsKey);
    }

    private static DeathOutcome build(BodyState state, AnatomicaDataPack pack, Map<UUID, DeathRouting> routing,
            boolean keepInventory, boolean corpseEnabled, boolean voidDeath, UUID ownerId, BodyClock clock) {
        Map<UUID, DeathRouting> effective = effectiveRouting(state, pack, routing, keepInventory);
        boolean corpse = corpseEnabled && !voidDeath;
        effective.replaceAll((id, r) -> {
            if (voidDeath && (r == DeathRouting.DROP || r == DeathRouting.CORPSE)) {
                return DeathRouting.DESTROY;
            }
            return !corpse && r == DeathRouting.CORPSE ? DeathRouting.DROP : r;
        });

        List<ItemPayload> drops = new ArrayList<>();
        Map<UUID, ImplantInstanceRecord> respawnImplants = new LinkedHashMap<>();
        Map<UUID, ImplantInstanceRecord> corpseImplants = new LinkedHashMap<>();
        for (ImplantInstanceRecord inst : state.implants().values()) {
            ImplantInstanceRecord cleared = inst.withInactiveReasons(Map.of());
            DeathRouting r = effective.get(inst.instanceId());
            if (r == null || r == DeathRouting.KEEP) {
                respawnImplants.put(inst.instanceId(), cleared);
            } else if (r == DeathRouting.CORPSE) {
                corpseImplants.put(inst.instanceId(), cleared);
            } else if (r == DeathRouting.DROP) {
                drops.add(dropped(cleared, pack, clock));
            }
        }

        BodyState respawn = new BodyState(state.formatVersion(),
                respawnParts(state, respawnImplants, keepInventory), state.markers(), respawnImplants,
                state.lastProcedureWorldTime(), state.lastProcedurePlayTime(),
                keepInventory ? respawnResources(state, pack) : Map.of(), Map.of());
        // No respawn may start inside a vital deficit (death loop, Spec 16.1).
        respawn = VitalParts.restore(respawn, pack, ownerId);

        Optional<BodyState> corpseBody = Optional.empty();
        boolean contents = false;
        if (corpse) {
            Map<AnatomicaId, PartRecord> parts = corpseParts(state, pack, corpseImplants, keepInventory);
            contents = !corpseImplants.isEmpty() || hasNaturalPart(pack, parts);
            corpseBody = Optional.of(new BodyState(state.formatVersion(), parts, Map.of(), corpseImplants,
                    state.lastProcedureWorldTime(), state.lastProcedurePlayTime(), Map.of(), Map.of()));
        }
        return new DeathOutcome(respawn, corpseBody, drops, effective, contents);
    }

    /**
     * Kept pools, except those that could not power an implant: they restart at their initial value. With an empty pool
     * the implant would lose its power again at once, and a vital one would start the next grace timer (death loop).
     */
    private static Map<AnatomicaId, PoolResourceRecord> respawnResources(BodyState state, AnatomicaDataPack pack) {
        Map<AnatomicaId, PoolResourceRecord> out = new LinkedHashMap<>(state.resources());
        for (ImplantInstanceRecord inst : state.implants().values()) {
            if (inst.inactiveReasons().containsKey(CoreIds.UNPOWERED_REASON)) {
                pack.implant(inst).flatMap(ImplantDefinition::upkeep).ifPresent(upkeep -> out.remove(upkeep.resource()));
            }
        }
        return out;
    }

    private static Map<UUID, DeathRouting> effectiveRouting(BodyState state, AnatomicaDataPack pack,
            Map<UUID, DeathRouting> routing, boolean keepInventory) {
        boolean keepsImplants = pack.model(ModelSections.DEATH).keepsImplants(keepInventory);
        Map<UUID, DeathRouting> effective = new LinkedHashMap<>();
        for (ImplantInstanceRecord inst : state.implants().values()) {
            Optional<ImplantDefinition> def = pack.implant(inst);
            if (def.isPresent()) {
                effective.put(inst.instanceId(),
                        routing.getOrDefault(inst.instanceId(), def.get().onDeath().entry(keepsImplants).route()));
            }
        }
        followHosts(state, effective);
        return effective;
    }

    /** A kept implant in a slot of a leaving host leaves with the host; chains resolve to a fixpoint. */
    private static void followHosts(BodyState state, Map<UUID, DeathRouting> effective) {
        boolean changed = true;
        while (changed) {
            changed = false;
            for (ImplantInstanceRecord inst : state.implants().values()) {
                DeathRouting own = effective.get(inst.instanceId());
                if (own != DeathRouting.KEEP) {
                    continue;
                }
                Optional<UUID> host = host(inst);
                DeathRouting hostRouting = host.map(effective::get).orElse(null);
                if (hostRouting != null && hostRouting != DeathRouting.KEEP) {
                    effective.put(inst.instanceId(), hostRouting);
                    changed = true;
                }
            }
        }
    }

    private static Optional<UUID> host(ImplantInstanceRecord inst) {
        try {
            return SlotAddress.parse(inst.slotAddress()) instanceof SlotAddress.ImplantSlot slot
                    ? Optional.of(slot.hostInstanceId()) : Optional.empty();
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    private static Map<AnatomicaId, PartRecord> respawnParts(BodyState state, Map<UUID, ImplantInstanceRecord> kept,
            boolean keepInventory) {
        Map<AnatomicaId, PartRecord> out = new LinkedHashMap<>();
        for (Map.Entry<AnatomicaId, PartRecord> entry : state.parts().entrySet()) {
            PartRecord part = entry.getValue();
            PartRecord next;
            if (part.state() == CorePartState.REPLACED && stays(part, state, kept)) {
                next = part;
            } else if (keepInventory) {
                next = part.state() == CorePartState.REPLACED
                        ? new PartRecord(CorePartState.MISSING, OriginRecord.SELF, Optional.empty(), part.markers())
                        : part;
            } else {
                boolean permanentMissing = part.state() == CorePartState.MISSING
                        && part.markers().containsKey(CoreIds.PERMANENT_MARKER);
                next = new PartRecord(permanentMissing ? CorePartState.MISSING : CorePartState.NATURAL,
                        OriginRecord.SELF, Optional.empty(), part.markers());
            }
            if (!next.isDefaultNatural()) {
                out.put(entry.getKey(), next);
            }
        }
        return out;
    }

    /** A replacement stays if its instance stays (kept or unknown) or its record is gone already. */
    private static boolean stays(PartRecord part, BodyState state, Map<UUID, ImplantInstanceRecord> kept) {
        UUID id = part.replacementInstanceId().orElse(null);
        return id != null && state.implants().containsKey(id) && kept.containsKey(id);
    }

    private static Map<AnatomicaId, PartRecord> corpseParts(BodyState state, AnatomicaDataPack pack,
            Map<UUID, ImplantInstanceRecord> corpseImplants, boolean keepInventory) {
        Map<AnatomicaId, PartRecord> out = new LinkedHashMap<>();
        for (AnatomicaId partId : pack.schema().parts().keySet()) {
            PartRecord part = state.parts().getOrDefault(partId, PartRecord.DEFAULT_NATURAL);
            boolean inCorpse = switch (part.state()) {
                case REPLACED -> part.replacementInstanceId().map(corpseImplants::containsKey).orElse(false);
                case NATURAL -> !keepInventory;
                case MISSING -> false;
            };
            PartRecord next = inCorpse ? part
                    : new PartRecord(CorePartState.MISSING, OriginRecord.SELF, Optional.empty(), part.markers());
            if (!next.isDefaultNatural()) {
                out.put(partId, next);
            }
        }
        return out;
    }

    private static boolean hasNaturalPart(AnatomicaDataPack pack, Map<AnatomicaId, PartRecord> parts) {
        for (AnatomicaId partId : pack.schema().parts().keySet()) {
            PartRecord part = parts.getOrDefault(partId, PartRecord.DEFAULT_NATURAL);
            if (part.state() == CorePartState.NATURAL) {
                return true;
            }
        }
        return false;
    }
}
