package io.github.danielosipov.anatomica.core.death;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.TestFixtures;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.body.ImplantKind;
import io.github.danielosipov.anatomica.core.condition.ConditionContext;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.effect.Requirements;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DeathPreventionTest {
    private static final UUID OWNER = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID GUARD = UUID.fromString("00000000-0000-0000-0000-0000000000d1");

    private static BodyState withGuardian(long disabledUntil) {
        return BodyState.empty().withImplants(Map.of(GUARD, new ImplantInstanceRecord(GUARD, TestFixtures.GUARDIAN,
                ImplantKind.EXTENSION, "anatomica:torso#a", Optional.empty(), 0L, 0L, disabledUntil, 0.0, Map.of())));
    }

    @Test
    void anEffectiveImplantSavesOnceAndThenCoolsDown() {
        AnatomicaDataPack pack = TestFixtures.pack();
        DeathPrevention.Save save = DeathPrevention.choose(pack, withGuardian(0L), OWNER, 1000L).orElseThrow();
        assertEquals(GUARD, save.instanceId());
        assertEquals("save", save.key());
        assertEquals(4.0F, save.block().health());
        assertEquals(1100L, save.updated().implants().get(GUARD).abilityCooldowns()
                .get(CoreIds.id("prevent_death/save")));

        assertTrue(DeathPrevention.choose(pack, save.updated(), OWNER, 1099L).isEmpty(), "cooling down");
        assertTrue(DeathPrevention.choose(pack, save.updated(), OWNER, 1100L).isPresent(), "ready again");
    }

    @Test
    void failingRequirementsDoNotSave() {
        AnatomicaDataPack pack = TestFixtures.pack();
        Requirements.Environment never = new Requirements.Environment(ConditionContext.Time.ZERO, p -> false);
        assertTrue(DeathPrevention.choose(pack, withGuardian(0L), OWNER, 1000L, never).isEmpty());
        assertTrue(DeathPrevention.choose(pack, withGuardian(0L), OWNER, 1000L, Requirements.Environment.NONE)
                .isPresent());
    }

    @Test
    void disabledImplantsAndBodiesWithoutSaversDoNotPreventDeath() {
        AnatomicaDataPack pack = TestFixtures.pack();
        assertTrue(DeathPrevention.choose(pack, withGuardian(2000L), OWNER, 1000L).isEmpty(), "disabled");
        assertTrue(DeathPrevention.choose(pack, BodyState.empty(), OWNER, 1000L).isEmpty());
    }
}
