package io.github.danielosipov.anatomica.core.loadout;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.TestFixtures;
import io.github.danielosipov.anatomica.core.body.BodyClock;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.CorePartState;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.BodySchemaJsonLoader.NamedJson;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.DoubleSupplier;
import org.junit.jupiter.api.Test;

class MobLoadoutTest {
    private static final AnatomicaId A = AnatomicaId.of("ex", "a");
    private static final AnatomicaId B = AnatomicaId.of("ex", "b");
    private static final UUID MOB = new UUID(1, 2);
    private final AnatomicaDataPack pack = TestFixtures.pack();
    private final List<String> errors = new ArrayList<>();
    private final List<String> warnings = new ArrayList<>();
    private final List<String> skipped = new ArrayList<>();

    private Map<AnatomicaId, MobLoadoutDefinition> load(Map<AnatomicaId, String> files, String... patches) {
        Map<AnatomicaId, NamedJson> named = new LinkedHashMap<>();
        files.forEach((id, json) -> named.put(id, TestFixtures.named(id.toString(), json)));
        List<NamedJson> patchFiles = new ArrayList<>();
        for (String patch : patches) {
            patchFiles.add(TestFixtures.named("patch", patch));
        }
        return MobLoadoutJsonLoader.load(named, patchFiles, pack.knownImplantIds(), errors::add, warnings::add);
    }

    private static DoubleSupplier rolls(double... values) {
        Iterator<Double> it = java.util.Arrays.stream(values).iterator();
        return it::next;
    }

    private BodyState apply(Loadout loadout) {
        return LoadoutApplier.apply(pack, MOB, loadout, BodyClock.fixed(50, 50), UUID::randomUUID, skipped::add);
    }

    private static List<AnatomicaId> implantsOf(BodyState body) {
        return body.implants().values().stream().map(ImplantInstanceRecord::implantId).toList();
    }

    private static ImplantEntry implant(AnatomicaId id) {
        return new ImplantEntry(id, Optional.empty(), Optional.empty(), Optional.empty());
    }

    private static ImplantEntry onPart(AnatomicaId id, AnatomicaId part) {
        return new ImplantEntry(id, Optional.empty(), Optional.of(part), Optional.empty());
    }

    @Test
    void parsesEveryFieldAndDefaults() {
        var defs = load(Map.of(A, """
                {"entities":["minecraft:zombie","#minecraft:skeletons"],"chance":0.25,"spawn_types":["natural"],
                 "sets":[{"weight":3,"missing":["anatomica:right_arm"],
                          "implants":[{"id":"ex:battery","variant":"big","slot":"anatomica:torso#b","chance":0.5}]},
                         {}]}"""));
        assertEquals(List.of(), errors);
        MobLoadoutDefinition def = defs.get(A);
        assertEquals(List.of("minecraft:zombie", "#minecraft:skeletons"), def.entities());
        assertEquals(0.25, def.chance());
        assertTrue(def.allowsSpawn("natural"));
        assertFalse(def.allowsSpawn("spawner"));
        assertEquals(3, def.sets().get(0).weight());
        assertEquals(0.5, def.sets().get(0).implants().get(0).chance());
        assertEquals("anatomica:torso#b", def.sets().get(0).implants().get(0).entry().slot().orElseThrow().toString());
        assertEquals(1, def.sets().get(1).weight());

        MobLoadoutDefinition plain = load(Map.of(A, """
                {"entities":"minecraft:zombie","sets":[{}]}""")).get(A);
        assertEquals(1.0, plain.chance());
        assertTrue(plain.allowsSpawn("spawner"));
    }

    @Test
    void invalidFilesAreSkippedAndNamed() {
        var defs = load(new LinkedHashMap<>(Map.of(
                A, "{\"entities\":[\"minecraft:zombie\"],\"chance\":1.5,\"sets\":[{}]}",
                B, "{\"entities\":[\"minecraft:zombie\"],\"sets\":[]}")));
        assertTrue(defs.isEmpty());
        assertEquals(2, errors.size());
        assertTrue(errors.stream().anyMatch(e -> e.contains("ex:a") && e.contains("chance")), errors.toString());
        assertTrue(errors.stream().anyMatch(e -> e.contains("ex:b") && e.contains("sets")), errors.toString());

        errors.clear();
        load(Map.of(A, """
                {"entities":["minecraft:zombie"],"sets":[{"implants":[
                  {"id":"ex:battery","part":"anatomica:torso","slot":"anatomica:torso#a"}]}]}"""));
        assertEquals(1, errors.size(), "part and slot exclude each other");
        errors.clear();
        load(Map.of(A, """
                {"entities":["minecraft:zombie"],"sets":[{"weight":0}]}"""));
        assertEquals(1, errors.size());
    }

    @Test
    void unknownImplantOnlyWarns() {
        assertEquals(1, load(Map.of(A, """
                {"entities":["minecraft:zombie"],"sets":[{"implants":[{"id":"gone:arm"}]}]}""")).size());
        assertEquals(List.of(), errors);
        assertEquals(1, warnings.size());
        assertTrue(warnings.get(0).contains("gone:arm"));
    }

    @Test
    void patchesChangeChanceAndAddSets() {
        var def = load(Map.of(A, "{\"entities\":[\"minecraft:zombie\"],\"sets\":[{}]}"), """
                {"target":"ex:a","chance":0.1,"sets":{"$add":[{"missing":["anatomica:left_arm"]}]}}""").get(A);
        assertEquals(0.1, def.chance());
        assertEquals(2, def.sets().size());
    }

    @Test
    void rollsChanceThenWeightThenEntriesPerLoadout() {
        var defs = load(Map.of(A, """
                {"entities":["minecraft:zombie"],"chance":0.5,"sets":[
                  {"weight":3,"missing":["anatomica:left_arm"]},
                  {"weight":1,"implants":[{"id":"ex:battery","chance":0.5},{"id":"ex:guardian"}]}]}"""));
        assertEquals(Loadout.EMPTY, LoadoutRoll.roll(defs.values(), rolls(0.5)));
        assertEquals(Set.of(CoreIds.LEFT_ARM), LoadoutRoll.roll(defs.values(), rolls(0.49, 0.74)).missing());
        assertEquals(List.of(implant(TestFixtures.GUARDIAN)),
                LoadoutRoll.roll(defs.values(), rolls(0.0, 0.75, 0.5)).implants());
        assertEquals(List.of(implant(TestFixtures.BATTERY), implant(TestFixtures.GUARDIAN)),
                LoadoutRoll.roll(defs.values(), rolls(0.0, 0.999, 0.49)).implants());
    }

    @Test
    void severalLoadoutsCombineInIdOrder() {
        Map<AnatomicaId, String> files = new LinkedHashMap<>();
        files.put(B, "{\"entities\":[\"minecraft:zombie\"],\"sets\":[{\"implants\":[{\"id\":\"ex:guardian\"}]}]}");
        files.put(A, "{\"entities\":[\"minecraft:zombie\"],\"sets\":[{\"implants\":[{\"id\":\"ex:battery\"}]}]}");
        Loadout rolled = LoadoutRoll.roll(load(files).values(), rolls(0.0, 0.0));
        assertEquals(List.of(implant(TestFixtures.BATTERY), implant(TestFixtures.GUARDIAN)), rolled.implants());
    }

    @Test
    void appliesMissingThenReplacementsThenExtensionsIntoProvidedSlots() {
        BodyState body = apply(new Loadout(Set.of(CoreIds.LEFT_ARM, CoreIds.RIGHT_LEG), List.of(
                implant(TestFixtures.ARM_BLADE), onPart(TestFixtures.CYBER_ARM, CoreIds.LEFT_ARM))));
        assertEquals(List.of(), skipped);
        assertEquals(List.of(TestFixtures.CYBER_ARM, TestFixtures.ARM_BLADE), implantsOf(body));
        assertEquals(CorePartState.REPLACED, body.parts().get(CoreIds.LEFT_ARM).state());
        assertEquals(CorePartState.MISSING, body.parts().get(CoreIds.RIGHT_LEG).state());
    }

    @Test
    void whatDoesNotFitIsSkippedAndTheRestStays() {
        BodyState body = apply(new Loadout(Set.of(AnatomicaId.of("ex", "tail")), List.of(
                onPart(TestFixtures.CYBER_ARM, CoreIds.LEFT_ARM), onPart(TestFixtures.CYBER_ARM, CoreIds.LEFT_ARM),
                implant(TestFixtures.BATTERY), implant(TestFixtures.GUARDIAN), implant(TestFixtures.BATTERY),
                implant(TestFixtures.BATTERY),
                implant(AnatomicaId.of("gone", "x")), onPart(TestFixtures.BATTERY, CoreIds.TORSO))));
        assertEquals(List.of(TestFixtures.CYBER_ARM, TestFixtures.BATTERY, TestFixtures.GUARDIAN,
                TestFixtures.BATTERY), implantsOf(body), "two torso slots and the open arm slot");
        assertEquals(5, skipped.size(), skipped.toString());
    }

    @Test
    void conditionsApplyAsInProcedures() {
        BodyState body = apply(new Loadout(Set.of(), List.of(
                implant(TestFixtures.SECONDARY_HEART), implant(TestFixtures.SECONDARY_HEART))));
        assertEquals(1, body.implants().size());
        assertEquals(1, skipped.size());
    }

    @Test
    void replacementWithoutPartTakesTheFirstTargetNotReplacedYet() {
        BodyState body = apply(new Loadout(Set.of(), List.of(
                implant(TestFixtures.CYBER_ARM), implant(TestFixtures.CYBER_ARM))));
        assertEquals(CorePartState.REPLACED, body.parts().get(CoreIds.LEFT_ARM).state());
        assertEquals(CorePartState.REPLACED, body.parts().get(CoreIds.RIGHT_ARM).state());
    }
}
