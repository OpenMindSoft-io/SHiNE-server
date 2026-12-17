package blockchain;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StageAProtocolTest {
    @Test void coreContentProtocol() throws Exception {
        assertTrue(StageAProtocolChecks.runAll() > 0);
    }
}
