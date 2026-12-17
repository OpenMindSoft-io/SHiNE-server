package server.logic.ws_protocol.JSON.handlers.channels;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AttachmentMarkerValidatorTest {
    private static final String PR = "4vJ9JU1bJJE96FWSJKvHsmmFADCg4gpZQff4P3bkLKi";
    private static String marker(String fields) { return "<S:att;" + fields + ">\nтекст"; }

    @Test void acceptsV3WithEitherOrBothCanonicalDigests() {
        String digest = "A".repeat(43);
        String base = "v=3;nm=x;sz=42;ar=" + digest;
        for (String id : new String[]{";pr=" + digest, ";sha256=" + digest, ";sha256=" + digest + ";pr=" + digest})
            assertTrue(AttachmentMarkerValidator.validateLeadingV2Markers(marker(base + id)));
        for (String id : new String[]{"", ";sha256=bad", ";pr=" + digest + ";sha256=bad",
                ";pr=" + "A".repeat(42) + "B", ";sha256=" + digest + ";sha256=" + digest})
            assertFalse(AttachmentMarkerValidator.validateLeadingV2Markers(marker(base + id)), id);
    }

    @Test void validUnicodeAndEscapes() {
        assertTrue(AttachmentMarkerValidator.validateLeadingV2Markers(marker("v=2;nm=Водопад%3Bлето%3D2026.mp4;sz=1837243;pr=" + PR + ";mm=video/mp4;ar=" + "A".repeat(43))));
        assertFalse(AttachmentMarkerValidator.validateLeadingV2Markers(marker("v=2;nm=x;sz=10;pr="+PR)));
        assertTrue(AttachmentMarkerValidator.validateLeadingV2Markers("Обычный текст"));
    }

    @Test void rejectsMalformedV2WithoutChangingBlock() {
        for (String fields : new String[]{
                "v=2;nm=abc;sz=10;sz=20;pr=" + PR,
                "v=2;nm=abc%ZZ;sz=10;pr=" + PR,
                "v=2;nm=abc;unknown=x;sz=10;pr=" + PR,
                "v=2;nm=abc;sz=-1;pr=" + PR,
                "v=2;nm=abc;sz=10;pr=bad",
                "nm=abc;v=2;sz=10;pr=" + PR
        }) assertFalse(AttachmentMarkerValidator.validateLeadingV2Markers(marker(fields)), fields);
    }
}
