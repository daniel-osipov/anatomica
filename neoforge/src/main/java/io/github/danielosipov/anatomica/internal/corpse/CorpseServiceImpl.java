package io.github.danielosipov.anatomica.internal.corpse;

import io.github.danielosipov.anatomica.api.corpse.CorpseService;
import io.github.danielosipov.anatomica.api.corpse.CorpseView;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

/**
 * {@link CorpseService} over {@link CorpseEntity}.
 */
public final class CorpseServiceImpl implements CorpseService {
    public static final CorpseServiceImpl INSTANCE = new CorpseServiceImpl();

    private CorpseServiceImpl() {}

    @Override
    public Optional<CorpseView> find(Entity entity) {
        Objects.requireNonNull(entity, "entity");
        return entity instanceof CorpseEntity corpse ? Optional.of(view(corpse)) : Optional.empty();
    }

    @Override
    public void setDecayRate(Entity corpse, double rate) {
        require(corpse).setDecayRate(rate);
    }

    @Override
    public void discard(Entity corpse) {
        require(corpse).discard();
    }

    private static CorpseEntity require(Entity entity) {
        Objects.requireNonNull(entity, "corpse");
        if (!(entity instanceof CorpseEntity corpse)) {
            throw new IllegalArgumentException("Not a corpse: " + entity);
        }
        return corpse;
    }

    private static CorpseView view(CorpseEntity corpse) {
        UUID owner = corpse.owner().orElse(new UUID(0L, 0L));
        long age = corpse.clock().ageAt(corpse.bodyClock().worldTime());
        List<ItemStack> items = corpse.items();
        return new Snapshot(corpse, owner, corpse.ownerName(), corpse.createdWorldTime(), corpse.clock().decayRate(),
                age, items);
    }

    private record Snapshot(Entity entity, UUID owner, String ownerName, long createdWorldTime, double decayRate,
            long ageTicks, List<ItemStack> items) implements CorpseView {
        @Override
        public List<ItemStack> items() {
            return items.stream().map(ItemStack::copy).toList();
        }
    }
}
