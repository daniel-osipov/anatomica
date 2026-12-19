package io.github.danielosipov.anatomica.example;

import com.mojang.logging.LogUtils;
import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.api.AnatomicaRegistries;
import io.github.danielosipov.anatomica.api.body.BodyParts;
import io.github.danielosipov.anatomica.api.body.Functions;
import io.github.danielosipov.anatomica.api.body.PartOrigin;
import io.github.danielosipov.anatomica.api.body.PartView;
import io.github.danielosipov.anatomica.api.condition.ConditionType;
import io.github.danielosipov.anatomica.api.effect.EffectType;
import io.github.danielosipov.anatomica.api.procedure.ProcedureEvent;
import io.github.danielosipov.anatomica.api.procedure.ProcedureStepType;
import io.github.danielosipov.anatomica.api.runtime.ResourceDepletedEvent;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;

/**
 * Example consumer mod that compiles strictly against {@code anatomica-api}.
 */
@Mod(AnatomicaExampleMod.MOD_ID)
public final class AnatomicaExampleMod {
    public static final String MOD_ID = "anatomica_example";
    private static final Logger LOGGER = LogUtils.getLogger();

    public static final ResourceLocation SURGICAL_RISK_CODE =
            ResourceLocation.fromNamespaceAndPath(MOD_ID, "surgical_risk");

    private static final DeferredRegister<ConditionType> CONDITION_TYPES =
            DeferredRegister.create(AnatomicaRegistries.CONDITION_TYPE, MOD_ID);

    private static final DeferredRegister<ProcedureStepType> STEP_TYPES =
            DeferredRegister.create(AnatomicaRegistries.PROCEDURE_STEP_TYPE, MOD_ID);

    private static final DeferredRegister<EffectType> EFFECT_TYPES =
            DeferredRegister.create(AnatomicaRegistries.EFFECT_TYPE, MOD_ID);

    private static final DeferredRegister<Attribute> ATTRIBUTES = DeferredRegister.create(Registries.ATTRIBUTE, MOD_ID);

    /** Added to the max of the energy pool: {@code "max_attribute"} in {@code anatomica/resource/energy.json}. */
    public static final DeferredHolder<Attribute, Attribute> MAX_ENERGY = ATTRIBUTES.register("max_energy",
            () -> new RangedAttribute("attribute.name.anatomica_example.max_energy", 0.0, 0.0, 1024.0).setSyncable(true));

    public static final ResourceLocation ENERGY = ResourceLocation.fromNamespaceAndPath(MOD_ID, "energy");
    public static final ResourceLocation OVERCLOCK_CHIP = ResourceLocation.fromNamespaceAndPath(MOD_ID, "overclock_chip");
    /** How long the example shuts the overclock chip down once its energy runs dry. */
    static final int CHIP_SHUTDOWN_TICKS = 200;

    static {
        CONDITION_TYPES.register("tagged_at_most", TaggedAtMostCondition::new);
        STEP_TYPES.register("swap_heart", SwapHeartStep::new);
        EFFECT_TYPES.register("leap", LeapEffectType::new);
    }

    public AnatomicaExampleMod(IEventBus modBus) {
        modBus.addListener(this::onCommonSetup);
        modBus.addListener(ExampleApiGameTests::register);
        CONDITION_TYPES.register(modBus);
        STEP_TYPES.register(modBus);
        EFFECT_TYPES.register(modBus);
        ATTRIBUTES.register(modBus);
        modBus.addListener((EntityAttributeModificationEvent event) -> event.add(EntityType.PLAYER, MAX_ENERGY));
        ExampleInspector.ITEMS.register(modBus);
        ExampleImplantItems.ITEMS.register(modBus);
        NeoForge.EVENT_BUS.addListener(AnatomicaExampleMod::onValidate);
        NeoForge.EVENT_BUS.addListener(AnatomicaExampleMod::onResourceDepleted);
        NeoForge.EVENT_BUS.addListener(ExampleDeathHandlers::onImplantDeath);
        NeoForge.EVENT_BUS.addListener(ExampleMobBodies::onAssign);
        NeoForge.EVENT_BUS.addListener(ExampleDeathHandlers::onFunctionChange);
        NeoForge.EVENT_BUS.addListener(ExampleDeathHandlers::onDeficitActivated);
        NeoForge.EVENT_BUS.addListener(ExampleDeathHandlers::onDeficitDeactivated);
    }

    /** Example hook: any procedure with a surgeon carries a surgical-risk warning. */
    private static void onValidate(ProcedureEvent.Validate event) {
        if (event.procedure().surgeon().isPresent()) {
            event.addWarning(SURGICAL_RISK_CODE.toString(),
                    Component.translatableWithFallback("anatomica_example.surgical_risk", "Surgery may fail"));
        }
    }

    /** Example reaction to a depleted pool: the library only fires the event, mods decide what it means. */
    private static void onResourceDepleted(ResourceDepletedEvent event) {
        if (!event.resource().equals(ENERGY)) {
            return;
        }
        AnatomicaApi.body(event.holder()).ifPresent(body -> body.implants().stream()
                .filter(inst -> inst.implantId().equals(OVERCLOCK_CHIP) && inst.active())
                .forEach(inst -> AnatomicaApi.runtime().disable(event.holder(), inst.instanceId(), CHIP_SHUTDOWN_TICKS)));
    }

    private void onCommonSetup(FMLCommonSetupEvent event) {
        LOGGER.info("Anatomica Example Mod setup complete (Anatomica available: {})", AnatomicaApi.isAvailable());
    }

    /** Sample API-only query helper exercising BodyParts and Functions. */
    public static boolean canSeeLeftAndHasLeftArm(Player player) {
        return AnatomicaApi.body(player)
                .map(body -> body.hasFunction(Functions.LEFT_SIGHT)
                        && body.part(BodyParts.LEFT_ARM).map(part -> !part.isMissing()).orElse(false))
                .orElse(false);
    }

    /** Sample API-only query helper inspecting unmodified self-origin state. */
    public static boolean isPureNaturalLeftArm(Player player) {
        return AnatomicaApi.body(player)
                .filter(body -> body.isUnmodified())
                .flatMap(body -> body.part(BodyParts.LEFT_ARM))
                .filter(PartView::isNatural)
                .flatMap(PartView::origin)
                .map(origin -> origin instanceof PartOrigin.Self || origin.isSelfFor(player.getUUID()))
                .orElse(false);
    }
}
