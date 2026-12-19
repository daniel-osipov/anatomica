package io.github.danielosipov.anatomica.internal.content;

import com.mojang.serialization.Codec;
import io.github.danielosipov.anatomica.api.AnatomicaRegistries;
import io.github.danielosipov.anatomica.api.body.PartOrigin;
import io.github.danielosipov.anatomica.api.condition.ConditionType;
import io.github.danielosipov.anatomica.api.decay.Freshness;
import io.github.danielosipov.anatomica.api.effect.EffectType;
import io.github.danielosipov.anatomica.api.procedure.ProcedureStepType;
import io.github.danielosipov.anatomica.internal.decay.FreshnessCodecs;
import io.github.danielosipov.anatomica.core.body.PartDefinition;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.implant.ImplantCarry;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NewRegistryEvent;
import net.neoforged.neoforge.registries.RegistryBuilder;

/**
 * Library registries, item data components, items, and the creative tab.
 */
public final class AnatomicaContent {
    /** Server-only: conditions are never evaluated on clients (Spike 8). */
    public static final Registry<ConditionType> CONDITION_TYPES =
            new RegistryBuilder<>(AnatomicaRegistries.CONDITION_TYPE).sync(false).create();
    /** Procedures run on the server only, so step types are not synced either. */
    public static final Registry<ProcedureStepType> PROCEDURE_STEP_TYPES =
            new RegistryBuilder<>(AnatomicaRegistries.PROCEDURE_STEP_TYPE).sync(false).create();
    /** Custom effect actions run on the server only; clients keep them as opaque placeholders. */
    public static final Registry<EffectType> EFFECT_TYPES =
            new RegistryBuilder<>(AnatomicaRegistries.EFFECT_TYPE).sync(false).create();

    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, AnatomicaMod.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(AnatomicaMod.MOD_ID);
    private static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, AnatomicaMod.MOD_ID);

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ResourceLocation>> IMPLANT =
            COMPONENTS.registerComponentType("implant", b -> b
                    .persistent(ResourceLocation.CODEC)
                    .networkSynchronized(ResourceLocation.STREAM_CODEC));
    /** The variant of an implant item (Spec 5.1); absent on the base variant. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> VARIANT =
            COMPONENTS.registerComponentType("variant", b -> b
                    .persistent(Codec.STRING)
                    .networkSynchronized(ByteBufCodecs.STRING_UTF8));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ResourceLocation>> BODY_PART =
            COMPONENTS.registerComponentType("body_part", b -> b
                    .persistent(ResourceLocation.CODEC)
                    .networkSynchronized(ResourceLocation.STREAM_CODEC));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<PartOrigin>> ORIGIN =
            COMPONENTS.registerComponentType("origin", b -> b
                    .persistent(OriginCodecs.CODEC)
                    .networkSynchronized(OriginCodecs.STREAM_CODEC));

    /** Instance state a removed implant carries back into the next body (Spec 15.1); library-internal. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ImplantCarry>> IMPLANT_STATE =
            COMPONENTS.registerComponentType("implant_state", b -> b
                    .persistent(ImplantStateCodecs.CODEC)
                    .networkSynchronized(ImplantStateCodecs.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Freshness>> FRESHNESS =
            COMPONENTS.registerComponentType("freshness", b -> b
                    .persistent(FreshnessCodecs.CODEC)
                    .networkSynchronized(FreshnessCodecs.STREAM_CODEC));

    public static final DeferredItem<ImplantItem> IMPLANT_ITEM = ITEMS.registerItem("implant", ImplantItem::new);
    public static final DeferredItem<BodyPartItem> BODY_PART_ITEM = ITEMS.registerItem("body_part", BodyPartItem::new);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB = TABS.register("anatomica", () ->
            CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.anatomica"))
                    .icon(() -> IMPLANT_ITEM.get().getDefaultInstance())
                    .displayItems((params, output) -> {
                        AnatomicaDataPack pack = AnatomicaRuntime.body().dataPack(true);
                        pack.implants().forEach((id, def) -> {
                            output.accept(ItemServiceImpl.INSTANCE.createImplant(IdConvert.toMc(id)));
                            def.variants().keySet().forEach(variant -> output.accept(
                                    ItemServiceImpl.INSTANCE.createImplant(IdConvert.toMc(id), variant)));
                        });
                        for (PartDefinition part : pack.schema().parts().values()) {
                            if (part.removable()) {
                                output.accept(ItemServiceImpl.INSTANCE.createBodyPart(IdConvert.toMc(part.id()), PartOrigin.SELF));
                            }
                        }
                    })
                    .build());

    private AnatomicaContent() {}

    public static void register(IEventBus modBus) {
        modBus.addListener(AnatomicaContent::onNewRegistry);
        COMPONENTS.register(modBus);
        ITEMS.register(modBus);
        TABS.register(modBus);
    }

    private static void onNewRegistry(NewRegistryEvent event) {
        event.register(CONDITION_TYPES);
        event.register(PROCEDURE_STEP_TYPES);
        event.register(EFFECT_TYPES);
    }
}
