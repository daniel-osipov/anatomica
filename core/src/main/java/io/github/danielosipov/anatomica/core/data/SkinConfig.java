package io.github.danielosipov.anatomica.core.data;

import java.util.List;

/**
 * {@code model/skin.json}: defaults of the {@code anatomica:damage_taken} deficit block (Spec 9.13).
 *
 * @param damageScale factor on incoming damage, finite and at least 0
 * @param damageTypes damage type IDs or {@code #tags} the factor applies to; empty matches all
 * @param exceptDamageTypes damage type IDs or {@code #tags} it never applies to
 */
public record SkinConfig(double damageScale, List<String> damageTypes, List<String> exceptDamageTypes) {
    public SkinConfig {
        damageTypes = List.copyOf(damageTypes);
        exceptDamageTypes = List.copyOf(exceptDamageTypes);
    }
}
