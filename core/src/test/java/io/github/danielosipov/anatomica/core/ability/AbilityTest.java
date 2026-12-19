package io.github.danielosipov.anatomica.core.ability;

import static io.github.danielosipov.anatomica.core.M3Fixtures.BATTERY;
import static io.github.danielosipov.anatomica.core.M3Fixtures.DISCHARGE;
import static io.github.danielosipov.anatomica.core.M3Fixtures.ENERGY;
import static io.github.danielosipov.anatomica.core.M3Fixtures.HOP;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.M3Fixtures;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.body.ImplantKind;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.implant.SlotAddress;
import io.github.danielosipov.anatomica.core.runtime.InactiveMath;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AbilityTest {
    static final AnatomicaDataPack PACK = M3Fixtures.pack();
    static final UUID OWNER = UUID.fromString("11111111-1111-1111-1111-111111111111");
    static final UUID BAT = UUID.fromString("00000000-0000-0000-0000-0000000000ba");

    static BodyState withBattery() {
        return BodyState.empty().withImplants(Map.of(BAT, new ImplantInstanceRecord(BAT, BATTERY, ImplantKind.EXTENSION,
                new SlotAddress.PartSlot(CoreIds.TORSO, "a").toString(), Optional.empty(), 0L, 0L, 0L, 0.0, Map.of())));
    }

    @Test
    void activationValidatesSpendsAndStartsCooldown() {
        BodyState state = withBattery();
        assertEquals(AbilityActivation.Status.OK, AbilityActivation.validate(PACK, OWNER, state, BAT, DISCHARGE, 0L).status());

        AbilityActivation.Activation first = AbilityActivation.commit(PACK, OWNER, state, BAT, DISCHARGE, 0L).orElseThrow();
        assertEquals(14.0, first.state().resources().get(ENERGY).current(), "20 max - 6 cost");
        assertEquals(40L, first.state().implants().get(BAT).abilityCooldowns().get(DISCHARGE));
        assertEquals(30L, AbilityActivation.cooldownRemaining(first.state().implants().get(BAT), DISCHARGE, 10L));

        assertEquals(AbilityActivation.Status.ON_COOLDOWN,
                AbilityActivation.validate(PACK, OWNER, first.state(), BAT, DISCHARGE, 39L).status());
        BodyState afterTwo = AbilityActivation.commit(PACK, OWNER, first.state(), BAT, DISCHARGE, 40L).orElseThrow().state();
        BodyState afterThree = AbilityActivation.commit(PACK, OWNER, afterTwo, BAT, DISCHARGE, 80L).orElseThrow().state();
        AbilityActivation.Check broke = AbilityActivation.validate(PACK, OWNER, afterThree, BAT, DISCHARGE, 120L);
        assertEquals(AbilityActivation.Status.INSUFFICIENT_RESOURCES, broke.status(), "2 left after 3 uses, 2 < 6");
        assertEquals(Optional.of(ENERGY), broke.missingResource());
        assertTrue(AbilityActivation.commit(PACK, OWNER, afterThree, BAT, DISCHARGE, 120L).isEmpty());

        BodyState disabled = InactiveMath.disable(state, BAT, 0L, 10L);
        assertEquals(AbilityActivation.Status.INACTIVE, AbilityActivation.validate(PACK, OWNER, disabled, BAT, DISCHARGE, 0L).status());
        assertEquals(AbilityActivation.Status.UNKNOWN_ABILITY,
                AbilityActivation.validate(PACK, OWNER, state, BAT, AnatomicaId.of("ex", "nope"), 0L).status());
        assertEquals(AbilityActivation.Status.UNKNOWN_INSTANCE,
                AbilityActivation.validate(PACK, OWNER, state, UUID.randomUUID(), DISCHARGE, 0L).status());
    }

    @Test
    void triggeredAbilitiesAreFoundByInputOnEffectiveInstancesOnly() {
        assertEquals(List.of(new AbilityActivation.Candidate(BAT, HOP)),
                AbilityActivation.byInput(PACK, OWNER, withBattery(), AbilityInput.MID_AIR_JUMP));
        assertEquals(List.of(), AbilityActivation.byInput(PACK, OWNER, InactiveMath.disable(withBattery(), BAT, 0L, 5L),
                AbilityInput.MID_AIR_JUMP));
    }

    @Test
    void hotkeysAreStoredOnTheInstanceForKeybindAbilitiesOnly() {
        BodyState state = withBattery();
        Optional<Hotkey> g = Optional.of(Hotkey.parse("ctrl+g"));
        assertEquals(Hotkeys.Result.NOT_KEYBIND, Hotkeys.assign(PACK, state, BAT, HOP, g).result());
        assertEquals(Hotkeys.Result.UNKNOWN_ABILITY,
                Hotkeys.assign(PACK, state, BAT, AnatomicaId.of("ex", "x"), g).result());
        assertEquals(Hotkeys.Result.UNKNOWN_INSTANCE,
                Hotkeys.assign(PACK, state, UUID.randomUUID(), DISCHARGE, g).result());

        Hotkeys.Outcome bound = Hotkeys.assign(PACK, state, BAT, DISCHARGE, g);
        assertEquals(Hotkeys.Result.OK, bound.result());
        assertEquals(Map.of(DISCHARGE, g.get()), bound.state().implants().get(BAT).hotkeys());
        BodyState again = Hotkeys.assign(PACK, bound.state(), BAT, DISCHARGE, Optional.of(Hotkey.parse("h"))).state();
        assertEquals(Map.of(DISCHARGE, Hotkey.parse("h")), again.implants().get(BAT).hotkeys(), "one key per ability");
        assertTrue(Hotkeys.assign(PACK, again, BAT, DISCHARGE, Optional.empty()).state().implants().get(BAT)
                .hotkeys().isEmpty());
    }
}
