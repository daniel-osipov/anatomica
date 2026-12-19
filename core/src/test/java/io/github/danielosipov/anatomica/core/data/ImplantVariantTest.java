package io.github.danielosipov.anatomica.core.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.body.BodySchema;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.body.ImplantKind;
import io.github.danielosipov.anatomica.core.condition.ConditionParser;
import io.github.danielosipov.anatomica.core.condition.ConditionTypeRegistry;
import io.github.danielosipov.anatomica.core.data.BodySchemaJsonLoader.NamedJson;
import io.github.danielosipov.anatomica.core.effect.EffectParser;
import io.github.danielosipov.anatomica.core.effect.EffectTypeRegistry;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import io.github.danielosipov.anatomica.core.implant.ImplantTagFiles;
import io.github.danielosipov.anatomica.core.resource.ImplantResourceUse;
import io.github.danielosipov.anatomica.core.resource.ResourceDefinition;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Variants (Spec 5.1), implant tag files (Spec 5.2) and the {@code items} binding (Spec 14.2.1). */
class ImplantVariantTest {
    private static final BodySchema SCHEMA = AnatomicaDataPack.builtInDefault().schema();
    private static final AnatomicaId HEART = AnatomicaId.of("ex", "cyber_heart");
    private static final AnatomicaId EYE = AnatomicaId.of("ex", "cyber_eye");
    private static final AnatomicaId GLAND = AnatomicaId.of("ex", "gland");
    private static final AnatomicaId MOUNT = AnatomicaId.of("ex", "mount");
    private static final AnatomicaId ENERGY = AnatomicaId.of("ex", "energy");
    private static final AnatomicaId MECHANICAL = CoreIds.id("mechanical");
    private static final AnatomicaId RUSTY = AnatomicaId.of("ex", "rusty");
    private static final AnatomicaId PACK_TAG = AnatomicaId.of("modpack", "banned");

    private static final String HEART_JSON = """
            { "kind": "extension", "slot_categories": ["ex:mount"], "tags": ["ex:organ"],
              "resources": { "ex:energy": {"drain_per_tick": 1.0} },
              "effects": { "circ": {"type":"anatomica:provides_function","function":"anatomica:circulation"},
                           "hp": {"type":"anatomica:attribute_modifier","attribute":"minecraft:generic.max_health",
                                  "amount": 4, "operation":"add_value"} },
              "variants": {
                "scavenged": { "tags": {"$add": ["ex:rusty"]}, "resources": { "ex:energy": {"drain_per_tick": 2.0} },
                               "effects": { "hp": {"amount": 1} } },
                "stripped": { "tags": ["ex:rusty"], "effects": { "hp": null } } } }""";

    private static NamedJson named(String json) {
        return new NamedJson("test", JsonParser.parseString(json).getAsJsonObject());
    }

    private static Map<AnatomicaId, ImplantDefinition> load(Map<AnatomicaId, String> implants, List<String> patches,
            Map<AnatomicaId, List<String>> tags, List<String> errors) {
        Map<AnatomicaId, NamedJson> files = new LinkedHashMap<>();
        implants.forEach((id, json) -> files.put(id, named(json)));
        Map<AnatomicaId, List<NamedJson>> tagFiles = new LinkedHashMap<>();
        tags.forEach((id, stack) -> tagFiles.put(id, stack.stream().map(ImplantVariantTest::named).toList()));
        EffectParser effects = new EffectParser(EffectTypeRegistry.builtIns(), EffectParser.Options.ACCEPT_ALL,
                SCHEMA.functions().keySet(), errors::add);
        ImplantJsonLoader.Context context = new ImplantJsonLoader.Context(SCHEMA, Set.of(MOUNT),
                new ConditionParser(ConditionTypeRegistry.builtIns()), effects,
                Map.of(ENERGY, new ResourceDefinition.Pool(ENERGY, 10.0, 0.0, OptionalDouble.empty())));
        return ImplantJsonLoader.load(files, patches.stream().map(ImplantVariantTest::named).toList(), tagFiles,
                context, errors::add).implants();
    }

    private static Map<AnatomicaId, ImplantDefinition> heart(Map<AnatomicaId, List<String>> tags, List<String> errors) {
        return load(Map.of(HEART, HEART_JSON), List.of(), tags, errors);
    }

    private static double drain(ImplantDefinition def) {
        ImplantResourceUse use = def.resourceUses().get(ENERGY);
        return use == null ? 0.0 : use.drainPerTick();
    }

    @Test
    void aVariantIsTheBasePlusItsPatch() {
        List<String> errors = new ArrayList<>();
        ImplantDefinition base = heart(Map.of(), errors).get(HEART);
        assertEquals(List.of(), errors);
        assertEquals(Set.of("scavenged", "stripped"), base.variants().keySet());

        ImplantDefinition scavenged = base.variant(Optional.of("scavenged"));
        assertEquals(HEART, scavenged.id());
        assertEquals(Set.of(AnatomicaId.of("ex", "organ"), RUSTY), scavenged.tags());
        assertEquals(2.0, drain(scavenged));
        assertEquals(Set.of(CoreIds.CIRCULATION), scavenged.providedFunctions());
        assertEquals(Set.of("circ"), base.variant(Optional.of("stripped")).effectSet().blocks().keySet());
        assertEquals(1.0, drain(base), "the base is untouched");
    }

    @Test
    void anUnknownVariantFallsBackToTheBase() {
        ImplantDefinition base = heart(Map.of(), new ArrayList<>()).get(HEART);
        assertEquals(base, base.variant(Optional.of("gone")));
        assertEquals(base, base.variant(Optional.empty()));
        assertTrue(base.hasVariant(Optional.empty()));
        assertFalse(base.hasVariant(Optional.of("gone")));
    }

    @Test
    void thePackResolvesTheInstancesOwnVariant() {
        AnatomicaDataPack pack = AnatomicaDataPack.builtInDefault().with(DatapackSections.IMPLANTS,
                heart(Map.of(), new ArrayList<>()));
        ImplantInstanceRecord inst = ImplantInstanceRecord.builder(new UUID(0, 1), HEART, ImplantKind.EXTENSION, "x")
                .variant(Optional.of("scavenged")).build();
        assertEquals(2.0, drain(pack.implant(inst).orElseThrow()));
        assertTrue(pack.tagsOf(inst).contains(RUSTY));
        assertFalse(pack.tagsOf(HEART).contains(RUSTY));
    }

    @Test
    void implantPatchesApplyBeforeVariants() {
        List<String> errors = new ArrayList<>();
        ImplantDefinition base = load(Map.of(HEART, HEART_JSON), List.of("""
                { "target": "ex:cyber_heart", "tags": {"$add": ["modpack:banned"]},
                  "variants": { "stripped": null, "gold": { "effects": { "hp": {"amount": 9} } } } }"""),
                Map.of(), errors).get(HEART);
        assertEquals(List.of(), errors);
        assertEquals(Set.of("scavenged", "gold"), base.variants().keySet());
        assertTrue(base.variant(Optional.of("scavenged")).tags().contains(PACK_TAG));
    }

    @Test
    void aVariantCanRemoveAllTags() {
        List<String> errors = new ArrayList<>();
        ImplantDefinition base = load(Map.of(HEART, """
                { "kind": "extension", "slot_categories": ["ex:mount"], "tags": ["ex:organ"],
                  "variants": { "bare": { "tags": null } } }"""), List.of(), Map.of(), errors).get(HEART);
        assertEquals(List.of(), errors);
        assertEquals(Set.of(), base.variant(Optional.of("bare")).tags());
        assertEquals(Set.of(), synced(base).variant(Optional.of("bare")).tags());
    }

    @Test
    void aVariantFromAnImplantPatchIsStillAPatchOfTheBase() {
        List<String> errors = new ArrayList<>();
        ImplantDefinition base = load(Map.of(HEART, HEART_JSON), List.of("""
                { "target": "ex:cyber_heart", "variants": {
                    "gold": { "tags": {"$add": ["modpack:banned"]}, "effects": { "hp": null } } } }"""),
                Map.of(), errors).get(HEART);
        assertEquals(List.of(), errors);
        for (ImplantDefinition side : List.of(base, synced(base))) {
            ImplantDefinition gold = side.variant(Optional.of("gold"));
            assertEquals(Set.of(AnatomicaId.of("ex", "organ"), PACK_TAG), gold.tags());
            assertEquals(Set.of("circ"), gold.effectSet().blocks().keySet());
        }
    }

    @Test
    void implantPatchesChangeAnExistingVariantAfterItsOwnPatch() {
        List<String> errors = new ArrayList<>();
        ImplantDefinition base = load(Map.of(HEART, HEART_JSON), List.of("""
                { "target": "ex:cyber_heart", "variants": {
                    "scavenged": { "tags": {"$add": ["modpack:banned"]}, "effects": { "hp": null } } } }"""),
                Map.of(), errors).get(HEART);
        assertEquals(List.of(), errors);
        assertEquals(2.0, drain(base.variant(Optional.of("scavenged"))), "the definition's own patch still applies");
        for (ImplantDefinition side : List.of(base, synced(base))) {
            ImplantDefinition scavenged = side.variant(Optional.of("scavenged"));
            assertEquals(Set.of(AnatomicaId.of("ex", "organ"), RUSTY, PACK_TAG), scavenged.tags());
            assertEquals(Set.of("circ"), scavenged.effectSet().blocks().keySet());
        }
    }

    /** {@code def} as a client gets it: projected, sent as a JSON string and parsed again. */
    private static ImplantDefinition synced(ImplantDefinition def) {
        return ImplantJsonLoader.parseClient(def.id(),
                named(ImplantJsonLoader.clientProjection(def).toString()), SCHEMA, Set.of(MOUNT));
    }

    @Test
    void aVariantThatChangesItsStructureOrIsInvalidIsDroppedAlone() {
        List<String> errors = new ArrayList<>();
        ImplantDefinition base = load(Map.of(HEART, """
                { "kind": "extension", "slot_categories": ["ex:mount"],
                  "variants": {
                    "a": { "kind": "replacement", "targets": ["anatomica:heart"] },
                    "b": { "slot_categories": [] },
                    "c": { "variants": {} },
                    "d": { "tags": "not a list" },
                    "Bad Key": {},
                    "ok": {} } }"""), List.of(), Map.of(), errors).get(HEART);
        assertEquals(Set.of("ok"), base.variants().keySet());
        assertEquals(5, errors.size(), errors::toString);
        assertTrue(errors.stream().allMatch(e -> e.contains("variants.")), errors::toString);
    }

    @Test
    void tagFilesMergeWithInlineTagsAndReachVariants() {
        List<String> errors = new ArrayList<>();
        Map<AnatomicaId, ImplantDefinition> defs = load(
                Map.of(HEART, HEART_JSON, EYE, "{ \"kind\": \"extension\", \"tags\": [\"anatomica:mechanical\"] }",
                        GLAND, "{ \"kind\": \"extension\" }"),
                List.of(),
                Map.of(MECHANICAL, List.of("{ \"values\": [\"ex:cyber_heart\"] }"),
                        PACK_TAG, List.of("""
                                { "values": ["#anatomica:mechanical", {"id": "gone:implant", "required": false}] }""")),
                errors);
        assertEquals(List.of(), errors);
        assertEquals(Set.of(AnatomicaId.of("ex", "organ"), MECHANICAL, PACK_TAG), defs.get(HEART).tags());
        assertEquals(Set.of(MECHANICAL, PACK_TAG), defs.get(EYE).tags(), "#tags include inline members");
        assertEquals(Set.of(), defs.get(GLAND).tags());
        assertEquals(Set.of(RUSTY, MECHANICAL, PACK_TAG), defs.get(HEART).variant(Optional.of("stripped")).tags(),
                "a variant that replaces the inline tags keeps the tags of the files");
    }

    @Test
    void tagFilesStackInPackOrder() {
        List<String> warnings = new ArrayList<>();
        Map<AnatomicaId, Set<AnatomicaId>> inline = Map.of(HEART, Set.of(), EYE, Set.of(), GLAND, Set.of());
        Map<AnatomicaId, Set<AnatomicaId>> tags = ImplantTagFiles.resolve(Map.of(
                MECHANICAL, List.of(named("{ \"values\": [\"ex:cyber_heart\"] }"),
                        named("{ \"replace\": true, \"values\": [\"ex:cyber_eye\"] }"),
                        named("{ \"values\": [\"ex:gland\"], \"remove\": [\"ex:cyber_eye\"] }"))), inline, warnings::add);
        assertEquals(Map.of(GLAND, Set.of(MECHANICAL)), tags);
        assertEquals(List.of(), warnings);
    }

    @Test
    void tagCyclesUnknownEntriesAndBrokenFilesOnlyWarn() {
        List<String> warnings = new ArrayList<>();
        AnatomicaId a = AnatomicaId.of("ex", "a");
        AnatomicaId b = AnatomicaId.of("ex", "b");
        Map<AnatomicaId, Set<AnatomicaId>> tags = ImplantTagFiles.resolve(Map.of(
                a, List.of(named("{ \"values\": [\"#ex:b\", \"ex:gland\", \"gone:x\"] }")),
                b, List.of(named("{ \"values\": [\"#ex:a\"] }"), named("{ \"values\": 3 }"))),
                Map.of(GLAND, Set.of()), warnings::add);
        assertEquals(Map.of(GLAND, Set.of(a, b)), tags);
        assertTrue(warnings.stream().anyMatch(w -> w.contains("gone:x")), warnings::toString);
        assertTrue(warnings.stream().anyMatch(w -> w.contains("cycle")), warnings::toString);
        assertTrue(warnings.stream().anyMatch(w -> w.contains("values")), warnings::toString);
    }

    @Test
    void itemsAreIdsOrTags() {
        List<String> errors = new ArrayList<>();
        Map<AnatomicaId, ImplantDefinition> defs = load(Map.of(
                EYE, "{ \"kind\": \"extension\", \"items\": [\"minecraft:spider_eye\", \"#c:eyes\"] }",
                GLAND, "{ \"kind\": \"extension\", \"items\": [\"Not An Id\"] }"), List.of("""
                { "target": "ex:cyber_eye", "items": {"$add": ["minecraft:ender_eye"]} }"""), Map.of(), errors);
        assertEquals(List.of("minecraft:spider_eye", "#c:eyes", "minecraft:ender_eye"), defs.get(EYE).items());
        assertEquals(1, errors.size());
        assertFalse(defs.containsKey(GLAND));
    }

    @Test
    void theClientProjectionKeepsVariantsWithoutServerOnlyData() {
        Map<AnatomicaId, ImplantDefinition> server = load(Map.of(HEART, """
                { "kind": "extension", "slot_categories": ["ex:mount"], "items": ["minecraft:clock"],
                  "effects": { "hp": {"type":"anatomica:attribute_modifier","attribute":"x:y","amount":4,
                                      "operation":"add_value"} },
                  "variants": { "v": { "tags": ["ex:rusty"], "resources": { "ex:energy": {"drain_per_tick": 2.0} },
                    "conditions": {"type":"anatomica:has_tag","tag":"ex:rusty"},
                    "effects": { "hp": { "amount": 2,
                      "requirements": { "body": {"type":"anatomica:has_tag","tag":"ex:rusty"} } } } } } }"""),
                List.of(), Map.of(PACK_TAG, List.of("{ \"values\": [\"ex:cyber_heart\"] }")), new ArrayList<>());
        JsonObject projected = ImplantJsonLoader.clientProjection(server.get(HEART));
        JsonObject variant = projected.getAsJsonObject("variants").getAsJsonObject("v");
        assertFalse(variant.has("resources"));
        assertFalse(variant.has("conditions"));
        assertFalse(variant.toString().contains("requirements"));

        ImplantDefinition client = ImplantJsonLoader.parseClient(HEART, new NamedJson("sync", projected), SCHEMA,
                Set.of(MOUNT));
        assertEquals(Set.of(RUSTY, PACK_TAG), client.variant(Optional.of("v")).tags());
        assertEquals(List.of("minecraft:clock"), client.items());
    }
}
