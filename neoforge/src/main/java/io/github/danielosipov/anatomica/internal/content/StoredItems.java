package io.github.danielosipov.anatomica.internal.content;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.danielosipov.anatomica.core.implant.ImplantCarry;
import io.github.danielosipov.anatomica.core.implant.StoredItem;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import java.util.Optional;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Converts an implant's source item to the opaque {@link StoredItem} an installed instance keeps, and back (Spec 15.1).
 * The carried state lives in the instance while installed, so it is split off the stack on the way in and put back on
 * the way out.
 *
 * <p>The item is kept as its NBT, written as SNBT: item JSON would narrow typed NBT inside components (an int 3 becomes
 * a byte), so consumer data would not survive. The SNBT is split into chunks, because the body is saved as NBT and one
 * {@code StringTag} holds at most 65535 bytes of modified UTF-8.
 */
public final class StoredItems {
    /** Chars per chunk: at most 3 bytes each in modified UTF-8, so a chunk stays under the 65535-byte limit. */
    private static final int CHUNK_CHARS = 65535 / 3;

    private StoredItems() {}

    /** One item of {@code stack} without its carried state, encoded; empty if it cannot be encoded. */
    public static Optional<StoredItem> store(ItemStack stack, HolderLookup.Provider registries) {
        ItemStack single = stack.copyWithCount(1);
        single.remove(AnatomicaContent.IMPLANT_STATE.get());
        String snbt;
        try {
            snbt = single.save(registries).toString();
        } catch (RuntimeException ex) {
            AnatomicaMod.LOGGER.warn("Cannot store implant item {}: {}", single, ex.getMessage());
            return Optional.empty();
        }
        JsonArray chunks = new JsonArray();
        for (int start = 0; start < snbt.length(); ) {
            int end = Math.min(start + CHUNK_CHARS, snbt.length());
            if (end < snbt.length() && Character.isHighSurrogate(snbt.charAt(end - 1))) {
                end--;
            }
            chunks.add(snbt.substring(start, end));
            start = end;
        }
        return Optional.of(StoredItem.of(chunks));
    }

    /** The state carried on {@code stack}, or none. */
    public static ImplantCarry carry(ItemStack stack) {
        ImplantCarry carry = stack.get(AnatomicaContent.IMPLANT_STATE.get());
        return carry == null ? ImplantCarry.EMPTY : carry;
    }

    /**
     * The stored item, or empty if its type or data no longer load (for example after removing its mod) or it no
     * longer carries {@code implantId}: the instance names the implant, so after a consumer update changed its item's
     * default implant component the generic item is returned instead.
     */
    public static Optional<ItemStack> restore(StoredItem item, ResourceLocation implantId,
            HolderLookup.Provider registries) {
        Optional<ItemStack> stack;
        try {
            JsonElement json = item.json();
            if (!json.isJsonArray()) {
                throw new IllegalArgumentException("expected an array of SNBT chunks");
            }
            StringBuilder snbt = new StringBuilder();
            json.getAsJsonArray().forEach(chunk -> snbt.append(chunk.getAsString()));
            stack = ItemStack.parse(registries, TagParser.parseTag(snbt.toString()));
        } catch (CommandSyntaxException | RuntimeException ex) {
            AnatomicaMod.LOGGER.warn("Stored implant item no longer loads, returning the generic implant item: {}",
                    ex.getMessage());
            return Optional.empty();
        }
        if (stack.isPresent() && !ItemServiceImpl.INSTANCE.implantId(stack.get()).equals(Optional.of(implantId))) {
            AnatomicaMod.LOGGER.warn("Stored item {} no longer carries implant {}, returning the generic implant item",
                    stack.get(), implantId);
            return Optional.empty();
        }
        return stack;
    }

    /** Puts {@code carry} on {@code stack}, or clears it when empty. */
    public static void putCarry(ItemStack stack, ImplantCarry carry) {
        if (carry.isEmpty()) {
            stack.remove(AnatomicaContent.IMPLANT_STATE.get());
        } else {
            stack.set(AnatomicaContent.IMPLANT_STATE.get(), carry);
        }
    }
}
