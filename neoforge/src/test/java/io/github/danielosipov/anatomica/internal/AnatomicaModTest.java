package io.github.danielosipov.anatomica.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import io.github.danielosipov.anatomica.api.body.BodyParts;
import io.github.danielosipov.anatomica.api.body.Functions;
import io.github.danielosipov.anatomica.core.data.ComposableJsonMerge;
import java.lang.reflect.Modifier;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import org.junit.jupiter.api.Test;

class AnatomicaModTest {

    @Test
    void apiConstantsAndCoreMergeAreWiredInNeoforge() {
        assertEquals("anatomica:left_arm", BodyParts.LEFT_ARM.toString());
        assertEquals("anatomica:circulation", Functions.CIRCULATION.toString());

        var merged = ComposableJsonMerge.merge(
                JsonParser.parseString("{\"a\":1}").getAsJsonObject(),
                JsonParser.parseString("{\"b\":2}").getAsJsonObject());
        assertTrue(merged.has("a") && merged.has("b"));
    }

    @Test
    void accessTransformerExposesLivingEntityRendererLayers() throws NoSuchFieldException {
        var field = LivingEntityRenderer.class.getDeclaredField("layers");
        assertTrue(Modifier.isPublic(field.getModifiers()),
                "LivingEntityRenderer.layers should be public via accesstransformer.cfg");
    }

    @Test
    void accessTransformerExposesLocalPlayerCrouchAndSprintTrigger() throws NoSuchFieldException {
        assertTrue(Modifier.isPublic(LocalPlayer.class.getDeclaredField("crouching").getModifiers()),
                "LocalPlayer.crouching should be public via accesstransformer.cfg");
        assertTrue(Modifier.isPublic(LocalPlayer.class.getDeclaredField("sprintTriggerTime").getModifiers()),
                "LocalPlayer.sprintTriggerTime should be public via accesstransformer.cfg");
    }
}
