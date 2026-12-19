package io.github.danielosipov.anatomica.core.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.TestDatapack;
import io.github.danielosipov.anatomica.core.TestFixtures;
import io.github.danielosipov.anatomica.core.corpse.CorpseConfig;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DatapackSectionsTest {
    private static final AnatomicaDataPack DEFAULT = AnatomicaDataPack.builtInDefault();
    private static final AnatomicaId MOUNT = AnatomicaId.parse("ex:mount");
    private static final AnatomicaId CHIP = AnatomicaId.parse("ex:chip");
    private static final AnatomicaId ENERGY = AnatomicaId.parse("ex:energy");
    private static final AnatomicaId ZOMBIE = AnatomicaId.parse("ex:zombie");

    private final List<String> errors = new ArrayList<>();
    private final List<String> warnings = new ArrayList<>();

    private AnatomicaDataPack load(DatapackSource source, AnatomicaDataPack fallback) {
        return AnatomicaDataPackLoader.assemble(source, fallback, AnatomicaDataPackLoader.Platform.BUILT_IN, errors::add,
                warnings::add).pack();
    }

    private AnatomicaDataPack fullPack() {
        return load(TestDatapack.withBundledBody()
                .with("anatomica/slot_category", MOUNT, "{}")
                .with("anatomica/resource", ENERGY, "{\"mode\":\"pool\",\"base_max\":10}")
                .with("anatomica/implant", CHIP, """
                        {"kind":"extension","slot_categories":["ex:mount"],"resources":{"ex:energy":{"max_bonus":1}}}""")
                .with("tags/anatomica/implant", AnatomicaId.parse("ex:chips"), "{\"values\":[\"ex:chip\"]}")
                .with("anatomica/mob_loadout", ZOMBIE, """
                        {"entities":"minecraft:zombie","sets":[{"implants":[{"id":"ex:chip"}]}]}"""), DEFAULT);
    }

    @Test
    void eachSectionSeesTheOnesLoadedBeforeIt() {
        AnatomicaDataPack pack = fullPack();

        assertEquals(List.of(), errors, "The implant finds its slot category and its resource");
        assertEquals(List.of(), warnings, "The loadout finds its implant");
        assertEquals(Set.of(AnatomicaId.parse("ex:chips")), pack.tagsOf(CHIP));
        assertEquals(Set.of(ZOMBIE), pack.mobLoadouts().keySet());
    }

    @Test
    void withoutFilesOnlyDeficitRulesAndTheCorpseConfigStay() {
        AnatomicaDataPack previous = fullPack().with(DatapackSections.CORPSE, new CorpseConfig(true, 5L));

        AnatomicaDataPack next = load(TestDatapack.withBundledBody(), previous);

        assertEquals(previous.deficits(), next.deficits());
        assertEquals(previous.corpse(), next.corpse());
        assertEquals(Set.of(), next.slotCategories());
        assertTrue(next.resources().isEmpty() && next.implants().isEmpty() && next.mobLoadouts().isEmpty());
    }

    @Test
    void aPackCopiesSectionValuesAndComparesByThem() {
        AnatomicaDataPack pack = fullPack();
        Map<AnatomicaId, ImplantDefinition> implants = new LinkedHashMap<>(pack.implants());
        AnatomicaDataPack copy = pack.with(DatapackSections.IMPLANTS, implants);
        implants.clear();

        assertEquals(Set.of(CHIP), copy.knownImplantIds(), "The pack keeps its own copy");
        assertEquals(pack, copy);
        assertEquals(pack.hashCode(), copy.hashCode());
        assertNotEquals(pack, pack.with(DatapackSections.IMPLANTS, Map.of()));
        AnatomicaDataPack bare = AnatomicaDataPack.of(pack.schema(), pack.models());
        assertEquals(bare, bare.with(DatapackSections.IMPLANTS, Map.of()), "Absent and empty are the same");
    }

    @Test
    void numbersThatDegenerateWhenNarrowedAreReportedAndNeverAbortTheReload() {
        AnatomicaDataPack pack = load(TestDatapack.withBundledBody()
                .with("model/hitbox.json", TestFixtures.named("hitbox", """
                        {"legless":{"model_y_offset":0,"mob_height_factor":1e-300,
                         "poses":{"standing":{"width":1,"height":1,"eye_height":1}}}}"""))
                .with("model/procedure.json", TestFixtures.named("procedure", """
                        {"default_totem_mode":"no_effect","vital_grace_ticks":9223372036854775808}"""))
                .with("anatomica/implant", CHIP, """
                        {"kind":"extension","effects":{"save":{"type":"anatomica:prevent_death","health":1e-300}}}"""),
                DEFAULT);

        assertEquals(DEFAULT.models(), pack.models());
        assertTrue(pack.implants().isEmpty());
        assertEquals(3, errors.size(), errors.toString());
        for (String field : List.of("legless.mob_height_factor", "vital_grace_ticks", "effects.save.health")) {
            assertTrue(errors.stream().anyMatch(e -> e.contains("'" + field + "'")), field + " in " + errors);
        }
    }
}
