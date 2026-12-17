package server.files;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PublicFileRangeTest {

    private static void assertRange(String header, long size, long start, long end) {
        PublicFileServlet.ByteRange range = PublicFileServlet.parseSingleRange(header, size);
        assertNotNull(range);
        assertEquals(start, range.start());
        assertEquals(end, range.end());
        assertEquals(end - start + 1, range.length());
    }

    @Test
    void readsExplicitOpenAndSuffixRanges() {
        assertRange("bytes=0-1023", 2048, 0, 1023);
        assertRange("bytes=1024-", 2048, 1024, 2047);
        assertRange("bytes=-256", 2048, 1792, 2047);
        assertRange("bytes=-4096", 2048, 0, 2047);
        assertRange("bytes=2047-9999", 2048, 2047, 2047);
        assertRange("bytes=0-0", 2048, 0, 0);
        assertRange("bytes=0-0", 1, 0, 0);
    }

    @Test
    void rejectsUnsatisfiableAndMalformedRanges() {
        for (String header : new String[] {
                "bytes=2048-", "bytes=2000-1999", "bytes=-0", "bytes=-", "bytes=0-1,10-20",
                "bytes=a-b", "bytes=-9223372036854775808", "bytes=9223372036854775808-",
                "items=0-1", "bytes=-1-2", "bytes=0--1"
        }) {
            assertNull(PublicFileServlet.parseSingleRange(header, 2048), header);
        }
        assertNull(PublicFileServlet.parseSingleRange("bytes=0-0", 0));
    }
}
