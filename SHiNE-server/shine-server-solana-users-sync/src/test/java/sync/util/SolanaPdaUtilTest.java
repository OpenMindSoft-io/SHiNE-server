package sync.util;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SolanaPdaUtilTest {

    @Test
    void findProgramAddressMatchesSolanaRuntimeForUserLoginSeed() {
        String pda = SolanaPdaUtil.findProgramAddress(
                List.of(
                        "user_login=".getBytes(StandardCharsets.UTF_8),
                        "server_t2".getBytes(StandardCharsets.UTF_8)
                ),
                "SHiNEPr1APdAgNBteUyBXcNovaHctpSjUu8oH2ZJdN6"
        );

        assertEquals(
                "EJCW7cPXgEMvQAzmhJMZ7pxQxxxFbQYZoJNhcfJpWnz8",
                pda
        );
    }
    @Test
    void mixedCaseUsesSamePdaButNamespaceMustRemainLowercase() {
        String program = "SHiNEPr1APdAgNBteUyBXcNovaHctpSjUu8oH2ZJdN6";
        String lower = SolanaPdaUtil.findUserPdaV2("superman@free", program);
        assertEquals(lower, SolanaPdaUtil.findUserPdaV2("SuperMan@free", program));
        assertEquals(lower, SolanaPdaUtil.findUserPdaV2("SUPERMAN@free", program));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> SolanaPdaUtil.findUserPdaV2("SuperMan@FREE", program));
    }
}
