package org.geysermc.hydraulic.entity.geckolib;

import org.geysermc.conduit.Value;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class GeckoLibScannerTest {
    private static final String STATE = "com/geckolib/renderer/base/GeoRenderState";
    private static final Value STATE_PARAMETER = new Value.Parameter(0);
    private static final Value TICKET = new Value.StaticCall("com/geckolib/constant/dataticket/DataTicket", "create", List.of(Value.literal("variant")));

    @Test
    void renderStateReadsBecomeWhatTheEntityFillsThemWith() {
        Value variant = new Value.InstanceCall("mod/Cow", "getVariant", STATE_PARAMETER, List.of());
        Value getter = new Value.Conditional(
                new Value.InstanceOf(STATE_PARAMETER, "net/minecraft/client/renderer/entity/state/LivingEntityRenderState"),
                new Value.Conditional(new Value.InstanceField(STATE_PARAMETER, STATE, "isBaby"), Value.literal("baby"),
                        new Value.InstanceCall(STATE, "getOrDefaultGeckolibData", STATE_PARAMETER, List.of(TICKET, Value.literal("apple")))),
                Value.literal("none"));

        Value expected = new Value.Conditional(Value.literal(true),
                new Value.Conditional(new Value.InstanceCall("net/minecraft/world/entity/LivingEntity", "isBaby", STATE_PARAMETER, List.of()),
                        Value.literal("baby"), variant),
                Value.literal("none"));
        assertEquals(expected, GeckoLibScanner.fromEntity(getter, Map.of(TICKET, variant)));
    }

    @Test
    void readsTheEntityDoesNotFillCantBeComputed() {
        Value getter = new Value.InstanceCall(STATE, "getGeckolibData", STATE_PARAMETER, List.of(TICKET));
        assertNull(GeckoLibScanner.fromEntity(getter, Map.of()));
    }
}
