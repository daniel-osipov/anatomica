package io.github.danielosipov.anatomica.core.ability;

import static io.github.danielosipov.anatomica.core.M3Fixtures.ENERGY;
import static io.github.danielosipov.anatomica.core.M3Fixtures.FLASH;
import static io.github.danielosipov.anatomica.core.M3Fixtures.GATED;
import static io.github.danielosipov.anatomica.core.M3Fixtures.GLOW;
import static io.github.danielosipov.anatomica.core.M3Fixtures.LAMP;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.M3Fixtures;
import io.github.danielosipov.anatomica.core.TestFixtures;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.body.ImplantKind;
import io.github.danielosipov.anatomica.core.body.PoolResourceRecord;
import io.github.danielosipov.anatomica.core.condition.ConditionContext;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.effect.Requirements;
import io.github.danielosipov.anatomica.core.implant.SlotAddress;
import io.github.danielosipov.anatomica.core.resource.ResourceContext;
import io.github.danielosipov.anatomica.core.resource.ResourceDefinition;
import io.github.danielosipov.anatomica.core.resource.ResourceEnvironment;
import io.github.danielosipov.anatomica.core.resource.ResourceMath;
import io.github.danielosipov.anatomica.core.runtime.InactiveMath;
import io.github.danielosipov.anatomica.core.runtime.RuntimeTick;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ToggleTest {
    static final AnatomicaDataPack PACK = M3Fixtures.pack();
    static final UUID OWNER = UUID.fromString("11111111-1111-1111-1111-111111111111");
    static final UUID L = UUID.fromString("00000000-0000-0000-0000-0000000000a7");
    static final Requirements.Environment ENV = Requirements.Environment.NONE;

    static BodyState withLamp() {
        ImplantInstanceRecord lamp = new ImplantInstanceRecord(L, LAMP, ImplantKind.EXTENSION,
                new SlotAddress.PartSlot(CoreIds.TORSO, "a").toString(), Optional.empty(), 0L, 0L, 0L, 0.0, Map.of());
        return BodyState.empty().withImplants(Map.of(L, lamp));
    }

    static double pool(BodyState state, long now) {
        return ResourceMath.pool((ResourceDefinition.Pool) PACK.resources().get(ENERGY),
                ResourceContext.of(PACK, OWNER, state, ResourceEnvironment.NONE), now).current();
    }

    static double rate(BodyState state) {
        return ResourceMath.netRate((ResourceDefinition.Pool) PACK.resources().get(ENERGY),
                ResourceContext.of(PACK, OWNER, state, ResourceEnvironment.NONE));
    }

    @Test
    void switchingOnPaysCostsAndSwitchingOffIsFreeButBothStartTheCooldown() {
        AbilityActivation.Activation on = AbilityActivation.commit(PACK, OWNER, withLamp(), L, GLOW, 0L, ENV).orElseThrow();
        assertEquals(Optional.of(true), on.toggledTo());
        assertTrue(on.state().implants().get(L).toggles().get(GLOW));
        assertEquals(8.0, pool(on.state(), 0L), 1e-9);
        assertEquals(AbilityActivation.Status.ON_COOLDOWN,
                AbilityActivation.validate(PACK, OWNER, on.state(), L, GLOW, 4L, ENV).status());
        AbilityActivation.Activation off = AbilityActivation.commit(PACK, OWNER, on.state(), L, GLOW, 5L, ENV).orElseThrow();
        assertEquals(Optional.of(false), off.toggledTo());
        assertEquals(8.0 - 5 * 0.5, pool(off.state(), 5L), 1e-9, "drained only while on, nothing charged for off");
    }

    @Test
    void controlledAbilitiesAreInactiveWhileTheToggleIsOff() {
        assertEquals(AbilityActivation.Status.INACTIVE,
                AbilityActivation.validate(PACK, OWNER, withLamp(), L, FLASH, 0L, ENV).status());
        BodyState on = Toggles.set(withLamp(), L, GLOW, true);
        assertEquals(AbilityActivation.Status.OK, AbilityActivation.validate(PACK, OWNER, on, L, FLASH, 0L, ENV).status());
        assertEquals(List.of(), AbilityActivation.byInput(PACK, OWNER, withLamp(), AbilityInput.KEYBIND).stream()
                .filter(c -> c.abilityId().equals(FLASH)).toList());
    }

    @Test
    void requirementsGateActivation() {
        Requirements.Environment never = new Requirements.Environment(ConditionContext.Time.ZERO, p -> false);
        assertEquals(AbilityActivation.Status.REQUIREMENTS_NOT_MET,
                AbilityActivation.validate(PACK, OWNER, withLamp(), L, GATED, 0L, never).status());
        assertEquals(AbilityActivation.Status.OK,
                AbilityActivation.validate(PACK, OWNER, withLamp(), L, GATED, 0L, ENV).status());
    }

    @Test
    void drainRunsOnlyWhileOnAndActive() {
        assertEquals(0.0, rate(withLamp()), 1e-9);
        BodyState on = Toggles.set(withLamp(), L, GLOW, true);
        assertEquals(-0.5, rate(on), 1e-9);
        BodyState inactive = InactiveMath.addReason(on, L, AnatomicaId.of("ex", "emp"), 0L, java.util.OptionalLong.empty());
        assertEquals(0.0, rate(inactive), 1e-9);
    }

    static BodyState withEnergy(BodyState state, double current) {
        return state.withResources(Map.of(ENERGY, new PoolResourceRecord(current, 0L)));
    }

    @Test
    void aDrainingToggleCannotSwitchOnIntoAnEmptyPool() {
        for (double current : new double[] {0.0, 2.0}) {
            AbilityActivation.Check check = AbilityActivation.validate(PACK, OWNER, withEnergy(withLamp(), current), L,
                    GLOW, 0L, ENV);
            assertEquals(AbilityActivation.Status.INSUFFICIENT_RESOURCES, check.status(), "pool " + current);
            assertEquals(Optional.of(ENERGY), check.missingResource());
        }
        BodyState on = Toggles.set(withEnergy(withLamp(), 0.0), L, GLOW, true);
        assertEquals(AbilityActivation.Status.OK, AbilityActivation.validate(PACK, OWNER, on, L, GLOW, 0L, ENV).status(),
                "switching off is always allowed");
    }

    @Test
    void roundingNoiseInABalancedPoolDoesNotBlockSwitchingOn() {
        AnatomicaId panel = AnatomicaId.of("ex", "panel");
        AnatomicaId small = AnatomicaId.of("ex", "small");
        AnatomicaId large = AnatomicaId.of("ex", "large");
        AnatomicaDataPack pack = M3Fixtures.packWith(Map.of(panel, TestFixtures.named("ex:panel", """
                {"kind":"extension","slot_categories":["ex:torso_mount"],"resources":{"ex:energy":{"regen_per_tick":0.3}},
                 "effects":{"small":{"type":"anatomica:active_ability","mode":"toggle","drain_per_tick":{"ex:energy":0.1}},
                            "large":{"type":"anatomica:active_ability","mode":"toggle","initially":"off",
                                     "drain_per_tick":{"ex:energy":0.2}}}}""")), Map.of());
        BodyState state = withEnergy(BodyState.empty().withImplants(Map.of(L, ImplantInstanceRecord.builder(L, panel,
                ImplantKind.EXTENSION, new SlotAddress.PartSlot(CoreIds.TORSO, "a").toString()).build())), 0.0);
        assertTrue(Toggles.isOn(state.implants().get(L), pack.implant(panel).orElseThrow().abilities().get(small)));
        assertEquals(AbilityActivation.Status.OK, AbilityActivation.validate(pack, OWNER, state, L, large, 0L, ENV).status());
    }

    @Test
    void thePollSwitchesOffAToggleStarvedAtAnEmptyPool() {
        BodyState starved = Toggles.set(withEnergy(withLamp(), 0.0), L, GLOW, true);
        RuntimeTick.Result result = RuntimeTick.run(PACK, OWNER, starved, M3Fixtures.clock(20L, 20L), ResourceEnvironment.NONE);
        assertEquals(List.of(new Toggles.Switched(L, GLOW)), result.power().switchedOff());
        assertFalse(result.state().implants().get(L).toggles().get(GLOW));
        assertEquals(0.0, pool(result.state(), 20L), 1e-9);

        BodyState running = Toggles.set(withEnergy(withLamp(), 5.0), L, GLOW, true);
        assertEquals(List.of(), RuntimeTick.run(PACK, OWNER, running, M3Fixtures.clock(1L, 1L), ResourceEnvironment.NONE)
                        .power().switchedOff(),
                "a pool with energy left keeps its toggle on");
    }

    @Test
    void depletionSwitchesDrainingTogglesOff() {
        BodyState on = Toggles.set(withLamp(), L, GLOW, true);
        Toggles.SwitchOff result = Toggles.switchOffDraining(PACK, on, ENERGY);
        assertEquals(List.of(new Toggles.Switched(L, GLOW)), result.switched());
        assertFalse(Toggles.isOn(result.state().implants().get(L), PACK.implant(LAMP).orElseThrow()
                .abilities().get(GLOW)));
        assertEquals(List.of(), Toggles.switchOffDraining(PACK, withLamp(), ENERGY).switched());
    }
}
