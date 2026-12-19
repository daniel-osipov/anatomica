package io.github.danielosipov.anatomica.core.resource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.M3Fixtures;
import io.github.danielosipov.anatomica.core.TestDatapack;
import io.github.danielosipov.anatomica.core.TestFixtures;
import io.github.danielosipov.anatomica.core.ability.Toggles;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.body.ImplantKind;
import io.github.danielosipov.anatomica.core.body.PoolResourceRecord;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPackLoader;
import io.github.danielosipov.anatomica.core.data.BodySchemaJsonLoader.NamedJson;
import io.github.danielosipov.anatomica.core.data.ModelSections;
import io.github.danielosipov.anatomica.core.implant.ImplantCarry;
import io.github.danielosipov.anatomica.core.implant.SlotAddress;
import io.github.danielosipov.anatomica.core.runtime.InactiveMath;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** Power upkeep (Spec 6.2, 6.3) and attribute-based max (Spec 6); Spike 16. */
class PowerMathTest {
    static final UUID OWNER = UUID.fromString("11111111-1111-1111-1111-111111111111");
    static final AnatomicaId ENERGY = AnatomicaId.of("ex", "energy");
    static final AnatomicaId FUEL = AnatomicaId.of("ex", "fuel");
    static final AnatomicaId MOUNT = AnatomicaId.of("ex", "mount");
    static final AnatomicaId EMP = AnatomicaId.of("ex", "emp");
    static final AnatomicaId CHARGE = AnatomicaId.of("ex", "max_energy");
    static final ResourceEnvironment NONE = ResourceEnvironment.NONE;
    static final ResourceEnvironment FREE = new ResourceEnvironment(true, Map.of(), true);

    static final String ORGAN = "\"upkeep\":{\"resource\":\"ex:energy\",\"per_tick\":1,\"priority\":10,\"restart_above\":0.5}";
    static final String LAMP = "\"upkeep\":{\"resource\":\"ex:energy\",\"per_tick\":1,\"priority\":1,\"restart_above\":0.5}";
    static final String CHARGER = "\"resources\":{\"ex:energy\":{\"regen_per_tick\":1}}";

    static AnatomicaDataPack pack(Map<String, String> implants, Map<AnatomicaId, String> resources) {
        List<String> errors = new ArrayList<>();
        AnatomicaDataPack pack = load(implants, resources, errors);
        assertEquals(List.of(), errors);
        return pack;
    }

    static AnatomicaDataPack load(Map<String, String> implants, Map<AnatomicaId, String> resources, List<String> errors) {
        Map<AnatomicaId, NamedJson> files = new LinkedHashMap<>();
        implants.forEach((id, body) -> files.put(AnatomicaId.of("ex", id), TestFixtures.named("ex:" + id,
                "{\"kind\":\"extension\",\"slot_categories\":[\"ex:mount\"]" + (body.isEmpty() ? "" : "," + body) + "}")));
        Map<AnatomicaId, NamedJson> res = new LinkedHashMap<>();
        resources.forEach((id, json) -> res.put(id, TestFixtures.named(id.toString(), json)));
        String slots = "abcdefgh".chars().mapToObj(c -> "\"" + (char) c + "\":{\"category\":\"ex:mount\"}")
                .collect(Collectors.joining(","));
        return AnatomicaDataPackLoader.assemble(
                TestDatapack.withBundledBody()
                        .with("anatomica/body_patches", AnatomicaId.of("ex", "body_patch"),
                                "{\"parts\":{\"anatomica:torso\":{\"slots\":{" + slots + "}}}}")
                        .with("anatomica/slot_category", MOUNT, "{}")
                        .with("anatomica/implant", files)
                        .with("anatomica/resource", res),
                AnatomicaDataPack.builtInDefault(), AnatomicaDataPackLoader.Platform.BUILT_IN, errors::add, errors::add)
                .pack();
    }

    static AnatomicaDataPack simple() {
        return pack(Map.of("organ", ORGAN, "lamp", LAMP, "charger", CHARGER),
                Map.of(ENERGY, "{\"mode\":\"pool\",\"base_max\":20}"));
    }

    static UUID id(int n) {
        return new UUID(0L, n);
    }

    /** Implant {@code names[i]} in slot {@code i} with instance ID {@code i + 1}. */
    static BodyState body(double energy, String... names) {
        Map<UUID, ImplantInstanceRecord> out = new LinkedHashMap<>();
        for (int i = 0; i < names.length; i++) {
            out.put(id(i + 1), ImplantInstanceRecord.builder(id(i + 1), AnatomicaId.of("ex", names[i]),
                    ImplantKind.EXTENSION, new SlotAddress.PartSlot(CoreIds.TORSO, "" + (char) ('a' + i)).toString())
                    .build());
        }
        return BodyState.empty().withImplants(out).withResources(Map.of(ENERGY, new PoolResourceRecord(energy, 0L)));
    }

    static Set<UUID> unpowered(BodyState state) {
        return state.implants().values().stream()
                .filter(i -> i.inactiveReasons().containsKey(CoreIds.UNPOWERED_REASON))
                .map(ImplantInstanceRecord::instanceId).collect(Collectors.toCollection(TreeSet::new));
    }

    static double energy(BodyState state) {
        return state.resources().get(ENERGY).current();
    }

    @Test
    void upkeepDrainsThePoolUntilTheLowestPriorityIsShedExactlyAtZero() {
        AnatomicaDataPack pack = pack(Map.of("organ", ORGAN, "lamp", LAMP, "charger", CHARGER),
                Map.of(ENERGY, "{\"mode\":\"pool\",\"base_max\":20}"));
        BodyState body = body(10.0, "organ", "lamp", "charger");
        assertSame(body, PowerMath.settle(pack, OWNER, body, NONE, 9L).state(), "nothing to store before the next event");
        assertEquals(10L, PowerMath.settle(pack, OWNER, body, NONE, 9L).nextEvent());

        PowerMath.Result empty = PowerMath.settle(pack, OWNER, body, NONE, 10L);
        assertEquals(List.of(ENERGY), empty.depleted());
        assertEquals(Set.of(id(2)), unpowered(empty.state()), "the lamp goes first; the organ is covered by the charger");
        assertEquals(Long.MAX_VALUE, empty.nextEvent(), "net rate 0: the pool never recovers");
    }

    @Test
    void equalPrioritiesShedByInstanceIdAndOnlyWhatIsNeeded() {
        BodyState two = body(0.0, "lamp", "lamp", "charger");
        PowerMath.Result result = PowerMath.settle(simple(), OWNER, two, NONE, 1L);
        assertEquals(Set.of(id(1)), unpowered(result.state()));
        assertEquals(List.of(), result.depleted(), "the pool was already empty");
    }

    @Test
    void anUnpoweredImplantRestartsOnlyAtItsThreshold() {
        BodyState shed = PowerMath.settle(simple(), OWNER, body(0.0, "organ", "lamp"), NONE, 0L).state();
        assertEquals(Set.of(id(1), id(2)), unpowered(shed));
        BodyState low = shed.withResources(Map.of(ENERGY, new PoolResourceRecord(9.0, 0L)));
        assertEquals(Set.of(id(1), id(2)), unpowered(PowerMath.settle(simple(), OWNER, low, NONE, 0L).state()));
        BodyState enough = shed.withResources(Map.of(ENERGY, new PoolResourceRecord(10.0, 0L)));
        assertEquals(Set.of(), unpowered(PowerMath.settle(simple(), OWNER, enough, NONE, 0L).state()));
    }

    @Test
    void aFreshImplantStartsPoweredBelowTheThreshold() {
        assertEquals(Set.of(), unpowered(PowerMath.settle(simple(), OWNER, body(1.0, "organ"), NONE, 0L).state()));
    }

    @Test
    void theRestartThresholdDefaultsToTheModelConfig() {
        AnatomicaDataPack pack = pack(Map.of("organ", "\"upkeep\":{\"resource\":\"ex:energy\",\"per_tick\":1}"),
                Map.of(ENERGY, "{\"mode\":\"pool\",\"base_max\":100}"));
        double restart = pack.model(ModelSections.POWER).defaultRestartAbove() * 100.0;
        BodyState off = PowerMath.settle(pack, OWNER, body(0.0, "organ"), NONE, 0L).state();
        assertEquals(Set.of(id(1)), unpowered(off));
        for (double delta : new double[] {-0.5, 0.0}) {
            BodyState charged = off.withResources(Map.of(ENERGY, new PoolResourceRecord(restart + delta, 0L)));
            assertEquals(delta < 0.0, !unpowered(PowerMath.settle(pack, OWNER, charged, NONE, 0L).state()).isEmpty());
        }
    }

    @Test
    void sheddingSkipsAGeneratorThatGivesMoreThanItTakes() {
        AnatomicaDataPack pack = pack(Map.of("reactor", "\"resources\":{\"ex:energy\":{\"regen_per_tick\":3}},"
                        + "\"upkeep\":{\"resource\":\"ex:energy\",\"per_tick\":1,\"priority\":-5}", "organ",
                "\"upkeep\":{\"resource\":\"ex:energy\",\"per_tick\":3,\"priority\":9}"),
                Map.of(ENERGY, "{\"mode\":\"pool\",\"base_max\":20}"));
        assertEquals(Set.of(id(2)), unpowered(PowerMath.settle(pack, OWNER, body(0.0, "reactor", "organ"), NONE, 0L).state()));
    }

    @Test
    void drainingTogglesSwitchOffBeforeAnyUpkeepIsShed() {
        AnatomicaDataPack pack = pack(Map.of("organ", ORGAN, "charger", CHARGER, "torch",
                "\"effects\":{\"light\":{\"type\":\"anatomica:mob_effect\",\"effect\":\"minecraft:night_vision\"},"
                        + "\"glow\":{\"type\":\"anatomica:active_ability\",\"mode\":\"toggle\",\"initially\":\"on\","
                        + "\"controls\":[\"light\"],\"drain_per_tick\":{\"ex:energy\":1}}}"),
                Map.of(ENERGY, "{\"mode\":\"pool\",\"base_max\":20}"));
        PowerMath.Result result = PowerMath.settle(pack, OWNER, body(5.0, "organ", "charger", "torch"), NONE, 50L);
        assertEquals(List.of(new Toggles.Switched(id(3), AnatomicaId.of("ex", "glow"))), result.switchedOff());
        assertEquals(Set.of(), unpowered(result.state()));
        assertEquals(List.of(ENERGY), result.depleted());
    }

    @Test
    void aReasonThatEndsAtAnEmptyPoolLeavesTheImplantUnpowered() {
        BodyState state = InactiveMath.addReason(body(0.0, "organ"), id(1), EMP, 0L, OptionalLong.of(30L));
        assertEquals(30L, PowerMath.settle(simple(), OWNER, state, NONE, 10L).nextEvent());
        PowerMath.Result ended = PowerMath.settle(simple(), OWNER, state, NONE, 40L);
        assertEquals(List.of(new InactiveMath.Expiry(id(1), EMP, 30L)), ended.expired());
        assertEquals(Set.of(id(1)), unpowered(ended.state()));
    }

    @Test
    void freePowerConsumesNothingAndPowersEverythingOn() {
        BodyState shed = PowerMath.settle(simple(), OWNER, body(0.0, "organ", "lamp"), NONE, 0L).state();
        PowerMath.Result free = PowerMath.settle(simple(), OWNER, shed, FREE, 100L);
        assertEquals(Set.of(), unpowered(free.state()));
        assertEquals(List.of(), free.depleted());
        assertEquals(0.0, energy(free.state()));
        BodyState charging = PowerMath.settle(simple(), OWNER, body(5.0, "organ", "charger"), FREE, 3L).state();
        ResourceContext ctx = ResourceContext.of(simple(), OWNER, charging, FREE);
        assertEquals(8.0, ResourceMath.pool(ResourceMath.requirePool(simple().resources(), ENERGY), ctx, 3L).current(),
                "regeneration continues");
        assertEquals(5.0, ResourceMath.trySpend(ctx, Map.of(ENERGY, 500.0), 0L).orElseThrow()
                .state().resources().get(ENERGY).current(), "costs are free");
    }

    @Test
    void aPoolNobodyWroteYetStartsDrainingWithItsFirstUpkeep() {
        BodyState fresh = body(0.0, "organ").withResources(Map.of());
        PowerMath.Result first = PowerMath.settle(simple(), OWNER, fresh, NONE, 100L);
        assertEquals(new PoolResourceRecord(20.0, 100L), first.state().resources().get(ENERGY));
        assertEquals(120L, first.nextEvent());
    }

    @Test
    void theStoredAttributeValueHoldsUntilTheCurrentOneIsAdopted() {
        AnatomicaDataPack pack = pack(Map.of("organ", ORGAN),
                Map.of(ENERGY, "{\"mode\":\"pool\",\"base_max\":10,\"max_attribute\":\"ex:max_energy\"}"));
        BodyState charged = body(0.0, "organ").withResources(Map.of(ENERGY, new PoolResourceRecord(30.0, 0L, 20.0)));
        ResourceEnvironment bare = new ResourceEnvironment(false, Map.of(), false);
        assertSame(charged, PowerMath.settle(pack, OWNER, charged, bare, 5L).state(), "login: gear not applied yet");

        ResourceEnvironment worn = new ResourceEnvironment(false, Map.of(CHARGE, 20.0), true);
        assertSame(charged, PowerMath.settle(pack, OWNER, charged, worn, 5L).state(), "same value");

        ResourceEnvironment taken = new ResourceEnvironment(false, Map.of(CHARGE, 0.0), true);
        BodyState after = PowerMath.settle(pack, OWNER, charged, taken, 5L).state();
        assertEquals(new PoolResourceRecord(10.0, 5L, 0.0), after.resources().get(ENERGY));
    }

    @Test
    void anItemNeverCarriesUnpowered() {
        BodyState shed = PowerMath.settle(simple(), OWNER, body(0.0, "organ"), NONE, 0L).state();
        ImplantInstanceRecord inst = InactiveMath.addReason(shed, id(1), EMP, 0L, OptionalLong.empty()).implants().get(id(1));
        assertEquals(Map.of(EMP, 0L),
                ImplantCarry.capture(inst, simple(), M3Fixtures.clock(0L, 0L)).inactiveReasons());
    }

    @Test
    void anUnpoweredImplantWhoseUpkeepIsGoneStartsAgain() {
        BodyState shed = PowerMath.settle(simple(), OWNER, body(0.0, "organ"), NONE, 0L).state();
        AnatomicaDataPack reloaded = pack(Map.of("organ", ""), Map.of(ENERGY, "{\"mode\":\"pool\",\"base_max\":20}"));
        assertEquals(Set.of(), unpowered(PowerMath.settle(reloaded, OWNER, shed, NONE, 0L).state()));
    }

    @Test
    void invalidUpkeepIsALoadError() {
        Map<AnatomicaId, String> resources = Map.of(ENERGY, "{\"mode\":\"pool\",\"base_max\":20}",
                FUEL, "{\"mode\":\"allocation\",\"base_max\":20}");
        for (String upkeep : List.of(
                "{\"resource\":\"ex:fuel\",\"per_tick\":1}",
                "{\"resource\":\"ex:none\",\"per_tick\":1}",
                "{\"resource\":\"ex:energy\",\"per_tick\":0}",
                "{\"resource\":\"ex:energy\"}",
                "{\"resource\":\"ex:energy\",\"per_tick\":1,\"restart_above\":0}",
                "{\"resource\":\"ex:energy\",\"per_tick\":1,\"restart_above\":1.5}")) {
            List<String> errors = new ArrayList<>();
            assertTrue(load(Map.of("organ", "\"upkeep\":" + upkeep), resources, errors).implants().isEmpty(), upkeep);
            assertTrue(errors.getFirst().contains("upkeep"), errors.toString());
        }
    }

    @Test
    void aPoolOnlyTheImplantItselfProvidesIsReported() {
        String self = "\"resources\":{\"ex:energy\":{\"max_bonus\":10}},\"upkeep\":{\"resource\":\"ex:energy\",\"per_tick\":1}";
        List<String> errors = new ArrayList<>();
        Map<AnatomicaId, String> bare = Map.of(ENERGY, "{\"mode\":\"pool\",\"base_max\":0}");
        assertTrue(load(Map.of("organ", self), bare, errors).implant(AnatomicaId.of("ex", "organ")).isPresent());
        assertEquals(1, errors.size(), errors.toString());
        errors.clear();
        load(Map.of("organ", self, "battery", "\"resources\":{\"ex:energy\":{\"max_bonus\":10}}"), bare, errors);
        assertEquals(List.of(), errors);
    }

    @Test
    void aYearOfCyclesIsSkippedNotStepped() {
        AnatomicaDataPack pack = pack(Map.of(
                "organ", "\"upkeep\":{\"resource\":\"ex:energy\",\"per_tick\":2,\"restart_above\":0.5}",
                "charger", CHARGER), Map.of(ENERGY, "{\"mode\":\"pool\",\"base_max\":20}"));
        BodyState body = body(20.0, "organ", "charger");
        long start = 20L;
        long period = 20L;
        long year = 365L * 24L * 72_000L;
        BodyState later = PowerMath.settle(pack, OWNER, body, NONE, start + year + 5L).state();
        BodyState soon = PowerMath.settle(pack, OWNER, body, NONE, start + year % period + 5L).state();
        assertEquals(unpowered(soon), unpowered(later));
        assertEquals(energy(soon), energy(later), 1e-9);
    }

    // ---- Spike 16: the piecewise solution against a naive tick-by-tick reference ----

    private record Model(double[] maxBonus, double[] regen, double[] drain, int upkeepPool, double upkeep, int priority,
            double restart, int togglePool, double toggleDrain) {
        String json() {
            StringBuilder out = new StringBuilder("\"resources\":{");
            for (int p = 0; p < 2; p++) {
                out.append(p == 0 ? "" : ",").append("\"").append(POOLS[p]).append("\":{\"max_bonus\":").append(maxBonus[p])
                        .append(",\"regen_per_tick\":").append(regen[p]).append(",\"drain_per_tick\":").append(drain[p])
                        .append("}");
            }
            out.append("}");
            if (upkeepPool >= 0) {
                out.append(",\"upkeep\":{\"resource\":\"").append(POOLS[upkeepPool]).append("\",\"per_tick\":").append(upkeep)
                        .append(",\"priority\":").append(priority).append(",\"restart_above\":").append(restart).append("}");
            }
            if (togglePool >= 0) {
                out.append(",\"effects\":{\"light\":{\"type\":\"anatomica:mob_effect\",\"effect\":\"minecraft:night_vision\"},"
                        + "\"glow\":{\"type\":\"anatomica:active_ability\",\"mode\":\"toggle\",\"initially\":\"on\","
                        + "\"controls\":[\"light\"],\"drain_per_tick\":{\"").append(POOLS[togglePool]).append("\":")
                        .append(toggleDrain).append("}}}");
            }
            return out.toString();
        }
    }

    private static final AnatomicaId[] POOLS = {ENERGY, FUEL};

    /** One value per tick, every rule applied at every tick. */
    private static final class Naive {
        final Model[] models;
        final double[] baseMax;
        final double[] current;
        final long[] disabledUntil;
        final boolean[] unpowered;
        final boolean[] toggled;

        Naive(Model[] models, double[] baseMax, double[] current, long[] disabledUntil) {
            this.models = models;
            this.baseMax = baseMax;
            this.current = current.clone();
            this.disabledUntil = disabledUntil.clone();
            this.unpowered = new boolean[models.length];
            this.toggled = new boolean[models.length];
            Arrays.fill(toggled, true);
            rules();
        }

        boolean active(int i) {
            return !unpowered[i] && disabledUntil[i] == 0L;
        }

        double max(int p) {
            double max = baseMax[p];
            for (int i = 0; i < models.length; i++) {
                max += active(i) ? models[i].maxBonus[p] : 0.0;
            }
            return max;
        }

        double own(int i, int p) {
            Model m = models[i];
            return m.regen[p] - m.drain[p] - (m.upkeepPool == p ? m.upkeep : 0.0)
                    - (m.togglePool == p && toggled[i] ? m.toggleDrain : 0.0);
        }

        double net(int p) {
            double net = 0.0;
            for (int i = 0; i < models.length; i++) {
                net += active(i) ? own(i, p) : 0.0;
            }
            return net;
        }

        void tick(long now) {
            double[] next = new double[2];
            for (int p = 0; p < 2; p++) {
                next[p] = Math.clamp(Math.min(current[p], max(p)) + net(p), 0.0, max(p));
            }
            System.arraycopy(next, 0, current, 0, 2);
            for (int i = 0; i < models.length; i++) {
                if (disabledUntil[i] <= now) {
                    disabledUntil[i] = 0L;
                }
            }
            rules();
        }

        void rules() {
            boolean changed = true;
            while (changed) {
                changed = false;
                for (int p = 0; p < 2; p++) {
                    current[p] = Math.min(current[p], max(p));
                    if (current[p] > 0.0 || net(p) >= 0.0) {
                        continue;
                    }
                    for (int i = 0; i < models.length; i++) {
                        if (models[i].togglePool == p && toggled[i]) {
                            toggled[i] = false;
                            changed = true;
                        }
                    }
                    while (net(p) < 0.0) {
                        int worst = -1;
                        for (int i = 0; i < models.length; i++) {
                            if (models[i].upkeepPool == p && active(i) && own(i, p) < 0.0
                                    && (worst < 0 || models[i].priority < models[worst].priority)) {
                                worst = i;
                            }
                        }
                        if (worst < 0) {
                            break;
                        }
                        unpowered[worst] = true;
                        changed = true;
                    }
                }
                if (changed) {
                    continue;
                }
                Integer[] order = new Integer[models.length];
                Arrays.setAll(order, i -> i);
                Arrays.sort(order, Comparator.comparingInt((Integer i) -> -models[i].priority).thenComparingInt(i -> i));
                for (int i : order) {
                    int p = models[i].upkeepPool;
                    if (unpowered[i] && max(p) > 0.0 && current[p] > 0.0 && current[p] >= models[i].restart * max(p)) {
                        unpowered[i] = false;
                        changed = true;
                    }
                }
            }
        }
    }

    @Test
    void theLazySolutionMatchesANaiveTickByTickSimulation() {
        Random random = new Random(16L);
        int shedBodies = 0;
        int restarts = 0;
        for (int run = 0; run < 400; run++) {
            int count = 1 + random.nextInt(6);
            Model[] models = new Model[count];
            Map<String, String> json = new LinkedHashMap<>();
            String[] names = new String[count];
            for (int i = 0; i < count; i++) {
                models[i] = model(random);
                names[i] = "m" + i;
                json.put(names[i], models[i].json());
            }
            // Dyadic values keep both sides exact, so only a wrong rule can make them differ.
            double[] baseMax = {random.nextInt(5) * 8.0, random.nextInt(5) * 8.0};
            double[] start = {random.nextInt(80) / 2.0, random.nextInt(80) / 2.0};
            List<String> warnings = new ArrayList<>();
            Map<AnatomicaId, String> pools = new LinkedHashMap<>();
            for (int p = 0; p < 2; p++) {
                pools.put(POOLS[p], "{\"mode\":\"pool\",\"base_max\":" + baseMax[p] + "}");
            }
            AnatomicaDataPack pack = load(json, pools, warnings);
            assertEquals(count, pack.implants().size(), warnings.toString());

            BodyState state = body(0.0, names).withResources(Map.of(ENERGY, new PoolResourceRecord(start[0], 0L),
                    FUEL, new PoolResourceRecord(start[1], 0L)));
            long[] disabled = new long[count];
            for (int i = 0; i < count; i++) {
                if (random.nextInt(4) == 0) {
                    disabled[i] = 1L + random.nextInt(400);
                    state = InactiveMath.addReason(state, id(i + 1), EMP, 0L, OptionalLong.of(disabled[i]));
                }
            }
            long end = 1L + random.nextInt(3_000);
            Naive naive = new Naive(models, baseMax, start, disabled);
            BodyState online = PowerMath.settle(pack, OWNER, state, NONE, 0L).state();
            long due = PowerMath.settle(pack, OWNER, online, NONE, 0L).nextEvent();
            for (long now = 1L; now <= end; now++) {
                int before = unpowered(online).size();
                naive.tick(now);
                if (now == due) {
                    PowerMath.Result r = PowerMath.settle(pack, OWNER, online, NONE, now);
                    online = r.state();
                    due = r.nextEvent();
                    restarts += unpowered(online).size() < before ? 1 : 0;
                }
                assertMatches(naive, online, pack, now, "run " + run + " online at " + now);
            }
            shedBodies += unpowered(online).isEmpty() ? 0 : 1;
            BodyState offline = PowerMath.settle(pack, OWNER, state, NONE, end).state();
            assertMatches(naive, offline, pack, end, "run " + run + " after a logout of " + end);
        }
        assertTrue(shedBodies > 50 && restarts > 50, "the random bodies must exercise the rules: " + shedBodies + ", "
                + restarts);
    }

    private static void assertMatches(Naive naive, BodyState state, AnatomicaDataPack pack, long now, String message) {
        ResourceContext ctx = ResourceContext.of(pack, OWNER, state, NONE);
        for (int p = 0; p < 2; p++) {
            double value = ResourceMath.pool(ResourceMath.requirePool(pack.resources(), POOLS[p]), ctx, now).current();
            assertEquals(naive.current[p], value, 1e-6, message + " " + POOLS[p]);
        }
        Set<UUID> expected = new TreeSet<>();
        for (int i = 0; i < naive.models.length; i++) {
            if (naive.unpowered[i]) {
                expected.add(id(i + 1));
            }
            if (naive.models[i].togglePool >= 0) {
                ImplantInstanceRecord inst = state.implants().get(id(i + 1));
                assertEquals(naive.toggled[i], inst.toggles().getOrDefault(AnatomicaId.of("ex", "glow"), true), message);
            }
        }
        assertEquals(expected, unpowered(state), message);
    }

    private static Model model(Random random) {
        double[] max = new double[2];
        double[] regen = new double[2];
        double[] drain = new double[2];
        for (int p = 0; p < 2; p++) {
            max[p] = random.nextInt(3) == 0 ? random.nextInt(4) * 8.0 : 0.0;
            regen[p] = random.nextInt(3) == 0 ? random.nextInt(16) / 8.0 : 0.0;
            drain[p] = random.nextInt(6) == 0 ? random.nextInt(4) / 8.0 : 0.0;
        }
        return new Model(max, regen, drain, random.nextInt(4) == 0 ? -1 : random.nextInt(2), (1 + random.nextInt(12)) / 8.0,
                random.nextInt(3), (1 + random.nextInt(8)) / 8.0, random.nextInt(4) == 0 ? random.nextInt(2) : -1,
                (1 + random.nextInt(8)) / 8.0);
    }

    @Test
    void aBodyWhosePoolsNeverRepeatStopsAtTheStepCap() {
        AnatomicaDataPack pack = simple();
        assertTrue(pack.model(ModelSections.POWER).maxCatchUpSteps() > 0);
        assertFalse(PowerMath.settle(pack, OWNER, body(0.0, "organ"), NONE, Long.MAX_VALUE / 4).state().resources().isEmpty());
    }
}
