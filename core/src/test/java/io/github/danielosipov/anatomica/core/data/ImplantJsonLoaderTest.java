package io.github.danielosipov.anatomica.core.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.body.BodySchema;
import io.github.danielosipov.anatomica.core.body.ImplantKind;
import io.github.danielosipov.anatomica.core.condition.ConditionParser;
import io.github.danielosipov.anatomica.core.condition.ConditionTypeRegistry;
import io.github.danielosipov.anatomica.core.data.BodySchemaJsonLoader.NamedJson;
import io.github.danielosipov.anatomica.core.death.DeathRouting;
import io.github.danielosipov.anatomica.core.death.OnDeath;
import io.github.danielosipov.anatomica.core.implant.ArmModel;
import io.github.danielosipov.anatomica.core.implant.CuboidSpec;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import io.github.danielosipov.anatomica.core.implant.ImplantVisual;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import io.github.danielosipov.anatomica.core.effect.EffectParser;
import io.github.danielosipov.anatomica.core.effect.EffectTypeRegistry;
import io.github.danielosipov.anatomica.core.maturation.MaturationDefinition;
import io.github.danielosipov.anatomica.core.resource.ImplantResourceUse;
import io.github.danielosipov.anatomica.core.resource.ResourceDefinition;
import io.github.danielosipov.anatomica.core.time.ClockKind;
import java.util.OptionalDouble;
import org.junit.jupiter.api.Test;

class ImplantJsonLoaderTest {
    private static final BodySchema SCHEMA = AnatomicaDataPack.builtInDefault().schema();
    private static final ConditionParser PARSER = new ConditionParser(ConditionTypeRegistry.builtIns());
    private static final AnatomicaId ARM_MOUNT = AnatomicaId.of("ex", "arm_mount");
    private static final AnatomicaId CYBER_ARM = AnatomicaId.of("ex", "cyber_arm");
    private static final AnatomicaId BLADE = AnatomicaId.of("ex", "arm_blade");
    private static final AnatomicaId SECONDARY_HEART = AnatomicaId.of("ex", "secondary_heart");

    private static NamedJson named(String source, String json) {
        return new NamedJson(source, JsonParser.parseString(json).getAsJsonObject());
    }

    private static Map<AnatomicaId, NamedJson> baseImplants() {
        Map<AnatomicaId, NamedJson> m = new LinkedHashMap<>();
        m.put(CYBER_ARM, named("ex:cyber_arm", """
                { "schema_version": 1, "kind": "replacement", "targets": ["anatomica:right_arm"],
                  "tags": ["ex:mechanical"], "custom_model_data": 7,
                  "provided_slots": { "forearm": {"category": "ex:arm_mount"}, "palm": {} },
                  "_source": "doc" }"""));
        m.put(BLADE, named("ex:arm_blade", """
                { "kind": "extension", "slot_categories": ["ex:arm_mount"],
                  "conditions": {"type":"anatomica:not","term":{"type":"anatomica:has_implant","implant":"self"}} }"""));
        m.put(SECONDARY_HEART, named("ex:secondary_heart", """
                { "kind": "extension",
                  "effects": { "circ": {"type":"anatomica:provides_function","function":"anatomica:circulation"} } }"""));
        return m;
    }

    private static ImplantJsonLoader.Result load(Map<AnatomicaId, NamedJson> implants, List<NamedJson> patches,
                                                 List<String> errors) {
        return ImplantJsonLoader.load(implants, patches, SCHEMA, Set.of(ARM_MOUNT), PARSER, errors::add);
    }

    @Test
    void parsesReplacementExtensionAndProvidedFunctions() {
        List<String> errors = new ArrayList<>();
        Map<AnatomicaId, ImplantDefinition> defs = load(baseImplants(), List.of(), errors).implants();
        assertEquals(List.of(), errors);
        assertEquals(3, defs.size());

        ImplantDefinition arm = defs.get(CYBER_ARM);
        assertEquals(ImplantKind.REPLACEMENT, arm.kind());
        assertEquals(Set.of(CoreIds.RIGHT_ARM), arm.targets());
        assertTrue(arm.inheritFunctions());
        assertEquals(7, arm.customModelData().getAsInt());
        assertEquals(Set.of("forearm", "palm"), arm.providedSlots().keySet());
        assertEquals(ARM_MOUNT, arm.providedSlots().get("forearm").category().orElseThrow());
        assertTrue(arm.providedSlots().get("palm").category().isEmpty());

        assertEquals(Set.of(ARM_MOUNT), defs.get(BLADE).slotCategories());
        assertTrue(defs.get(BLADE).condition().isPresent());

        ImplantDefinition heart = defs.get(SECONDARY_HEART);
        assertEquals(Set.of(CoreIds.CIRCULATION), heart.providedFunctions());
        assertEquals(Set.of(CoreIds.CIRCULATION), heart.effectSet().providedFunctions());
    }

    @Test
    void unknownEffectTypeSkipsImplantWithField() {
        Map<AnatomicaId, NamedJson> implants = baseImplants();
        implants.put(SECONDARY_HEART, named("ex:secondary_heart", """
                { "kind": "extension", "effects": { "later": {"type":"ex:m3_effect","power":2} } }"""));
        List<String> errors = new ArrayList<>();
        assertFalse(load(implants, List.of(), errors).implants().containsKey(SECONDARY_HEART));
        assertTrue(errors.get(0).contains("effects.later.type"), errors.toString());
    }

    @Test
    void parsesResourceUsesMaturationAndValidatesAbilityCosts() {
        AnatomicaId energy = AnatomicaId.of("ex", "energy");
        AnatomicaId capacity = AnatomicaId.of("ex", "capacity");
        Map<AnatomicaId, ResourceDefinition> resources = Map.of(
                energy, new ResourceDefinition.Pool(energy, 10.0, 0.0, OptionalDouble.empty()),
                capacity, new ResourceDefinition.Allocation(capacity, 4.0, List.of()));
        Map<AnatomicaId, NamedJson> implants = new LinkedHashMap<>();
        implants.put(CYBER_ARM, named("ex:cyber_arm", """
                { "kind": "replacement", "targets": ["anatomica:right_arm"],
                  "resources": { "ex:capacity": {"cost": 3}, "ex:energy": {"max_bonus": 10, "drain_per_tick": 0.25} },
                  "maturation": { "growth": {"clock":"play_time","duration":600,"stages":[200,400,600],
                                             "extract":{"implant":"ex:seed","min_stage":3,"reset":true}} },
                  "effects": { "overdrive": {"type":"anatomica:active_ability","cooldown":40,"costs":{"ex:energy":5}} } }"""));
        implants.put(BLADE, named("ex:arm_blade", """
                { "kind": "extension", "slot_categories": ["ex:arm_mount"],
                  "effects": { "zap": {"type":"anatomica:active_ability","costs":{"ex:capacity":1}} } }"""));
        implants.put(SECONDARY_HEART, named("ex:secondary_heart", """
                { "kind": "extension", "resources": { "ex:capacity": {"drain_per_tick": 1} } }"""));
        List<String> errors = new ArrayList<>();

        Map<AnatomicaId, ImplantDefinition> defs = ImplantJsonLoader.load(implants, List.of(),
                new ImplantJsonLoader.Context(SCHEMA, Set.of(ARM_MOUNT), PARSER,
                        new EffectParser(EffectTypeRegistry.builtIns(), EffectParser.Options.ACCEPT_ALL,
                                SCHEMA.functions().keySet(), errors::add),
                        resources),
                errors::add).implants();

        ImplantDefinition arm = defs.get(CYBER_ARM);
        assertEquals(new ImplantResourceUse(3.0, 0.0, 0.0, 0.0), arm.resourceUses().get(capacity));
        assertEquals(new ImplantResourceUse(0.0, 10.0, 0.25, 0.0), arm.resourceUses().get(energy));
        MaturationDefinition growth = arm.maturation().get("growth");
        assertEquals(ClockKind.PLAY_TIME, growth.clock());
        assertEquals(List.of(200L, 400L, 600L), growth.stages());
        assertEquals(new MaturationDefinition.Output.Implant(AnatomicaId.of("ex", "seed")),
                growth.extract().orElseThrow().output());
        assertEquals(40L, arm.abilities().get(AnatomicaId.of("ex", "overdrive")).cooldownTicks());

        assertFalse(defs.containsKey(BLADE), "ability cost on an allocation is invalid");
        assertFalse(defs.containsKey(SECONDARY_HEART), "drain on an allocation is invalid");
        assertTrue(errors.stream().anyMatch(e -> e.contains("costs.ex:capacity")), errors.toString());
        assertTrue(errors.stream().anyMatch(e -> e.contains("resources.ex:capacity")), errors.toString());
    }

    @Test
    void targetedPatchesMergeInOrderAndStripTarget() {
        List<NamedJson> patches = List.of(
                named("a:patch", """
                        {"target":"ex:cyber_arm","provided_slots":{"wrist":{}},"tags":{"$add":["ex:heavy"]}}"""),
                named("b:patch", """
                        {"target":"ex:cyber_arm","provided_slots":{"forearm":null},"tags":{"$remove":["ex:heavy"]},
                         "custom_model_data":9,"inherit_functions":false}"""));
        List<String> errors = new ArrayList<>();
        var result = load(baseImplants(), patches, errors);
        ImplantDefinition arm = result.implants().get(CYBER_ARM);
        assertEquals(List.of(), errors);
        assertEquals(2, result.patchCount());
        assertEquals(Set.of("palm", "wrist"), arm.providedSlots().keySet());
        assertEquals(Set.of(AnatomicaId.of("ex", "mechanical")), arm.tags());
        assertEquals(9, arm.customModelData().getAsInt());
        assertFalse(arm.inheritFunctions());
        assertFalse(arm.rawJson().has("target"));
    }

    @Test
    void invalidImplantsAreSkippedWithFileAndFieldWhileOthersLoad() {
        Map<AnatomicaId, NamedJson> implants = baseImplants();
        implants.put(AnatomicaId.of("ex", "bad_target"), named("ex:bad_target",
                "{\"kind\":\"replacement\",\"targets\":[\"anatomica:brain\"]}"));
        implants.put(AnatomicaId.of("ex", "bad_category"), named("ex:bad_category",
                "{\"kind\":\"extension\",\"slot_categories\":[\"ex:nope\"]}"));
        implants.put(AnatomicaId.of("ex", "future"), named("ex:future",
                "{\"schema_version\":2,\"kind\":\"extension\"}"));
        implants.put(AnatomicaId.of("ex", "bad_slot"), named("ex:bad_slot",
                "{\"kind\":\"extension\",\"provided_slots\":{\"Port#1\":{}}}"));
        implants.put(AnatomicaId.of("ex", "bad_fn"), named("ex:bad_fn",
                "{\"kind\":\"extension\",\"effects\":{\"x\":{\"type\":\"anatomica:provides_function\",\"function\":\"ex:none\"}}}"));
        List<NamedJson> patches = List.of(named("orphan:patch", "{\"target\":\"ex:ghost\",\"tags\":[]}"),
                named("untargeted:patch", "{\"tags\":[]}"));

        List<String> errors = new ArrayList<>();
        var defs = load(implants, patches, errors).implants();

        assertEquals(Set.of(CYBER_ARM, BLADE, SECONDARY_HEART), defs.keySet());
        assertEquals(7, errors.size(), errors.toString());
        assertTrue(errors.stream().anyMatch(e -> e.contains("ex:bad_target") && e.contains("targets")), errors.toString());
        assertTrue(errors.stream().anyMatch(e -> e.contains("ex:bad_category") && e.contains("slot_categories")));
        assertTrue(errors.stream().anyMatch(e -> e.contains("ex:future") && e.contains("schema_version")));
        assertTrue(errors.stream().anyMatch(e -> e.contains("ex:bad_fn") && e.contains("effects.x.function")));
        assertTrue(errors.stream().anyMatch(e -> e.contains("ex:bad_slot") && e.contains("provided_slots")), errors.toString());
        assertTrue(errors.stream().anyMatch(e -> e.contains("orphan:patch") && e.contains("ex:ghost")));
        assertTrue(errors.stream().anyMatch(e -> e.contains("untargeted:patch") && e.contains("target")));
    }

    @Test
    void parsesVisualBlockWithDefaultsAndCuboids() {
        Map<AnatomicaId, NamedJson> implants = baseImplants();
        implants.put(CYBER_ARM, named("ex:cyber_arm", """
                { "kind": "replacement", "targets": ["anatomica:right_arm"],
                  "visual": { "texture": "ex:textures/entity/cyber_arm.png", "arm_model": "slim", "outer_layer": false,
                    "cuboids": { "plate": { "from": [-3, -2, -2.5], "size": [4, 5, 5], "uv": [8, 4],
                      "texture": "ex:textures/entity/plate.png", "texture_size": [32, 16],
                      "pivot": [0, 1, 0], "rotation": [0, 0, 22.5], "inflate": 0.1 } } } }"""));
        implants.put(BLADE, named("ex:arm_blade", """
                { "kind": "extension", "slot_categories": ["ex:arm_mount"], "visual": {} }"""));
        List<String> errors = new ArrayList<>();
        Map<AnatomicaId, ImplantDefinition> defs = load(implants, List.of(), errors).implants();
        assertEquals(List.of(), errors);

        ImplantVisual arm = defs.get(CYBER_ARM).visual().orElseThrow();
        assertEquals(AnatomicaId.parse("ex:textures/entity/cyber_arm.png"), arm.texture().orElseThrow());
        assertEquals(ArmModel.SLIM, arm.armModel());
        assertFalse(arm.outerLayer());
        CuboidSpec plate = arm.cuboids().get("plate");
        assertEquals(new CuboidSpec.Vec3(-3f, -2f, -2.5f), plate.from());
        assertEquals(new CuboidSpec.Vec3(4f, 5f, 5f), plate.size());
        assertEquals(8, plate.u());
        assertEquals(4, plate.v());
        assertEquals(AnatomicaId.parse("ex:textures/entity/plate.png"), plate.texture());
        assertEquals(32, plate.textureWidth());
        assertEquals(16, plate.textureHeight());
        assertEquals(new CuboidSpec.Vec3(0f, 1f, 0f), plate.pivot());
        assertEquals(new CuboidSpec.Vec3(0f, 0f, 22.5f), plate.rotation());
        assertEquals(0.1f, plate.inflate(), 1e-6f);
        assertFalse(plate.mirror(), "a box looks the same on both sides unless it asks for mirroring");

        ImplantVisual blade = defs.get(BLADE).visual().orElseThrow();
        assertTrue(blade.texture().isEmpty());
        assertEquals(ArmModel.WEARER, blade.armModel());
        assertTrue(blade.outerLayer());
        assertTrue(blade.cuboids().isEmpty());

        assertTrue(defs.get(SECONDARY_HEART).visual().isEmpty(), "no visual block means invisible to others");
    }

    @Test
    void mirrorAndCenterArePerCuboidAndReachClients() {
        Map<AnatomicaId, NamedJson> implants = baseImplants();
        implants.put(BLADE, named("ex:arm_blade", """
                { "kind": "extension", "slot_categories": ["ex:arm_mount"], "visual": { "cuboids": {
                  "edge": { "from": [0,0,0], "size": [1,1,1], "texture": "ex:textures/entity/b.png", "texture_size": [16,16],
                            "mirror": true },
                  "ring": { "from": [0,0,0], "size": [1,1,1], "texture": "ex:textures/entity/b.png", "texture_size": [16,16],
                            "center": true } } } }"""));
        List<String> errors = new ArrayList<>();
        ImplantDefinition blade = load(implants, List.of(), errors).implants().get(BLADE);
        assertEquals(List.of(), errors);
        for (ImplantDefinition def : List.of(blade, onClient(blade))) {
            Map<String, CuboidSpec> cuboids = def.visual().orElseThrow().cuboids();
            assertTrue(cuboids.get("edge").mirror() && !cuboids.get("edge").center());
            assertTrue(cuboids.get("ring").center() && !cuboids.get("ring").mirror());
        }
    }

    @Test
    void anImplantAndEachVariantCanNameItsOwnItem() {
        Map<AnatomicaId, NamedJson> implants = baseImplants();
        implants.put(BLADE, named("ex:arm_blade", """
                { "kind": "extension", "slot_categories": ["ex:arm_mount"], "item": "ex:blade",
                  "variants": { "rusty": { "item": "ex:rusty_blade" }, "sharp": {} } }"""));
        AnatomicaId bad = AnatomicaId.of("ex", "bad_item");
        implants.put(bad, named("ex:bad_item", """
                { "kind": "extension", "item": "#ex:blades" }"""));
        List<String> errors = new ArrayList<>();
        Map<AnatomicaId, ImplantDefinition> defs = load(implants, List.of(), errors).implants();

        ImplantDefinition blade = defs.get(BLADE);
        assertEquals(Optional.of(AnatomicaId.of("ex", "blade")), blade.item());
        assertEquals(Optional.of(AnatomicaId.of("ex", "rusty_blade")), blade.variant(Optional.of("rusty")).item());
        assertEquals(Optional.of(AnatomicaId.of("ex", "blade")), blade.variant(Optional.of("sharp")).item());
        assertEquals(Optional.empty(), defs.get(CYBER_ARM).item());
        assertEquals(blade.item(), onClient(blade).item(), "the creative tab is built on the client");
        assertFalse(defs.containsKey(bad), "a tag is not one item");
        assertEquals(1, errors.size(), errors.toString());
    }

    @Test
    void usingAnImplantItemAttachesItOnlyIfTheDefinitionSaysSo() {
        Map<AnatomicaId, NamedJson> implants = baseImplants();
        implants.put(BLADE, named("ex:arm_blade", """
                { "kind": "extension", "slot_categories": ["ex:arm_mount"], "attach_on_use": true,
                  "variants": { "surgical": { "attach_on_use": false }, "sharp": {} } }"""));
        List<String> errors = new ArrayList<>();
        Map<AnatomicaId, ImplantDefinition> defs = load(implants, List.of(), errors).implants();
        assertEquals(List.of(), errors);
        assertFalse(defs.get(CYBER_ARM).attachOnUse());
        for (ImplantDefinition blade : List.of(defs.get(BLADE), onClient(defs.get(BLADE)))) {
            assertTrue(blade.attachOnUse());
            assertTrue(blade.variant(Optional.of("sharp")).attachOnUse());
            assertFalse(blade.variant(Optional.of("surgical")).attachOnUse());
        }
    }

    private static ImplantDefinition onClient(ImplantDefinition def) {
        return ImplantJsonLoader.parseClient(def.id(),
                new NamedJson("client", ImplantJsonLoader.clientProjection(def)), SCHEMA, Set.of(ARM_MOUNT));
    }

    @Test
    void visualCuboidsAreIdKeyedForPatches() {
        Map<AnatomicaId, NamedJson> implants = baseImplants();
        implants.put(BLADE, named("ex:arm_blade", """
                { "kind": "extension", "slot_categories": ["ex:arm_mount"], "visual": { "cuboids": {
                  "edge": { "from": [0,0,0], "size": [1,1,1], "texture": "ex:textures/entity/b.png", "texture_size": [16,16] },
                  "hilt": { "from": [0,0,0], "size": [1,2,1], "texture": "ex:textures/entity/b.png", "texture_size": [16,16] } } } }"""));
        List<NamedJson> patches = List.of(named("p:patch", """
                {"target":"ex:arm_blade","visual":{"cuboids":{"edge":null,
                 "tip":{"from":[0,4,0],"size":[1,1,1],"texture":"ex:textures/entity/b.png","texture_size":[16,16]}}}}"""));
        List<String> errors = new ArrayList<>();
        ImplantVisual visual = load(implants, patches, errors).implants().get(BLADE).visual().orElseThrow();
        assertEquals(List.of(), errors);
        assertEquals(Set.of("hilt", "tip"), visual.cuboids().keySet());
    }

    @Test
    void invalidVisualsAreSkippedWithField() {
        Map<AnatomicaId, NamedJson> implants = baseImplants();
        implants.put(AnatomicaId.of("ex", "flat"), named("ex:flat", """
                { "kind": "extension", "visual": { "cuboids": { "c": { "from": [0,0,0], "size": [1,0,1],
                  "texture": "ex:textures/entity/b.png", "texture_size": [16,16] } } } }"""));
        implants.put(AnatomicaId.of("ex", "tiny_tex"), named("ex:tiny_tex", """
                { "kind": "extension", "visual": { "cuboids": { "c": { "from": [0,0,0], "size": [1,1,1],
                  "texture": "ex:textures/entity/b.png", "texture_size": [0,16] } } } }"""));
        implants.put(AnatomicaId.of("ex", "no_tex"), named("ex:no_tex", """
                { "kind": "extension", "visual": { "cuboids": { "c": { "from": [0,0,0], "size": [1,1,1] } } } }"""));
        implants.put(AnatomicaId.of("ex", "ext_skin"), named("ex:ext_skin", """
                { "kind": "extension", "visual": { "texture": "ex:textures/entity/skin.png" } }"""));
        implants.put(AnatomicaId.of("ex", "eye_skin"), named("ex:eye_skin", """
                { "kind": "replacement", "targets": ["anatomica:left_eye"],
                  "visual": { "texture": "ex:textures/entity/skin.png" } }"""));
        implants.put(AnatomicaId.of("ex", "bad_model"), named("ex:bad_model", """
                { "kind": "replacement", "targets": ["anatomica:left_arm"], "visual": { "arm_model": "chunky" } }"""));
        List<String> errors = new ArrayList<>();
        var defs = load(implants, List.of(), errors).implants();

        assertEquals(Set.of(CYBER_ARM, BLADE, SECONDARY_HEART), defs.keySet());
        assertTrue(errors.stream().anyMatch(e -> e.contains("ex:flat") && e.contains("visual.cuboids.c.size")), errors.toString());
        assertTrue(errors.stream().anyMatch(e -> e.contains("ex:tiny_tex") && e.contains("visual.cuboids.c.texture_size")), errors.toString());
        assertTrue(errors.stream().anyMatch(e -> e.contains("ex:no_tex") && e.contains("visual.cuboids.c.texture")), errors.toString());
        assertTrue(errors.stream().anyMatch(e -> e.contains("ex:ext_skin") && e.contains("visual.texture")), errors.toString());
        assertTrue(errors.stream().anyMatch(e -> e.contains("ex:eye_skin") && e.contains("visual.texture")), errors.toString());
        assertTrue(errors.stream().anyMatch(e -> e.contains("ex:bad_model") && e.contains("visual.arm_model")), errors.toString());
    }

    @Test
    void parsesOnDeathRoutingWithDefaultsAndRejectsUnknownValues() {
        Map<AnatomicaId, NamedJson> implants = baseImplants();
        implants.put(AnatomicaId.of("ex", "gland"), named("ex:gland", """
                { "kind": "extension", "on_death": {"keep_inventory": "drop", "no_keep_inventory": "destroy"} }"""));
        implants.put(AnatomicaId.of("ex", "half"), named("ex:half", """
                { "kind": "extension", "on_death": {"no_keep_inventory": "keep"} }"""));
        implants.put(AnatomicaId.of("ex", "lucky"), named("ex:lucky", """
                { "kind": "extension", "on_death": {"no_keep_inventory": {"route": "drop", "chance": 0.25}} }"""));
        implants.put(AnatomicaId.of("ex", "loot"), named("ex:loot", """
                { "kind": "extension", "on_death": {"no_keep_inventory": "keep",
                  "mob": {"route": "drop", "chance": 0.1}} }"""));
        implants.put(AnatomicaId.of("ex", "odd"), named("ex:odd", """
                { "kind": "extension", "on_death": {"keep_inventory": {"route": "keep", "chance": 0.25}} }"""));
        implants.put(AnatomicaId.of("ex", "bad"), named("ex:bad", """
                { "kind": "extension", "on_death": {"keep_inventory": "explode"} }"""));
        List<String> errors = new ArrayList<>();

        Map<AnatomicaId, ImplantDefinition> defs = load(implants, List.of(), errors).implants();

        var routing = DeathRouting.class;
        assertEquals(new OnDeath(
                DeathRouting.DROP,
                DeathRouting.DESTROY), defs.get(AnatomicaId.of("ex", "gland")).onDeath());
        assertEquals(new OnDeath(
                DeathRouting.KEEP,
                DeathRouting.KEEP), defs.get(AnatomicaId.of("ex", "half")).onDeath());
        assertEquals(OnDeath.DEFAULT, defs.get(CYBER_ARM).onDeath());
        assertEquals(new OnDeath.Entry(
                DeathRouting.DROP, 0.25),
                defs.get(AnatomicaId.of("ex", "lucky")).onDeath().noKeepInventory());
        assertEquals(new OnDeath.Entry(DeathRouting.DROP, 0.25), defs.get(AnatomicaId.of("ex", "lucky")).onDeath().mob(),
                "mobs follow no_keep_inventory unless the implant says otherwise");
        OnDeath loot = defs.get(AnatomicaId.of("ex", "loot")).onDeath();
        assertEquals(new OnDeath.Entry(DeathRouting.DROP, 0.1), loot.mob());
        assertEquals(new OnDeath.Entry(DeathRouting.KEEP, 1.0), loot.noKeepInventory());
        assertFalse(defs.containsKey(AnatomicaId.of("ex", "bad")));
        assertFalse(defs.containsKey(AnatomicaId.of("ex", "odd")), "a chance only makes sense when leaving the body");
        assertEquals(2, errors.size(), errors.toString());
        assertTrue(errors.getFirst().contains("on_death.keep_inventory"), errors.getFirst());
        assertTrue(routing.isEnum());
    }
}
