package server.logic.ws_protocol.JSON.handlers.userSettings;

import org.junit.jupiter.api.Test;
import shine.db.entities.UserSettingEntry;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class SettingsSnapshotTest {
    @Test void pins() {
        assertTrue(SettingsSnapshot.validPins("[\"a\",\"b\"]"));
        assertFalse(SettingsSnapshot.validPins("[\"a\",\"a\"]"));
        assertFalse(SettingsSnapshot.validPins("[\"a\",\"b\",\"c\",\"d\",\"e\",\"f\"]"));
        assertFalse(SettingsSnapshot.validPins("null"));
    }

    @Test void orderIndependentAndIncludesDeletion() throws Exception {
        var a = new UserSettingEntry("alice", 1, "b", 1, "", -1, "key", "sig1");
        var b = new UserSettingEntry("alice", 1, "c", 2, SettingsSnapshot.DELETED, 0, "key", "sig2");
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
                SettingsSnapshot.hash(List.of()));
        assertEquals(SettingsSnapshot.hash(List.of(a,b)), SettingsSnapshot.hash(List.of(b,a)));
        assertNotEquals(SettingsSnapshot.hash(List.of(a)), SettingsSnapshot.hash(List.of(a,b)));
    }
}
