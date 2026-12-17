package server.archive.registration;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FreeRegistrationNamespaceConfigurationTest {
    @Test
    void acceptsLowercaseNamespaceForLocalFreeRegistration() {
        assertDoesNotThrow(() -> new FreeRegistrationWorkflow(
                null, null, null, false, false, null, "testfree"));
    }

    @Test
    void rejectsMixedCaseNamespaceInsteadOfSilentlyServingAnotherNamespace() {
        assertThrows(IllegalArgumentException.class, () -> new FreeRegistrationWorkflow(
                null, null, null, false, false, null, "TestFree"));
    }
}
