package io.github.danielosipov.anatomica.core.body;

import java.util.Locale;

/**
 * Humanoid model bone a part's visuals attach to (Spec 11.3); {@link #NONE} parts draw nothing.
 */
public enum RenderBone {
    HEAD,
    BODY,
    LEFT_ARM,
    RIGHT_ARM,
    LEFT_LEG,
    RIGHT_LEG,
    NONE;

    public static RenderBone fromWire(String value) {
        for (RenderBone bone : values()) {
            if (bone.wireName().equals(value)) {
                return bone;
            }
        }
        throw new IllegalArgumentException("Unknown render bone '" + value + "'");
    }

    public String wireName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
