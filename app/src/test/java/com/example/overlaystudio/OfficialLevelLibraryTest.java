package com.example.overlaystudio;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.zip.GZIPOutputStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class OfficialLevelLibraryTest {
    @Test
    public void decodesOfficialTruncatedGzipBase64() throws Exception {
        String raw = "kA1,0,kA2,0;1,8,2,90,3,15,21,3;";
        assertEquals(raw, OfficialLevelLibrary.decodeOfficialLevelString(makeOfficialEncoding(raw)));
    }

    @Test
    public void extractsObjectIdsAndCoordinates() throws Exception {
        String raw = "kA1,0,kA2,0;1,8,2,90.5,3,15;1,1,2,180,3,-15;";
        OfficialLevelLibrary.ParsedLevel parsed =
                OfficialLevelLibrary.parseLevel(1, "Stereo Madness", raw);

        assertEquals(2, parsed.objects.size());
        assertEquals(8, parsed.objects.get(0).id);
        assertEquals(90.5f, parsed.objects.get(0).x, 0.001f);
        assertEquals(15.0f, parsed.objects.get(0).y, 0.001f);
        assertEquals(1, parsed.objects.get(1).id);
        assertEquals(180.0f, parsed.objects.get(1).x, 0.001f);
        assertEquals(-15.0f, parsed.objects.get(1).y, 0.001f);
    }

    @Test
    public void ignoresLevelStartConfiguration() throws Exception {
        OfficialLevelLibrary.ParsedLevel parsed = OfficialLevelLibrary.parseLevel(
                1, "Stereo Madness", "kA1,0,kA2,0,kA3,0;");
        assertTrue(parsed.objects.isEmpty());
    }

    @Test
    public void rejectsBadBase64() {
        try {
            OfficialLevelLibrary.decodeOfficialLevelString("not valid !!!");
            throw new AssertionError("Invalid level data should be rejected.");
        } catch (java.io.IOException expected) {
            assertTrue(expected.getMessage().contains("Base64"));
        }
    }

    private String makeOfficialEncoding(String raw) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(bytes)) {
            gzip.write(raw.getBytes(StandardCharsets.UTF_8));
        }
        byte[] gzipBytes = bytes.toByteArray();
        // Official level strings restore to a gzip header whose XFL byte is 2.
        gzipBytes[8] = 2;
        String full = Base64.getUrlEncoder().withoutPadding().encodeToString(gzipBytes);
        assertTrue(full.startsWith("H4sIAAAAAAAAC"));
        return full.substring(13);
    }
}
