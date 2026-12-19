package io.github.danielosipov.anatomica.core.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

class RuntimeModelConfigsTest {
    @Test
    void bundledDefaultsParse() {
        AnatomicaDataPack pack = AnatomicaDataPack.builtInDefault();
        RuntimeConfig runtime = pack.model(ModelSections.RUNTIME);
        assertTrue(runtime.mobEffectRefreshBelowTicks() < runtime.mobEffectDurationTicks());
        assertTrue(runtime.pollIntervalTicks() > 0);
        AbilityConfig abilities = pack.model(ModelSections.ABILITIES);
        assertTrue(abilities.doubleSneakWindowTicks() > 0);
        assertTrue(abilities.minActivationIntervalTicks() > 0);
    }

    @Test
    void invalidValuesNameTheField() {
        DataValidationException ex = assertThrows(DataValidationException.class, () -> ModelConfigLoader.parseRuntime(
                "r.json", JsonParser.parseString("""
                        {"poll_interval_ticks":20,"mob_effect_duration_ticks":300,"mob_effect_refresh_below_ticks":300}""")
                        .getAsJsonObject()));
        assertTrue(ex.getMessage().contains("mob_effect_refresh_below_ticks"), ex.getMessage());
        AbilityConfig parsed = ModelConfigLoader.parseAbilities("a.json", JsonParser.parseString("""
                {"double_sneak_window_ticks":8,"min_activation_interval_ticks":4}""").getAsJsonObject());
        assertEquals(8, parsed.doubleSneakWindowTicks());
    }
}
