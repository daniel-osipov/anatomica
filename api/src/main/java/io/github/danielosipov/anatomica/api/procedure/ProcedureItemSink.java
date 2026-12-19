package io.github.danielosipov.anatomica.api.procedure;

import java.util.Objects;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Where items removed by a procedure go: an inventory, a container, the ground, or nowhere (consumed).
 */
@FunctionalInterface
public interface ProcedureItemSink {
    /** A sink that destroys everything it receives (for example a sacrifice). */
    ProcedureItemSink CONSUME = stack -> {
    };

    /**
     * Receives one removed item.
     *
     * @param stack the removed part or implant
     */
    void accept(ItemStack stack);

    /**
     * A sink that drops items into the world.
     *
     * @param level the level
     * @param pos where the items appear
     * @return the sink
     */
    static ProcedureItemSink dropAt(Level level, Vec3 pos) {
        Objects.requireNonNull(level, "level");
        Objects.requireNonNull(pos, "pos");
        return stack -> {
            if (!stack.isEmpty()) {
                ItemEntity entity = new ItemEntity(level, pos.x(), pos.y(), pos.z(), stack.copy());
                entity.setDefaultPickUpDelay();
                level.addFreshEntity(entity);
            }
        };
    }
}
