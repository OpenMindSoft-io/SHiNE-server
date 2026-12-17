package server.files;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class R2PrepareServletTest {

    @Test
    void acceptsCanonicalBase58PiecesRootsOf32Bytes() {
        assertTrue(R2PrepareServlet.validPiecesRoot("11111111111111111111111111111111"));
        assertTrue(R2PrepareServlet.validPiecesRoot("4vJ9JU1bJJE96FWSJKvHsmmFADCg4gpZQff4P3bkLKi"));
        assertTrue(R2PrepareServlet.validPiecesRoot("JEKNVnkbo3jma5nREBBJCDoXFVeKkD56V3xKrvRmWxFG"));
    }

    @Test
    void rejectsNonBase58AndWrongSizeRoots() {
        assertFalse(R2PrepareServlet.validPiecesRoot(null));
        assertFalse(R2PrepareServlet.validPiecesRoot(""));
        assertFalse(R2PrepareServlet.validPiecesRoot("A".repeat(42) + "_"));
        assertFalse(R2PrepareServlet.validPiecesRoot("A".repeat(42) + "-"));
        assertFalse(R2PrepareServlet.validPiecesRoot("O".repeat(44)));
        assertFalse(R2PrepareServlet.validPiecesRoot("1".repeat(31)));
        assertFalse(R2PrepareServlet.validPiecesRoot("1".repeat(33)));
        assertFalse(R2PrepareServlet.validPiecesRoot("A".repeat(45)));
    }
}
