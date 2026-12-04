/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.model;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** A living carrier (BetterModel on a mob) turns the Bedrock actor with its Java yaw; the model must only add the rest. */
class ModelBodyYawTest {
    private static final String MANIFEST = "{\"version\":1,\"models\":[{\"id\":\"twilight:m_yaw\",\"source\":\"bettermodel/Yaw.bbmodel\",\"name\":\"yaw\","
            + "\"mode\":\"entity\",\"properties\":[{\"name\":\"twilight:mry\",\"type\":\"float\",\"min\":-3600,\"max\":3600,\"default\":0}],"
            + "\"animations\":[],\"bones\":[{\"name\":\"root\",\"bone\":\"root\",\"parent\":-1,\"kind\":\"normal\",\"bit\":0,\"visible\":true,\"bits\":[0]}]}]}";

    private record Yawing(float bodyYaw, float carrierYaw) implements ModelSnapshot {
        @Override public String provider() { return "bettermodel"; }
        @Override public String key() { return "yaw"; }
        @Override public float scale() { return 1f; }
        @Override public float hitboxWidth() { return 1f; }
        @Override public float hitboxHeight() { return 1f; }
        @Override public Boolean visible(String id) { return null; }
        @Override public int tint(String id) { return -1; }
        @Override public boolean hurt() { return false; }
        @Override public List<String> animations() { return List.of(); }
        @Override public float headYaw() { return 0f; }
        @Override public float headPitch() { return 0f; }
        @Override public UUID carrierUuid() { return UUID.nameUUIDFromBytes(new byte[]{2}); }
        @Override public int carrierId() { return 9; }
        @Override public Set<Integer> boneIds() { return Set.of(); }
        @Override public String unsupported() { return null; }
    }

    private static float mry(float body, float carrier) throws IOException {
        var model = EntityModelCatalog.parse(MANIFEST).byId("twilight:m_yaw");
        Map<String, Number> values = ModelFrames.map(model, new Yawing(body, carrier)).values();
        return values.get("twilight:mry").floatValue();
    }

    @Test void aMobTurnedOnJavaIsNotTurnedAgainByTheModel() throws IOException {
        assertEquals(0f, mry(90f, 90f), 0.001f);
        assertEquals(0f, mry(-135f, -135f), 0.001f);
    }

    @Test void theModelAddsOnlyTheDifferenceToTheCarrier() throws IOException {
        assertEquals(30f, mry(120f, 90f), 0.001f);
        assertEquals(-20f, mry(170f, -170f), 0.001f);
    }

    @Test void aCarrierThatNeverRotatesKeepsTheFullBodyYaw() throws IOException {
        assertEquals(90f, mry(90f, 0f), 0.001f);
    }
}
