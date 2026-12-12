package com.siberanka.twilight.integration.display;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DetachedEntityBuilderTest {
    public record Definition(Object factory, String type, float width, float height, float offset,
                             Object bedrockDefinition, List<?> translators) {}
    public static class Base {
        protected final Object factory = new Object();
        protected final float width = 0.75f, height = 0.5f, offset = 0.25f;
        protected final List<?> translators = List.of("metadata");
    }
    public static class Modern extends Base {
        protected final String type = "item_frame";
        protected final Object bedrockDefinition = new Object();
        int registrations;
        public Definition build() { registrations++; throw new AssertionError("must never register"); }
    }
    public static class Legacy extends Modern {
        boolean requestedRegistration;
        int calls;
        public Definition build(boolean register) {
            calls++;
            requestedRegistration = register;
            return new Definition(factory, type, width, height, offset, bedrockDefinition, translators);
        }
    }
    @Test void usesLegacyDetachedOverload() {
        var builder = new Legacy();
        var result = DetachedEntityBuilder.build(builder, Definition.class);
        assertEquals(1, builder.calls);
        assertFalse(builder.requestedRegistration);
        assertEquals(0, builder.registrations);
        assertSame(builder.factory, result.factory());
    }
    @Test void modernConstructorNeverRegistersAndPreservesInheritedMetadata() {
        var builder = new Modern();
        var result = DetachedEntityBuilder.build(builder, Definition.class);
        assertEquals(0, builder.registrations);
        assertSame(builder.factory, result.factory());
        assertEquals("item_frame", result.type());
        assertEquals(0.75f, result.width());
        assertEquals(0.5f, result.height());
        assertEquals(0.25f, result.offset());
        assertSame(builder.bedrockDefinition, result.bedrockDefinition());
        assertSame(builder.translators, result.translators());
    }
    @Test void incompatibleShapeFailsWithoutCallingRegisteringBuilder() {
        var builder = new Modern();
        assertThrows(IllegalStateException.class, () -> DetachedEntityBuilder.build(builder, String.class));
        assertEquals(0, builder.registrations);
    }
}
