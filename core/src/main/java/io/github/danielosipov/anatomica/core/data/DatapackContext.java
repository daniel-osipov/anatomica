package io.github.danielosipov.anatomica.core.data;

import io.github.danielosipov.anatomica.core.data.AnatomicaDataPackLoader.Platform;
import io.github.danielosipov.anatomica.core.effect.EffectParser;
import java.util.function.Consumer;

/** What a {@link DatapackSection} is loaded against: the new pack so far, the platform, and where problems go. */
public final class DatapackContext {
    private final Platform platform;
    private final EffectParser effects;
    private final Consumer<String> errors;
    private final Consumer<String> warnings;
    private AnatomicaDataPack pack;
    private int implantPatchCount;

    DatapackContext(AnatomicaDataPack base, Platform platform, Consumer<String> errors, Consumer<String> warnings) {
        this.pack = base;
        this.platform = platform;
        this.errors = errors;
        this.warnings = warnings;
        this.effects = new EffectParser(platform.effectTypes(), platform.effectOptions(),
                base.schema().functions().keySet(), warnings);
    }

    <T> void load(DatapackSection<T> section, DatapackSource source, AnatomicaDataPack fallback) {
        pack = pack.with(section, section.load(source, this, fallback.get(section)));
    }

    /** The new schema, model configs and every section declared earlier; later sections are still empty. */
    public AnatomicaDataPack pack() {
        return pack;
    }

    public Platform platform() {
        return platform;
    }

    /** Parses effects against the new schema's functions. */
    public EffectParser effects() {
        return effects;
    }

    /** Receives invalid files, which are skipped. */
    public Consumer<String> errors() {
        return errors;
    }

    /** Receives skipped optional entries, such as unregistered external attributes. */
    public Consumer<String> warnings() {
        return warnings;
    }

    void implantPatchesApplied(int count) {
        implantPatchCount = count;
    }

    int implantPatchCount() {
        return implantPatchCount;
    }
}
