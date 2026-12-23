package io.github.danielosipov.anatomica.core.view;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.ability.Toggles;
import io.github.danielosipov.anatomica.core.body.BodyEvaluator;
import io.github.danielosipov.anatomica.core.body.BodySide;
import io.github.danielosipov.anatomica.core.body.EvaluatedBody;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.ModelSections;
import io.github.danielosipov.anatomica.core.data.SightConfig;
import io.github.danielosipov.anatomica.core.deficit.DeficitConsequence.Side;
import io.github.danielosipov.anatomica.core.effect.EffectBlock;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import io.github.danielosipov.anatomica.core.implant.SlotAddress;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Which halves of the owner's screen are dark, and how (Spec 9.10): from {@code anatomica:cover_sight} blocks, and with
 * {@link #withLost} also from lost sight. A cover is no deficit: the eye below it still works.
 *
 * @param left the darkness on the left, if any
 * @param right the darkness on the right, if any
 */
public record SightCover(Optional<SightConfig> left, Optional<SightConfig> right) {
    public static final SightCover NONE = new SightCover(Optional.empty(), Optional.empty());

    public SightCover {
        Objects.requireNonNull(left, "left");
        Objects.requireNonNull(right, "right");
    }

    /** What {@code implants} cover; both sides compute the same. */
    public static SightCover of(AnatomicaDataPack pack, Map<UUID, ImplantInstanceRecord> implants,
            EvaluatedBody evaluated) {
        SightCover out = NONE;
        for (ImplantInstanceRecord inst : implants.values()) {
            Optional<ImplantDefinition> def = pack.implant(inst);
            if (def.isEmpty() || !evaluated.isEffective(inst.instanceId())) {
                continue;
            }
            Map<String, EffectBlock.CoverSight> covers = def.get().effectSet().sightCovers();
            if (covers.isEmpty()) {
                continue;
            }
            Set<String> off = Toggles.offKeys(def.get(), inst);
            for (Map.Entry<String, EffectBlock.CoverSight> entry : covers.entrySet()) {
                if (!off.contains(entry.getKey())) {
                    EffectBlock.CoverSight cover = entry.getValue();
                    SightConfig config = pack.model(ModelSections.SIGHT);
                    out = out.with(sides(cover, hostSide(pack, inst, implants)), new SightConfig(
                            cover.coverage().orElse(config.coverage()), cover.softEdge().orElse(config.softEdge())));
                }
            }
        }
        return out;
    }

    /** Adds the sides whose sight is lost; they are dark as {@code config} says. */
    public SightCover withLost(Set<Side> lost, SightConfig config) {
        return with(lost, config);
    }

    public boolean covers(Side side) {
        return switch (side) {
            case LEFT -> left.isPresent();
            case RIGHT -> right.isPresent();
            case BOTH -> isBlind();
        };
    }

    /** Whether nothing is seen, because both sides are dark. */
    public boolean isBlind() {
        return left.isPresent() && right.isPresent();
    }

    private SightCover with(Set<Side> sides, SightConfig config) {
        return new SightCover(sides.contains(Side.LEFT) ? darker(left, config) : left,
                sides.contains(Side.RIGHT) ? darker(right, config) : right);
    }

    private static Optional<SightConfig> darker(Optional<SightConfig> old, SightConfig config) {
        return Optional.of(old.map(o -> new SightConfig(Math.max(o.coverage(), config.coverage()),
                Math.max(o.softEdge(), config.softEdge()))).orElse(config));
    }

    private static Set<Side> sides(EffectBlock.CoverSight cover, BodySide host) {
        return switch (cover.side()) {
            case LEFT -> Set.of(Side.LEFT);
            case RIGHT -> Set.of(Side.RIGHT);
            case BOTH -> Set.of(Side.LEFT, Side.RIGHT);
            case HOST -> switch (host) {
                case LEFT -> Set.of(Side.LEFT);
                case RIGHT -> Set.of(Side.RIGHT);
                case NONE -> Set.of();
            };
        };
    }

    /** The side of the body part {@code inst} ultimately sits on, or of its slot there. */
    private static BodySide hostSide(AnatomicaDataPack pack, ImplantInstanceRecord inst,
            Map<UUID, ImplantInstanceRecord> implants) {
        Optional<AnatomicaId> host = BodyEvaluator.hostPart(inst, implants);
        Optional<String> slot = SlotAddress.parse(inst.slotAddress()) instanceof SlotAddress.PartSlot part
                ? Optional.of(part.slotId()) : Optional.empty();
        return host.flatMap(pack.schema()::part).map(part -> part.sideOf(slot)).orElse(BodySide.NONE);
    }
}
