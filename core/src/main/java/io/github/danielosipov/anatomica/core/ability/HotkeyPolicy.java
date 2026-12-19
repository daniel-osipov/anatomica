package io.github.danielosipov.anatomica.core.ability;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;

/** Which hotkeys a player may assign next to the game's own key mappings (Spec 8.3). */
public final class HotkeyPolicy {
    private HotkeyPolicy() {}

    public enum Verdict {
        OK,
        /** The key is bound elsewhere; it works together with a modifier. */
        NEEDS_MODIFIER,
        /** Another mapping uses exactly this combination. */
        TAKEN,
        /** Movement, Esc and the menu key itself, with any modifier. */
        RESERVED
    }

    /**
     * A key mapping that is active in the game.
     *
     * @param name shown to the player
     * @param reserved whether its key can never be a hotkey
     */
    public record Mapping(String name, Hotkey key, boolean reserved) {
        public Mapping {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(key, "key");
        }
    }

    /** @param conflict the name of the mapping in the way */
    public record Check(Verdict verdict, Optional<String> conflict) {
        public static final Check OK = new Check(Verdict.OK, Optional.empty());

        public boolean ok() {
            return verdict == Verdict.OK;
        }
    }

    public static Check check(Hotkey wanted, List<Mapping> mappings) {
        Optional<Mapping> reserved = first(mappings, m -> m.reserved() && m.key().sameKey(wanted));
        if (reserved.isPresent()) {
            return new Check(Verdict.RESERVED, reserved.map(Mapping::name));
        }
        // A hotkey without modifiers also fires while they are held, so any use of its key is in the way.
        Optional<Mapping> conflict = first(mappings,
                m -> wanted.hasModifiers() ? m.key().equals(wanted) : m.key().sameKey(wanted));
        return conflict.map(m -> new Check(wanted.hasModifiers() ? Verdict.TAKEN : Verdict.NEEDS_MODIFIER,
                Optional.of(m.name()))).orElse(Check.OK);
    }

    private static Optional<Mapping> first(List<Mapping> mappings, Predicate<Mapping> matches) {
        return mappings.stream().filter(matches).findFirst();
    }
}
