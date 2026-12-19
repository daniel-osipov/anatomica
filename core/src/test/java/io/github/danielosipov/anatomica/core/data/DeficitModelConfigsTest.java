package io.github.danielosipov.anatomica.core.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

class DeficitModelConfigsTest {
    @Test
    void bundledDefaultsParse() {
        AnatomicaDataPack pack = AnatomicaDataPack.builtInDefault();
        SightConfig sight = pack.model(ModelSections.SIGHT);
        assertEquals(0.5, sight.coverage(), 1e-9);
        assertEquals(0.0, sight.softEdge(), 1e-9);
        HearingConfig hearing = pack.model(ModelSections.HEARING);
        assertEquals(0.85, hearing.oneSidedVolume(), 1e-9);
        assertTrue(hearing.monoVolume() > 0.0 && hearing.monoVolume() <= 1.0);
        WarningConfig warning = pack.model(ModelSections.WARNING);
        assertTrue(warning.vignettePulseTicks() > 0);
        assertTrue(warning.vignetteMaxAlpha() > 0.0 && warning.vignetteMaxAlpha() <= 1.0);
        assertTrue(ModelSections.ALL.contains(ModelSections.SIGHT));
        assertEquals(2.0, pack.model(ModelSections.SKIN).damageScale(), 1e-9);
        assertTrue(ModelSections.ALL.contains(ModelSections.SKIN));
        ViewConfig view = pack.model(ModelSections.VIEW);
        assertTrue(view.fovMin() > 0.0 && view.fovMin() < 1.0 && view.fovMax() > 1.0);
        HudConfig hud = pack.model(ModelSections.HUD);
        assertTrue(hud.visibleWhen().isEmpty() && hud.maxNotifications() > 0 && hud.notificationTicks() > 0);
        assertTrue(ModelSections.ALL.containsAll(java.util.List.of(ModelSections.VIEW, ModelSections.HUD)));
    }

    @Test
    void theHudConditionIsStatic() {
        String rest = ",\"notification_ticks\":10,\"max_notifications\":2}";
        assertTrue(ModelConfigLoader.parseHud("h.json", JsonParser.parseString("{\"visible_when\":{\"type\":"
                + "\"anatomica:function_present\",\"function\":\"ex:hud\"}" + rest).getAsJsonObject()).visibleWhen()
                .isPresent());
        DataValidationException ex = assertThrows(DataValidationException.class, () -> ModelConfigLoader.parseHud(
                "h.json", JsonParser.parseString("{\"visible_when\":{\"type\":\"ex:custom\"}" + rest).getAsJsonObject()));
        assertTrue(ex.getMessage().contains("visible_when"), ex.getMessage());
        ex = assertThrows(DataValidationException.class, () -> ModelConfigLoader.parseView("v.json",
                JsonParser.parseString("{\"fov_min\":2,\"fov_max\":1,\"zoom_transition_ticks\":4,"
                        + "\"vignette_coverage\":0.3,\"vignette_alpha\":0.8}").getAsJsonObject()));
        assertTrue(ex.getMessage().contains("fov_max"), ex.getMessage());
    }

    @Test
    void invalidValuesNameTheField() {
        DataValidationException ex = assertThrows(DataValidationException.class, () -> ModelConfigLoader.parseSight(
                "s.json", JsonParser.parseString("{\"coverage\":1.5,\"soft_edge\":0}").getAsJsonObject()));
        assertTrue(ex.getMessage().contains("coverage"), ex.getMessage());
        ex = assertThrows(DataValidationException.class, () -> ModelConfigLoader.parseHearing(
                "h.json", JsonParser.parseString("{\"one_sided_volume\":0.8,\"mono_volume\":-1}").getAsJsonObject()));
        assertTrue(ex.getMessage().contains("mono_volume"), ex.getMessage());
        ex = assertThrows(DataValidationException.class, () -> ModelConfigLoader.parseWarning(
                "w.json", JsonParser.parseString("{\"vignette_pulse_ticks\":0,\"vignette_max_alpha\":0.5,"
                        + "\"vignette_color\":16711680}").getAsJsonObject()));
        assertTrue(ex.getMessage().contains("vignette_pulse_ticks"), ex.getMessage());
        ex = assertThrows(DataValidationException.class, () -> ModelConfigLoader.parseSkin(
                "k.json", JsonParser.parseString("{\"damage_scale\":-2}").getAsJsonObject()));
        assertTrue(ex.getMessage().contains("damage_scale"), ex.getMessage());
    }
}
