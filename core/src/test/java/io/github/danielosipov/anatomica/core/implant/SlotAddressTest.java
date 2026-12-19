package io.github.danielosipov.anatomica.core.implant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SlotAddressTest {
    private static final AnatomicaId TORSO = AnatomicaId.of("anatomica", "torso");
    private static final UUID HOST = UUID.fromString("22222222-2222-2222-2222-222222222222");

    @Test
    void partTargetRoundTrips() {
        SlotAddress addr = SlotAddress.parse("anatomica:right_arm");
        assertEquals(new SlotAddress.PartTarget(AnatomicaId.of("anatomica", "right_arm")), addr);
        assertEquals("anatomica:right_arm", addr.toString());
    }

    @Test
    void partSlotRoundTrips() {
        SlotAddress addr = SlotAddress.parse("anatomica:torso#battery_1");
        assertEquals(new SlotAddress.PartSlot(TORSO, "battery_1"), addr);
        assertEquals("anatomica:torso#battery_1", addr.toString());
    }

    @Test
    void implantSlotRoundTrips() {
        String raw = HOST + "#wrist";
        SlotAddress addr = SlotAddress.parse(raw);
        assertInstanceOf(SlotAddress.ImplantSlot.class, addr);
        assertEquals(new SlotAddress.ImplantSlot(HOST, "wrist"), addr);
        assertEquals(raw, addr.toString());
    }

    @Test
    void rejectsMalformedAddresses() {
        assertThrows(IllegalArgumentException.class, () -> SlotAddress.parse(""));
        assertThrows(IllegalArgumentException.class, () -> SlotAddress.parse("anatomica:torso#"));
        assertThrows(IllegalArgumentException.class, () -> SlotAddress.parse("anatomica:torso#a#b"));
        assertThrows(IllegalArgumentException.class, () -> SlotAddress.parse("not-an-id#slot"));
        assertThrows(IllegalArgumentException.class, () -> SlotAddress.parse("anatomica:torso#Bad Slot"));
    }
}
