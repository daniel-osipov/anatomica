package io.github.danielosipov.anatomica.internal.storage;

import io.github.danielosipov.anatomica.api.AnatomicaApiProvider;
import io.github.danielosipov.anatomica.api.body.BodyView;
import io.github.danielosipov.anatomica.api.body.Functions;
import io.github.danielosipov.anatomica.api.decay.FreshnessApi;
import io.github.danielosipov.anatomica.api.mob.MobBodyService;
import io.github.danielosipov.anatomica.core.data.ModelSections;
import io.github.danielosipov.anatomica.core.deficit.DeficitConsequence.Side;
import io.github.danielosipov.anatomica.core.deficit.DeficitProfile;
import io.github.danielosipov.anatomica.core.view.SightCover;
import io.github.danielosipov.anatomica.internal.body.BodyHolders;
import io.github.danielosipov.anatomica.internal.decay.FreshnessServiceImpl;
import io.github.danielosipov.anatomica.api.body.ImplantInstance;
import io.github.danielosipov.anatomica.api.body.PartOrigin;
import io.github.danielosipov.anatomica.api.body.PartState;
import io.github.danielosipov.anatomica.api.body.PartView;
import io.github.danielosipov.anatomica.api.body.SlotAddress;
import io.github.danielosipov.anatomica.api.body.SlotInfo;
import io.github.danielosipov.anatomica.api.body.VisibleImplant;
import io.github.danielosipov.anatomica.api.item.ItemService;
import io.github.danielosipov.anatomica.api.notification.NotificationService;
import io.github.danielosipov.anatomica.api.procedure.ProcedureService;
import io.github.danielosipov.anatomica.core.resource.ResourceEnvironment;
import io.github.danielosipov.anatomica.internal.mob.MobBodyServiceImpl;
import io.github.danielosipov.anatomica.internal.network.AnatomicaNetwork;
import io.github.danielosipov.anatomica.internal.network.NotificationPayload;
import io.github.danielosipov.anatomica.internal.runtime.ResourceEnvironments;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.body.BodyAppearance;
import io.github.danielosipov.anatomica.core.body.BodyRuntime.ViewSnapshot;
import io.github.danielosipov.anatomica.core.body.CorePartState;
import io.github.danielosipov.anatomica.core.body.EvaluatedBody;
import io.github.danielosipov.anatomica.core.body.EvaluatedPart;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.body.ImplantKind;
import io.github.danielosipov.anatomica.core.body.OriginRecord;
import io.github.danielosipov.anatomica.core.body.VisibleImplantAppearance;
import io.github.danielosipov.anatomica.core.body.VisiblePartAppearance;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.inspection.InspectionServiceImpl;
import io.github.danielosipov.anatomica.internal.content.ItemServiceImpl;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import io.github.danielosipov.anatomica.internal.procedure.ProcedureServiceImpl;
import io.github.danielosipov.anatomica.api.runtime.Hotkey;
import io.github.danielosipov.anatomica.api.runtime.AbilityInfo;
import io.github.danielosipov.anatomica.api.runtime.ClockType;
import io.github.danielosipov.anatomica.api.runtime.MaturationView;
import io.github.danielosipov.anatomica.api.runtime.ResourceView;
import io.github.danielosipov.anatomica.api.runtime.RuntimeService;
import io.github.danielosipov.anatomica.core.ability.AbilityActivation;
import io.github.danielosipov.anatomica.core.ability.Toggles;
import io.github.danielosipov.anatomica.core.ability.AbilityInput;
import io.github.danielosipov.anatomica.core.body.BodyClock;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.condition.ConditionContext;
import io.github.danielosipov.anatomica.core.maturation.MaturationMath;
import io.github.danielosipov.anatomica.core.time.ClockKind;
import io.github.danielosipov.anatomica.internal.runtime.RuntimeClocks;
import io.github.danielosipov.anatomica.internal.runtime.RuntimeServiceImpl;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import io.github.danielosipov.anatomica.api.corpse.CorpseService;
import io.github.danielosipov.anatomica.api.inspection.InspectionService;
import io.github.danielosipov.anatomica.internal.corpse.CorpseEntity;
import io.github.danielosipov.anatomica.internal.corpse.CorpseServiceImpl;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Pure {@link AnatomicaApiProvider} adapter projecting {@link ViewSnapshot} into {@link BodyView}.
 */
public final class BodyApiImpl implements AnatomicaApiProvider {

    @Override
    public Optional<BodyView> body(Entity entity) {
        Objects.requireNonNull(entity, "entity");
        if (!BodyHolders.hasBody(entity)) {
            return Optional.empty();
        }
        boolean client = entity.level().isClientSide();
        return Optional.of(switch (AnatomicaRuntime.body().readView(entity)) {
            case ViewSnapshot.Full full -> fullView(full.evaluated(), full.state().implants().values(),
                    AnatomicaRuntime.body().dataPack(client), runtimeInputs(entity, full.state()));
            case ViewSnapshot.AppearanceOnly app -> new AppearanceBodyView(app.ownerId(), app.appearance());
        });
    }

    private static RuntimeInputs runtimeInputs(Entity holder, BodyState state) {
        return switch (holder) {
            case CorpseEntity corpse -> RuntimeInputs.server(state, corpse.bodyClock(), ResourceEnvironment.NONE);
            case LivingEntity living when BodyHolders.isActive(living) -> RuntimeInputs.server(state,
                    RuntimeClocks.of(living), ResourceEnvironments.of(living));
            case Player player -> RuntimeInputs.client(state, RuntimeClocks.client(player),
                    player.getData(BodyAttachments.OWNER_RESOURCES));
            default -> RuntimeInputs.none();
        };
    }

    @Override
    public InspectionService inspection() {
        return InspectionServiceImpl.INSTANCE;
    }

    @Override
    public NotificationService notifications() {
        return (player, notification) -> AnatomicaNetwork.sendIfSupported(player, new NotificationPayload(notification));
    }

    @Override
    public CorpseService corpses() {
        return CorpseServiceImpl.INSTANCE;
    }

    @Override
    public MobBodyService mobBodies() {
        return MobBodyServiceImpl.INSTANCE;
    }

    @Override
    public ProcedureService procedures() {
        return ProcedureServiceImpl.INSTANCE;
    }

    @Override
    public ItemService items() {
        return ItemServiceImpl.INSTANCE;
    }

    @Override
    public FreshnessApi.Service freshness() {
        return FreshnessServiceImpl.INSTANCE;
    }

    @Override
    public RuntimeService runtime() {
        return RuntimeServiceImpl.INSTANCE;
    }

    /**
     * Runtime data a full view projects beyond anatomy.
     *
     * @param state the stored body, if the view has one (resources, maturation)
     * @param clock the holder's clocks (cooldowns, maturation, pools)
     * @param serverSide whether resources are computed here and maturation is available (server only: both need
     *        server-only data or {@code play_time})
     * @param environment the holder's side of resource math (server only)
     * @param ownerResources on a client, the owner's resources from the last owner sync
     */
    public record RuntimeInputs(
            Optional<BodyState> state,
            BodyClock clock,
            boolean serverSide,
            ResourceEnvironment environment,
            OwnerResources ownerResources,
            long lastProcedureWorldTime,
            long lastProcedurePlayTime
    ) {
        /** No runtime data: clocks at 0, no resources or maturation. */
        public static RuntimeInputs none() {
            return new RuntimeInputs(Optional.empty(), ConditionContext.Time.ZERO.clock(), false,
                    ResourceEnvironment.NONE, OwnerResources.NONE, 0L, 0L);
        }

        public static RuntimeInputs server(BodyState state, BodyClock clock, ResourceEnvironment environment) {
            return new RuntimeInputs(Optional.of(state), clock, true, environment, OwnerResources.NONE,
                    state.lastProcedureWorldTime(), state.lastProcedurePlayTime());
        }

        public static RuntimeInputs client(BodyState state, BodyClock clock, OwnerResources ownerResources) {
            return new RuntimeInputs(Optional.of(state), clock, false, ResourceEnvironment.NONE, ownerResources,
                    state.lastProcedureWorldTime(), state.lastProcedurePlayTime());
        }

        /** The clocks a condition is evaluated with, without stored runtime data. */
        public static RuntimeInputs of(ConditionContext.Time time) {
            return new RuntimeInputs(Optional.empty(), time.clock(), false, ResourceEnvironment.NONE,
                    OwnerResources.NONE,
                    time.lastProcedureWorldTime(), time.lastProcedurePlayTime());
        }
    }

    /**
     * Full view over an evaluated body and its raw implant instances (also used for simulated bodies).
     */
    public static BodyView fullView(
            EvaluatedBody evaluated,
            Collection<ImplantInstanceRecord> instances,
            AnatomicaDataPack pack
    ) {
        return fullView(evaluated, instances, pack, RuntimeInputs.none());
    }

    public static BodyView fullView(
            EvaluatedBody evaluated,
            Collection<ImplantInstanceRecord> instances,
            AnatomicaDataPack pack,
            RuntimeInputs runtime
    ) {
        return new FullBodyView(evaluated, instances, pack, runtime);
    }

    private static PartState toApiState(CorePartState state) {
        return switch (state) {
            case NATURAL -> PartState.NATURAL;
            case MISSING -> PartState.MISSING;
            case REPLACED -> PartState.REPLACED;
        };
    }

    private static PartOrigin toApiOrigin(OriginRecord origin) {
        return switch (origin) {
            case OriginRecord.Self ignored -> PartOrigin.SELF;
            case OriginRecord.Player(var uuid, var name) -> new PartOrigin.PlayerOrigin(uuid, name);
            case OriginRecord.Mob(var entityTypeId) -> new PartOrigin.MobOrigin(IdConvert.toMc(entityTypeId));
        };
    }

    private static final class FullBodyView implements BodyView {
        private final EvaluatedBody evaluated;
        private final Map<ResourceLocation, PartView> parts;
        private final Set<ResourceLocation> functions;
        private final Set<ResourceLocation> deficits;
        private final Set<ResourceLocation> markers;
        private final List<ImplantInstance> implants;
        private final Map<SlotAddress, SlotInfo> slots;
        private final AnatomicaDataPack pack;
        private final RuntimeInputs runtime;
        private final Map<UUID, ImplantInstanceRecord> records = new LinkedHashMap<>();

        FullBodyView(EvaluatedBody evaluated, Collection<ImplantInstanceRecord> instances, AnatomicaDataPack pack,
                RuntimeInputs runtime) {
            this.evaluated = evaluated;
            this.pack = pack;
            this.runtime = runtime;
            instances.forEach(inst -> records.put(inst.instanceId(), inst));
            List<ImplantInstance> implantList = new ArrayList<>();
            Map<String, UUID> occupants = new LinkedHashMap<>();
            for (ImplantInstanceRecord inst : instances) {
                occupants.put(inst.slotAddress(), inst.instanceId());
                SlotAddress address;
                try {
                    address = SlotAddress.parse(inst.slotAddress());
                } catch (IllegalArgumentException ex) {
                    continue;
                }
                implantList.add(new ImplantInstance(
                        inst.instanceId(),
                        IdConvert.toMc(inst.implantId()),
                        inst.variant(),
                        inst.kind() == ImplantKind.REPLACEMENT
                                ? io.github.danielosipov.anatomica.api.body.ImplantKind.REPLACEMENT
                                : io.github.danielosipov.anatomica.api.body.ImplantKind.EXTENSION,
                        address,
                        inst.origin().map(BodyApiImpl::toApiOrigin),
                        convertIds(pack.tagsOf(inst)),
                        pack.implants().containsKey(inst.implantId()),
                        evaluated.activeInstanceIds().contains(inst.instanceId()),
                        convertIds(inst.inactiveReasons().keySet()),
                        inst.disabledUntilWorldTime(),
                        inst.installedWorldTime(),
                        inst.installedPlayTime()
                ));
            }
            this.implants = List.copyOf(implantList);
            Map<SlotAddress, SlotInfo> slotMap = new LinkedHashMap<>();
            evaluated.availableSlots().forEach((coreAddress, slot) -> {
                SlotAddress address = SlotAddress.parse(coreAddress.toString());
                slotMap.put(address, new SlotInfo(
                        address,
                        slot.category().map(IdConvert::toMc),
                        Optional.ofNullable(occupants.get(coreAddress.toString()))));
            });
            this.slots = Collections.unmodifiableMap(slotMap);
            Map<ResourceLocation, PartView> partMap = new LinkedHashMap<>();
            for (EvaluatedPart part : evaluated.parts().values()) {
                ResourceLocation partId = IdConvert.toMc(part.partId());
                partMap.put(partId, new PartView(
                        partId,
                        toApiState(part.state()),
                        part.origin().map(BodyApiImpl::toApiOrigin),
                        part.replacementId().map(IdConvert::toMc),
                        part.replacementInstanceId(),
                        convertIds(part.markers())
                ));
            }
            this.parts = Collections.unmodifiableMap(partMap);
            this.functions = convertIds(evaluated.functions());
            this.deficits = convertIds(evaluated.activeDeficits());
            this.markers = convertIds(evaluated.markers());
        }

        @Override
        public Optional<PartView> part(ResourceLocation partId) {
            Objects.requireNonNull(partId, "partId");
            return Optional.ofNullable(parts.get(partId));
        }

        @Override
        public Map<ResourceLocation, PartView> parts() {
            return parts;
        }

        @Override
        public boolean hasFunction(ResourceLocation functionId) {
            Objects.requireNonNull(functionId, "functionId");
            return functions.contains(functionId);
        }

        @Override
        public Set<ResourceLocation> functions() {
            return functions;
        }

        @Override
        public Set<ResourceLocation> activeDeficits() {
            return deficits;
        }

        @Override
        public Map<ResourceLocation, Integer> graceTimers() {
            Map<ResourceLocation, Integer> out = new LinkedHashMap<>();
            runtime.state().ifPresent(state -> state.graceTimers().forEach((id, ticks) -> out.put(IdConvert.toMc(id), ticks)));
            return Collections.unmodifiableMap(out);
        }

        @Override
        public Set<ResourceLocation> markers() {
            return markers;
        }

        @Override
        public boolean isUnmodified(Set<ResourceLocation> ignoredMarkers) {
            Objects.requireNonNull(ignoredMarkers, "ignoredMarkers");
            Set<AnatomicaId> coreIgnored = new LinkedHashSet<>(ignoredMarkers.size());
            for (ResourceLocation id : ignoredMarkers) {
                coreIgnored.add(IdConvert.toCore(id));
            }
            return evaluated.isUnmodified(coreIgnored);
        }

        @Override
        public List<ImplantInstance> implants() {
            return implants;
        }

        @Override
        public boolean isSkinless() {
            return evaluated.appearance().skinless();
        }

        @Override
        public List<VisibleImplant> visibleImplants() {
            return toApiVisible(evaluated.appearance());
        }

        @Override
        public boolean isSightCovered(ResourceLocation sight) {
            Objects.requireNonNull(sight, "sight");
            return sight.equals(Functions.LEFT_SIGHT) && sightCover().covers(Side.LEFT)
                    || sight.equals(Functions.RIGHT_SIGHT) && sightCover().covers(Side.RIGHT);
        }

        @Override
        public boolean isBlind() {
            return sightCover().withLost(DeficitProfile.of(pack.deficits(), evaluated).sightLoss(),
                    pack.model(ModelSections.SIGHT)).isBlind();
        }

        private SightCover sightCover() {
            return SightCover.of(pack, records, evaluated);
        }

        @Override
        public Map<SlotAddress, SlotInfo> slots() {
            return slots;
        }

        @Override
        public boolean isAppearanceOnly() {
            return false;
        }

        @Override
        public Map<ResourceLocation, ResourceView> resources() {
            if (runtime.state().isEmpty()) {
                return Map.of();
            }
            BodyState state = runtime.state().get();
            long now = runtime.clock().worldTime();
            return runtime.serverSide() ? OwnerResources.of(state, evaluated, pack, runtime.environment(), now).views()
                    : runtime.ownerResources().at(state, now);
        }

        @Override
        public Map<String, MaturationView> maturation(UUID instanceId) {
            Objects.requireNonNull(instanceId, "instanceId");
            ImplantInstanceRecord inst = records.get(instanceId);
            if (!runtime.serverSide() || inst == null) {
                return Map.of();
            }
            Map<String, MaturationView> out = new LinkedHashMap<>();
            pack.implant(inst).ifPresent(def -> def.maturation().forEach((counter, m) -> {
                long elapsed = MaturationMath.elapsed(m, MaturationMath.recordOf(inst, counter), runtime.clock());
                out.put(counter, new MaturationView(counter,
                        m.clock() == ClockKind.WORLD_TIME ? ClockType.WORLD_TIME : ClockType.PLAY_TIME,
                        elapsed, m.duration(), MaturationMath.stage(m, elapsed), m.stages().size()));
            }));
            return Collections.unmodifiableMap(out);
        }

        @Override
        public List<AbilityInfo> abilities(UUID instanceId) {
            Objects.requireNonNull(instanceId, "instanceId");
            ImplantInstanceRecord inst = records.get(instanceId);
            if (inst == null) {
                return List.of();
            }
            long now = runtime.clock().worldTime();
            List<AbilityInfo> out = new ArrayList<>();
            pack.implant(inst).ifPresent(def -> def.abilities().values().forEach(ability -> {
                Map<ResourceLocation, Double> costs = new LinkedHashMap<>();
                ability.costs().forEach((res, amount) -> costs.put(IdConvert.toMc(res), amount));
                out.add(new AbilityInfo(IdConvert.toMc(ability.id()), toApiInput(ability.input()),
                        ability.cooldownTicks(), costs,
                        AbilityActivation.cooldownRemaining(inst, ability.id(), now),
                        ability.isToggle() ? Optional.of(Toggles.isOn(inst, ability)) : Optional.empty()));
            }));
            return List.copyOf(out);
        }

        @Override
        public Map<ResourceLocation, Hotkey> hotkeys(UUID instanceId) {
            Objects.requireNonNull(instanceId, "instanceId");
            ImplantInstanceRecord inst = records.get(instanceId);
            if (inst == null) {
                return Map.of();
            }
            Map<ResourceLocation, Hotkey> out = new LinkedHashMap<>();
            inst.hotkeys().forEach((ability, key) -> out.put(IdConvert.toMc(ability), IdConvert.toApi(key)));
            return Collections.unmodifiableMap(out);
        }

        @Override
        public long lastProcedureWorldTime() {
            return runtime.lastProcedureWorldTime();
        }

        @Override
        public long lastProcedurePlayTime() {
            return runtime.lastProcedurePlayTime();
        }
    }

    public static io.github.danielosipov.anatomica.api.runtime.AbilityInput toApiInput(AbilityInput input) {
        return switch (input) {
            case KEYBIND -> io.github.danielosipov.anatomica.api.runtime.AbilityInput.KEYBIND;
            case MID_AIR_JUMP -> io.github.danielosipov.anatomica.api.runtime.AbilityInput.MID_AIR_JUMP;
            case ATTACK -> io.github.danielosipov.anatomica.api.runtime.AbilityInput.ATTACK;
            case DOUBLE_SNEAK -> io.github.danielosipov.anatomica.api.runtime.AbilityInput.DOUBLE_SNEAK;
        };
    }

    private static List<VisibleImplant> toApiVisible(BodyAppearance appearance) {
        List<VisibleImplant> out = new ArrayList<>(appearance.visibleImplants().size());
        for (VisibleImplantAppearance vis : appearance.visibleImplants()) {
            out.add(new VisibleImplant(IdConvert.toMc(vis.implantId()), vis.variant(), IdConvert.toMc(vis.hostPartId()),
                    vis.slotId(), vis.inactive()));
        }
        return List.copyOf(out);
    }

    private static final class AppearanceBodyView implements BodyView {
        private final UUID ownerId;
        private final Map<ResourceLocation, PartView> parts;
        private final List<VisibleImplant> visibleImplants;
        private final boolean skinless;

        AppearanceBodyView(UUID ownerId, BodyAppearance appearance) {
            this.ownerId = ownerId;
            this.visibleImplants = toApiVisible(appearance);
            this.skinless = appearance.skinless();
            Map<ResourceLocation, PartView> partMap = new LinkedHashMap<>();
            for (Map.Entry<AnatomicaId, VisiblePartAppearance> entry : appearance.visibleParts().entrySet()) {
                ResourceLocation partId = IdConvert.toMc(entry.getKey());
                VisiblePartAppearance vis = entry.getValue();
                partMap.put(partId, new PartView(
                        partId,
                        toApiState(vis.state()),
                        vis.state() == CorePartState.MISSING ? Optional.empty() : Optional.of(toApiOrigin(vis.origin())),
                        vis.replacementId().map(IdConvert::toMc),
                        Optional.empty(),
                        Set.of()
                ));
            }
            this.parts = Collections.unmodifiableMap(partMap);
        }

        @Override
        public Optional<PartView> part(ResourceLocation partId) {
            Objects.requireNonNull(partId, "partId");
            return Optional.ofNullable(parts.get(partId));
        }

        @Override
        public Map<ResourceLocation, PartView> parts() {
            return parts;
        }

        @Override
        public boolean hasFunction(ResourceLocation functionId) {
            Objects.requireNonNull(functionId, "functionId");
            return false;
        }

        @Override
        public Set<ResourceLocation> functions() {
            return Set.of();
        }

        @Override
        public Set<ResourceLocation> activeDeficits() {
            return Set.of();
        }

        @Override
        public Set<ResourceLocation> markers() {
            return Set.of();
        }

        @Override
        public boolean isUnmodified(Set<ResourceLocation> ignoredMarkers) {
            Objects.requireNonNull(ignoredMarkers, "ignoredMarkers");
            if (skinless || !visibleImplants.isEmpty()) {
                return false;
            }
            for (PartView pv : parts.values()) {
                if (pv.state() != PartState.NATURAL) {
                    return false;
                }
                if (pv.origin().isPresent() && !pv.origin().get().isSelfFor(ownerId)) {
                    return false;
                }
            }
            return true;
        }

        @Override
        public List<ImplantInstance> implants() {
            return List.of();
        }

        @Override
        public boolean isSkinless() {
            return skinless;
        }

        @Override
        public List<VisibleImplant> visibleImplants() {
            return visibleImplants;
        }

        @Override
        public Map<SlotAddress, SlotInfo> slots() {
            return Map.of();
        }

        @Override
        public boolean isAppearanceOnly() {
            return true;
        }
    }

    private static Set<ResourceLocation> convertIds(Set<AnatomicaId> ids) {
        Set<ResourceLocation> out = new LinkedHashSet<>(ids.size());
        for (AnatomicaId id : ids) {
            out.add(IdConvert.toMc(id));
        }
        return Collections.unmodifiableSet(out);
    }
}
