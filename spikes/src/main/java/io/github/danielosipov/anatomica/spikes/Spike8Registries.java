package io.github.danielosipov.anatomica.spikes;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.danielosipov.anatomica.core.data.ComposableJsonMerge;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomModelData;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NewRegistryEvent;
import net.neoforged.neoforge.registries.RegistryBuilder;

/**
 * Spike 8: custom code registry, implant data component with unknown IDs, custom_model_data,
 * and cross-namespace implant loading with targeted composable patches.
 */
public final class Spike8Registries {
    /** Stand-in for {@code anatomica:condition_type}. */
    public interface SpikeConditionType {
        boolean test(JsonObject params);
    }

    public static final ResourceKey<Registry<SpikeConditionType>> CONDITION_TYPE_KEY =
            ResourceKey.createRegistryKey(id("condition_type"));
    public static final Registry<SpikeConditionType> CONDITION_TYPES =
            new RegistryBuilder<>(CONDITION_TYPE_KEY).sync(false).create();

    private static final DeferredRegister<SpikeConditionType> OWN_CONDITIONS =
            DeferredRegister.create(CONDITION_TYPE_KEY, AnatomicaSpikesMod.MOD_ID);
    /** Simulates a second mod registering into the library's registry under its own namespace. */
    private static final DeferredRegister<SpikeConditionType> FOREIGN_CONDITIONS =
            DeferredRegister.create(CONDITION_TYPE_KEY, "spike_other");

    public static final DeferredHolder<SpikeConditionType, SpikeConditionType> ALWAYS =
            OWN_CONDITIONS.register("always", () -> params -> true);
    public static final DeferredHolder<SpikeConditionType, SpikeConditionType> FLAG =
            FOREIGN_CONDITIONS.register("flag", () -> params -> params.has("flag") && params.get("flag").getAsBoolean());

    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, AnatomicaSpikesMod.MOD_ID);
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ResourceLocation>> IMPLANT_ID =
            COMPONENTS.registerComponentType("implant", b -> b
                    .persistent(ResourceLocation.CODEC)
                    .networkSynchronized(ResourceLocation.STREAM_CODEC));

    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(AnatomicaSpikesMod.MOD_ID);
    public static final DeferredItem<Item> IMPLANT_ITEM = ITEMS.registerItem("implant", SpikeImplantItem::new);

    private static volatile Map<ResourceLocation, JsonObject> implants = Map.of();
    public static final AtomicInteger SYNC_EVENTS = new AtomicInteger();

    private Spike8Registries() {}

    public static void register(IEventBus modBus) {
        modBus.addListener(Spike8Registries::onNewRegistry);
        OWN_CONDITIONS.register(modBus);
        FOREIGN_CONDITIONS.register(modBus);
        COMPONENTS.register(modBus);
        ITEMS.register(modBus);
    }

    private static void onNewRegistry(NewRegistryEvent event) {
        event.register(CONDITION_TYPES);
    }

    public static void onAddReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new ImplantReloadListener());
    }

    public static void onDatapackSync(OnDatapackSyncEvent event) {
        SYNC_EVENTS.incrementAndGet();
    }

    public static Map<ResourceLocation, JsonObject> implants() {
        return implants;
    }

    static void overrideImplantsForTest(Map<ResourceLocation, JsonObject> override) {
        implants = Map.copyOf(override);
    }

    /** Builds a stack for {@code implantId}, copying {@code custom_model_data} from its definition when known. */
    public static ItemStack createStack(ResourceLocation implantId) {
        ItemStack stack = new ItemStack(IMPLANT_ITEM.get());
        stack.set(IMPLANT_ID.get(), implantId);
        JsonObject def = implants.get(implantId);
        if (def != null && def.has("custom_model_data")) {
            stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(def.get("custom_model_data").getAsInt()));
        }
        return stack;
    }

    public static Component describe(ItemStack stack) {
        ResourceLocation id = stack.get(IMPLANT_ID.get());
        if (id == null) {
            return Component.literal("No implant");
        }
        return implants.containsKey(id)
                ? Component.literal("Implant " + id)
                : Component.literal("Unknown implant " + id);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(AnatomicaSpikesMod.MOD_ID, path);
    }

    private static final class SpikeImplantItem extends Item {
        SpikeImplantItem(Properties properties) {
            super(properties);
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
            tooltip.add(describe(stack));
        }
    }

    private static final class ImplantReloadListener
            extends SimplePreparableReloadListener<Map<ResourceLocation, JsonObject>> {
        private static final String IMPLANT_DIR = "anatomica/implant";
        private static final String PATCH_DIR = "anatomica/implant_patches";

        @Override
        protected Map<ResourceLocation, JsonObject> prepare(ResourceManager rm, ProfilerFiller profiler) {
            Map<ResourceLocation, JsonObject> loaded = new LinkedHashMap<>();
            for (Map.Entry<ResourceLocation, JsonObject> e : readSorted(rm, IMPLANT_DIR)) {
                loaded.put(trim(e.getKey(), IMPLANT_DIR), e.getValue());
            }
            for (Map.Entry<ResourceLocation, JsonObject> e : readSorted(rm, PATCH_DIR)) {
                JsonObject patch = e.getValue().deepCopy();
                JsonElement target = patch.remove("target");
                if (target == null) {
                    AnatomicaSpikesMod.LOGGER.error("Spike8 patch {} has no target", e.getKey());
                    continue;
                }
                ResourceLocation targetId = ResourceLocation.parse(target.getAsString());
                JsonObject base = loaded.get(targetId);
                if (base == null) {
                    AnatomicaSpikesMod.LOGGER.warn("Spike8 patch {} targets unknown implant {}", e.getKey(), targetId);
                    continue;
                }
                loaded.put(targetId, ComposableJsonMerge.merge(base, patch));
            }
            return loaded;
        }

        @Override
        protected void apply(Map<ResourceLocation, JsonObject> prepared, ResourceManager rm, ProfilerFiller profiler) {
            implants = Map.copyOf(prepared);
            AnatomicaSpikesMod.LOGGER.info("Spike8 loaded {} implants", prepared.size());
        }

        private static ResourceLocation trim(ResourceLocation loc, String dir) {
            String path = loc.getPath().substring(dir.length() + 1);
            return ResourceLocation.fromNamespaceAndPath(loc.getNamespace(), path.substring(0, path.length() - ".json".length()));
        }

        private static List<Map.Entry<ResourceLocation, JsonObject>> readSorted(ResourceManager rm, String dir) {
            List<Map.Entry<ResourceLocation, Resource>> found =
                    new ArrayList<>(rm.listResources(dir, l -> l.getPath().endsWith(".json")).entrySet());
            found.sort(Comparator.comparing(e -> e.getKey().toString()));
            List<Map.Entry<ResourceLocation, JsonObject>> out = new ArrayList<>();
            for (Map.Entry<ResourceLocation, Resource> e : found) {
                try (Reader reader = e.getValue().openAsReader()) {
                    out.add(Map.entry(e.getKey(), JsonParser.parseReader(reader).getAsJsonObject()));
                } catch (Exception ex) {
                    AnatomicaSpikesMod.LOGGER.error("Spike8 failed reading {}: {}", e.getKey(), ex.getMessage());
                }
            }
            return out;
        }
    }
}
