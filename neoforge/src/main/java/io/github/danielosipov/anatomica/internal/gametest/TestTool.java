package io.github.danielosipov.anatomica.internal.gametest;

import static io.github.danielosipov.anatomica.internal.gametest.AnatomicaGameTests.createConnectedMockServerPlayer;

import com.google.gson.JsonParser;
import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.api.body.BodyParts;
import io.github.danielosipov.anatomica.api.body.SlotAddress;
import io.github.danielosipov.anatomica.api.procedure.ProcedureCause;
import io.github.danielosipov.anatomica.api.procedure.ProcedureItemSink;
import io.github.danielosipov.anatomica.api.procedure.ProcedureStep;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.body.ImplantKind;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.DatapackSections;
import io.github.danielosipov.anatomica.core.death.OnDeath;
import io.github.danielosipov.anatomica.core.effect.EffectParser;
import io.github.danielosipov.anatomica.core.effect.EffectTypeRegistry;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

/** A torso implant with effects made up by a test, and the player who carries it. */
final class TestTool {
    static final AnatomicaId TOOL = AnatomicaId.of("anatomica_test", "tool");
    static final SlotAddress BAY = new SlotAddress.PartSlot(BodyParts.TORSO, "bay_a");

    private TestTool() {}

    /** Runs {@code test} while the server pack has one more torso implant with {@code effects}, already installed. */
    static void withTool(ServerPlayer sp, OnDeath onDeath, String effects, Runnable test) {
        AnatomicaDataPack base = AnatomicaRuntime.body().serverDataPack();
        EffectParser parser = new EffectParser(EffectTypeRegistry.builtIns(), EffectParser.Options.ACCEPT_ALL, Set.of(),
                AnatomicaMod.LOGGER::warn);
        Map<AnatomicaId, ImplantDefinition> implants = new LinkedHashMap<>(base.implants());
        implants.put(TOOL, ImplantDefinition.builder(TOOL, ImplantKind.EXTENSION)
                .slotCategories(Set.of(AnatomicaId.of("anatomica_example", "torso_mount")))
                .effectSet(parser.parseImplantEffects("test.json", TOOL, JsonParser.parseString(effects).getAsJsonObject()))
                .onDeath(onDeath)
                .build());
        AnatomicaRuntime.body().setServerDataPack(base.with(DatapackSections.IMPLANTS, implants));
        try {
            AnatomicaApi.procedures().applyInstant(sp, List.of(ProcedureStep.addExtension(AnatomicaApi.items()
                    .createImplant(ResourceLocation.fromNamespaceAndPath(TOOL.namespace(), TOOL.path())), BAY)),
                    ProcedureItemSink.CONSUME, ProcedureCause.SURGERY).acknowledgeAll().apply();
            test.run();
        } finally {
            AnatomicaRuntime.body().setServerDataPack(base);
        }
    }

    static ServerPlayer patient(GameTestHelper helper, String name) {
        ServerPlayer sp = createConnectedMockServerPlayer(helper, name);
        sp.setGameMode(GameType.SURVIVAL);
        sp.spawnInvulnerableTime = 0;
        return sp;
    }
}
