package com.example.overlaystudio;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.io.File;
import java.io.FileOutputStream;
import java.util.Base64;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import java.util.Map;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class OfficialLevelLibraryTest {
    @Test
    public void objectCatalogueChangesInvalidateOlderMapCaches() {
        assertTrue(OfficialLevelLibrary.isSupportedCacheFormat(4));
        org.junit.Assert.assertFalse(OfficialLevelLibrary.isSupportedCacheFormat(3));
    }

    @Test
    public void liteEditionUsesTwentyOneClassicLevelsAndStopsAtFingerdash() {
        assertEquals(21, OfficialLevelLibrary.getExpectedClassicLevelCountForPackage(
                "com.robtopx.geometryjumplite"));
        String[] liteNames = OfficialLevelLibrary.getClassicLevelNames(21);
        assertEquals(21, liteNames.length);
        assertEquals("Fingerdash", liteNames[20]);
    }

    @Test
    public void fullEditionKeepsDashAsTheTwentySecondLevel() {
        assertEquals(22, OfficialLevelLibrary.getExpectedClassicLevelCountForPackage(
                "com.robtopx.geometryjump"));
        String[] fullNames = OfficialLevelLibrary.getClassicLevelNames(22);
        assertEquals("Dash", fullNames[21]);
    }

    @Test
    public void exposesOnlyTheTwentyTwoBuiltInClassicLevelsInOrder() {
        assertArrayEquals(new String[]{
                "Stereo Madness",
                "Back on Track",
                "Polargeist",
                "Dry Out",
                "Base After Base",
                "Can't Let Go",
                "Jumper",
                "Time Machine",
                "Cycles",
                "xStep",
                "Clutterfunk",
                "Theory of Everything",
                "Electroman Adventures",
                "Clubstep",
                "Electrodynamix",
                "Hexagon Force",
                "Blast Processing",
                "Theory of Everything 2",
                "Geometrical Dominator",
                "Deadlocked",
                "Fingerdash",
                "Dash"
        }, OfficialLevelLibrary.getClassicLevelNames());
    }

    @Test
    public void decodesOfficialTruncatedGzipBase64() throws Exception {
        String raw = "kA1,0,kA2,0;1,8,2,90,3,15,21,3;";
        assertEquals(raw, OfficialLevelLibrary.decodeOfficialLevelString(makeOfficialEncoding(raw)));
    }

    @Test
    public void decodesCompleteGzipBase64LevelStringWithoutDuplicatingHeader() throws Exception {
        String raw = "kA1,0,kA2,0;1,8,2,90,3,15;";
        assertEquals(raw, OfficialLevelLibrary.decodeOfficialLevelString(
                makeCompleteOfficialEncoding(raw)));
    }

    @Test
    public void decodesStandardBase64AlphabetForCompleteLevelString() throws Exception {
        String raw = "kA1,0,kA2,0;1,8,2,90,3,15;";
        String complete = makeCompleteOfficialEncoding(raw)
                .replace('-', '+').replace('_', '/');
        assertEquals(raw, OfficialLevelLibrary.decodeOfficialLevelString(complete));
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


    @Test
    public void guideEventsAreSortedLeftToRightAndExcludeDecoration() throws Exception {
        String raw = "kA1,0,kA2,0;"
                + "1,36,2,300,3,15;"
                + "1,5,2,60,3,0;"
                + "1,8,2,120,3,15;"
                + "1,999999,2,180,3,0;";
        OfficialLevelLibrary.ParsedLevel parsed =
                OfficialLevelLibrary.parseLevel(1, "Stereo Madness", raw);

        java.util.List<OfficialLevelLibrary.LevelObject> events =
                OfficialLevelLibrary.getGuideEventsInOrder(parsed);

        assertEquals(2, events.size());
        assertEquals(8, events.get(0).id);
        assertEquals(120.0f, events.get(0).x, 0.001f);
        assertEquals(36, events.get(1).id);
        assertEquals(300.0f, events.get(1).x, 0.001f);
    }

    @Test
    public void findsLevelDataInSplitApkWhenBaseApkDoesNotContainIt() throws Exception {
        File baseApk = createTestApk(null);
        byte[] expected = new byte[]{10, 20, 30, 40};
        File splitApk = createTestApk(expected);

        try {
            byte[] actual = OfficialLevelLibrary.readLevelDataFromApks(
                    new File[]{baseApk, splitApk});
            assertArrayEquals(expected, actual);
        } finally {
            baseApk.delete();
            splitApk.delete();
        }
    }

    @Test
    public void readsNumericGzipLevelFilesFromModernApkResources() throws Exception {
        byte[] firstLevel = gzipLevel(
                "kA1,0,kA2,0;1,8,2,90,3,15;1,1,2,180,3,-15;");
        byte[] lastLiteLevel = gzipLevel(
                "kA1,0,kA2,0;1,8,2,210,3,15;");

        File apk = File.createTempFile("gd-modern-levels", ".apk");
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(apk))) {
            zip.putNextEntry(new ZipEntry("assets/Resources/levels/1.txt"));
            zip.write(firstLevel);
            zip.closeEntry();

            zip.putNextEntry(new ZipEntry("assets/Resources/LeVeLs/21.TXT"));
            zip.write(lastLiteLevel);
            zip.closeEntry();

            // A numeric text file outside the levels directory must not be accepted.
            zip.putNextEntry(new ZipEntry("assets/Resources/other/2.txt"));
            zip.write(gzipLevel("not a level"));
            zip.closeEntry();
        }

        try {
            Map<Integer, byte[]> actual = OfficialLevelLibrary.readLevelFilesFromApks(
                    new File[]{apk}, OfficialLevelLibrary.LITE_CLASSIC_LEVEL_COUNT);
            assertEquals(2, actual.size());
            assertArrayEquals(firstLevel, actual.get(1));
            assertArrayEquals(lastLiteLevel, actual.get(21));
            assertEquals("kA1,0,kA2,0;1,8,2,90,3,15;1,1,2,180,3,-15;",
                    OfficialLevelLibrary.decodeLevelFileBytes(actual.get(1)));
        } finally {
            apk.delete();
        }
    }

    @Test
    public void decodesPlainTextModernLevelFileFallback() throws Exception {
        String raw = "kA1,0,kA2,0;1,8,2,90,3,15;";
        assertEquals(raw, OfficialLevelLibrary.decodeLevelFileBytes(
                raw.getBytes(StandardCharsets.UTF_8)));
    }

    private byte[] gzipLevel(String raw) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(bytes)) {
            gzip.write(raw.getBytes(StandardCharsets.UTF_8));
        }
        return bytes.toByteArray();
    }

    private File createTestApk(byte[] levelData) throws Exception {
        File apk = File.createTempFile("gd-level-data", ".apk");
        apk.deleteOnExit();
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(apk))) {
            if (levelData != null) {
                zip.putNextEntry(new ZipEntry("assets/Resources/LevelData.plist"));
                zip.write(levelData);
                zip.closeEntry();
            }
        }
        return apk;
    }

    private String makeCompleteOfficialEncoding(String raw) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(bytes)) {
            gzip.write(raw.getBytes(StandardCharsets.UTF_8));
        }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.toByteArray());
    }

    private String makeOfficialEncoding(String raw) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(bytes)) {
            gzip.write(raw.getBytes(StandardCharsets.UTF_8));
        }
        // The app restores the game's fixed 13-character prefix. The remainder
        // of the header contains an OS marker that GZIP readers are required to ignore.
        String full = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(bytes.toByteArray());
        return full.substring(13);
    }
}
