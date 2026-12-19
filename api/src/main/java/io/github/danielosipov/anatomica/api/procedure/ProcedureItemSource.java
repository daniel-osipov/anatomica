package io.github.danielosipov.anatomica.api.procedure;

import net.minecraft.world.item.ItemStack;

/**
 * Where the implants and body parts used by a procedure come from (a player inventory, a machine, ...).
 *
 * <p>Items stay in the source until the procedure completes, so a crash never loses them.
 */
public interface ProcedureItemSource {
    /**
     * Checks whether the source holds at least {@code expected.getCount()} items matching {@code expected}
     * (same item and components). When several steps consume the same item, the count covers all of them up to
     * the step being checked, so one item can never satisfy two steps.
     *
     * @param expected the item a procedure step consumes, with the total count needed so far
     * @return {@code true} if enough matching items are available
     */
    boolean has(ItemStack expected);

    /**
     * Removes {@code expected.getCount()} items matching {@code expected}. Called once per consuming step on
     * completion (with a count of 1), after {@link #has(ItemStack)} succeeded.
     *
     * @param expected the item a procedure step consumes
     */
    void take(ItemStack expected);

    /**
     * Called when the procedure starts; machines can stop players removing items mid-surgery.
     */
    default void lock() {
    }

    /**
     * Called when the procedure completes or aborts.
     */
    default void unlock() {
    }
}
