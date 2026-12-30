package com.example.overlaystudio;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.AssetManager;
import android.os.Looper;

import com.dd.plist.NSDictionary;
import com.dd.plist.NSObject;
import com.dd.plist.PropertyListParser;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public final class OfficialLevelLibrary {
    private OfficialLevelLibrary() { }

    /*
     * Level-map validation runs on ScreenAnalyzerActivity's importer thread.
     * Keep only the guide events and bounds after that pass so OverlayService
     * never has to decompress and parse the complete multi-level cache on its
     * main thread when screen sharing starts.
     */
    private static final Object LEVEL_DATA_CACHE_LOCK = new Object();
    private static Map<Integer, CachedLevelData> levelDataCache = Collections.emptyMap();
    private static long levelDataCacheLastModified = Long.MIN_VALUE;
    private static long levelDataCacheLength = Long.MIN_VALUE;

    private static final class CachedLevelData {
        final JSONArray events;
        final float[] bounds;

        CachedLevelData(JSONArray events, float minimumX, float maximumX) {
            this.events = events;
            this.bounds = new float[]{minimumX, maximumX};
        }
    }

    private static CachedLevelData getCachedLevelData(Context context, int levelId) {
        if (context == null || levelId < 1 || levelId > LEVEL_NAMES.length) return null;
        File cacheFile = new File(context.getApplicationContext().getFilesDir(), CACHE_NAME);
        if (!cacheFile.isFile()) {
            synchronized (LEVEL_DATA_CACHE_LOCK) {
                levelDataCache = Collections.emptyMap();
                levelDataCacheLastModified = Long.MIN_VALUE;
                levelDataCacheLength = Long.MIN_VALUE;
            }
            return null;
        }

        long lastModified = cacheFile.lastModified();
        long length = cacheFile.length();
        synchronized (LEVEL_DATA_CACHE_LOCK) {
            if (lastModified != levelDataCacheLastModified
                    || length != levelDataCacheLength) {
                levelDataCache = Collections.emptyMap();
                levelDataCacheLastModified = lastModified;
                levelDataCacheLength = length;
            }
            return levelDataCache.get(levelId);
        }
    }

    /** Returns the 22 official classic level names in their built-in order. */
    public static String[] getClassicLevelNames() {
        return LEVEL_NAMES.clone();
    }

    /** Returns classic names supported by the installed full or Lite game. */
    public static String[] getClassicLevelNames(Context context) {
        return getClassicLevelNames(getExpectedClassicLevelCount(context));
    }

    public static String[] getClassicLevelNames(int levelCount) {
        int safeCount = Math.max(0, Math.min(LEVEL_NAMES.length, levelCount));
        return Arrays.copyOf(LEVEL_NAMES, safeCount);
    }

    public static int getExpectedClassicLevelCount(Context context) {
        return getExpectedClassicLevelCountForPackage(getInstalledGamePackage(context));
    }

    static int getExpectedClassicLevelCountForPackage(String packageName) {
        return LITE_GAME_PACKAGE.equals(packageName)
                ? LITE_CLASSIC_LEVEL_COUNT : FULL_CLASSIC_LEVEL_COUNT;
    }

    /** Returns the official classic level name, or a safe fallback for an invalid ID. */
    public static String getClassicLevelName(int levelId) {
        if (levelId < 1 || levelId > LEVEL_NAMES.length) return "Unknown level";
        return LEVEL_NAMES[levelId - 1];
    }

    public static final String GAME_PACKAGE = "com.robtopx.geometryjump";
    public static final String LITE_GAME_PACKAGE = "com.robtopx.geometryjumplite";
    public static final int FULL_CLASSIC_LEVEL_COUNT = 22;
    public static final int LITE_CLASSIC_LEVEL_COUNT = 21;
    private static final String CACHE_NAME = "official_level_data.json.gz";
    // Bump whenever object classification or cue extraction changes.
    private static final int CACHE_FORMAT_VERSION = 5;
    // The official 13-character prefix restored before URL-safe Base64/GZIP decoding.
    private static final String OFFICIAL_PREFIX = "H4sIAAAAAAAAC";
    private static final int MAX_PLIST_BYTES = 80 * 1024 * 1024;
    private static final int MAX_DECOMPRESSED_LEVEL_BYTES = 64 * 1024 * 1024;
    private static final int MAX_LEVEL_FILE_BYTES = 16 * 1024 * 1024;
    private static final int MAX_ASSET_SCAN_ENTRIES = 12000;

    private static final String[] LEVEL_NAMES = {
            "Stereo Madness", "Back on Track", "Polargeist", "Dry Out",
            "Base After Base", "Can't Let Go", "Jumper", "Time Machine",
            "Cycles", "xStep", "Clutterfunk", "Theory of Everything",
            "Electroman Adventures", "Clubstep", "Electrodynamix",
            "Hexagon Force", "Blast Processing", "Theory of Everything 2",
            "Geometrical Dominator", "Deadlocked", "Fingerdash", "Dash"
    };

    public static final class ImportResult {
        public final boolean success;
        public final int levelsImported;
        public final int totalObjects;
        public final String message;

        ImportResult(boolean success, int levelsImported, int totalObjects, String message) {
            this.success = success;
            this.levelsImported = levelsImported;
            this.totalObjects = totalObjects;
            this.message = message;
        }
    }

    public static final class Summary {
        public final int levelsImported;
        public final int totalObjects;
        public final int hazards;
        public final int orbs;
        public final int pads;
        public final int portals;
        public final int cacheEditionLevelCount;

        Summary(int levelsImported, int totalObjects, int hazards,
                int orbs, int pads, int portals, int cacheEditionLevelCount) {
            this.levelsImported = levelsImported;
            this.cacheEditionLevelCount = cacheEditionLevelCount;
            this.totalObjects = totalObjects;
            this.hazards = hazards;
            this.orbs = orbs;
            this.pads = pads;
            this.portals = portals;
        }

        public String toDisplayString() {
            return levelsImported + "/" + cacheEditionLevelCount + " classic levels • "
                    + totalObjects + " objects • "
                    + hazards + " hazards • "
                    + orbs + " orbs • "
                    + pads + " pads • "
                    + portals + " portals";
        }
    }

    public static final class LevelObject {
        public final int id;
        public final float x;
        public final float y;
        public final GeometryDashObjectCatalog.Classification classification;

        LevelObject(int id, float x, float y) {
            this.id = id;
            this.x = x;
            this.y = y;
            this.classification = GeometryDashObjectCatalog.classify(id);
        }
    }

    public static final class ParsedLevel {
        public final int id;
        public final String name;
        public final List<LevelObject> objects;

        ParsedLevel(int id, String name, List<LevelObject> objects) {
            this.id = id;
            this.name = name;
            this.objects = objects;
        }
    }

    public static ImportResult importFromInstalledGame(Context context) {
        Context appContext = context.getApplicationContext();
        try {
            ApplicationInfo appInfo = getGameApplicationInfo(appContext);
            boolean lite = LITE_GAME_PACKAGE.equals(appInfo.packageName);
            int expectedLevels = lite ? LITE_CLASSIC_LEVEL_COUNT : FULL_CLASSIC_LEVEL_COUNT;
            String edition = lite ? "Geometry Dash Lite" : "Geometry Dash";

            // Geometry Dash 2.2+ stores official levels as individual gzip files:
            // Resources/levels/1.txt, Resources/levels/2.txt, and so on.
            // The old LevelData.plist path is retained only as a legacy fallback.
            Map<Integer, byte[]> levelFiles = new LinkedHashMap<>();
            try {
                levelFiles.putAll(readLevelFilesFromPackageAssets(appContext, appInfo, expectedLevels));
            } catch (Exception ignored) {
                // Continue with the installed APK/split APK scan below.
            }
            if (levelFiles.size() < expectedLevels) {
                try {
                    Map<Integer, byte[]> apkFiles = readLevelFilesFromApks(
                            getInstalledPackageApkFiles(appInfo), expectedLevels);
                    for (Map.Entry<Integer, byte[]> entry : apkFiles.entrySet()) {
                        if (!levelFiles.containsKey(entry.getKey())) {
                            levelFiles.put(entry.getKey(), entry.getValue());
                        }
                    }
                } catch (IOException ignored) {
                    // The legacy plist fallback may still succeed.
                }
            }

            boolean allModernLevelsFound = true;
            for (int id = 1; id <= expectedLevels; id++) {
                if (!levelFiles.containsKey(id)) {
                    allModernLevelsFound = false;
                    break;
                }
            }
            if (allModernLevelsFound) {
                return importLevelFiles(appContext, levelFiles, expectedLevels);
            }

            byte[] plistBytes = null;
            try {
                plistBytes = readLevelDataFromPackageAssets(appContext, appInfo);
            } catch (IOException ignored) {
                // Check the base APK and split APKs next.
            }
            if (plistBytes == null) {
                try {
                    plistBytes = readLevelDataFromApks(getInstalledPackageApkFiles(appInfo));
                } catch (IOException ignored) {
                    // Report the actual missing per-level IDs below.
                }
            }
            if (plistBytes != null) {
                return importPlistBytes(appContext, plistBytes, expectedLevels);
            }

            StringBuilder missing = new StringBuilder();
            int found = 0;
            for (int id = 1; id <= expectedLevels; id++) {
                if (levelFiles.containsKey(id)) {
                    found++;
                } else {
                    if (missing.length() > 0) missing.append(", ");
                    missing.append(id).append(".txt");
                }
            }
            return new ImportResult(false, 0, 0,
                    "Could not read the " + edition + " level files. Found " + found
                            + "/" + expectedLevels + " files in Resources/levels; missing: "
                            + missing + ". The old LevelData.plist file is not present "
                            + "in this game build.");
        } catch (PackageManager.NameNotFoundException error) {
            return new ImportResult(false, 0, 0,
                    "Geometry Dash or Geometry Dash Lite was not found in this Android profile. Install or enable the official RobTop game.");
        } catch (Exception error) {
            return new ImportResult(false, 0, 0,
                    "Import failed: " + safeMessage(error));
        }
    }
    /**
     * Returns the installed Geometry Dash package ID, including the free Lite edition.
     * Android package visibility can make direct package lookup unreliable on some
     * devices, so fall back to the visible launcher-app list declared in the manifest.
     */
    public static String getInstalledGamePackage(Context context) {
        if (context == null) return null;
        try {
            return getGameApplicationInfo(context.getApplicationContext()).packageName;
        } catch (PackageManager.NameNotFoundException notFound) {
            return null;
        }
    }

    private static ApplicationInfo getGameApplicationInfo(Context context)
            throws PackageManager.NameNotFoundException {
        PackageManager packageManager = context.getPackageManager();
        String[] knownPackages = {GAME_PACKAGE, "com.robtopx.geometryjump2", LITE_GAME_PACKAGE};
        for (String packageName : knownPackages) {
            try {
                return packageManager.getApplicationInfo(packageName, 0);
            } catch (PackageManager.NameNotFoundException ignored) {
                // Try the next known package, then the launcher-query fallback below.
            }
        }

        Intent launcherIntent = new Intent(Intent.ACTION_MAIN);
        launcherIntent.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> launchers = packageManager.queryIntentActivities(launcherIntent, 0);
        for (ResolveInfo resolveInfo : launchers) {
            if (resolveInfo == null || resolveInfo.activityInfo == null
                    || resolveInfo.activityInfo.applicationInfo == null) {
                continue;
            }

            ApplicationInfo candidate = resolveInfo.activityInfo.applicationInfo;
            String packageName = candidate.packageName;
            if (packageName == null || !packageName.startsWith("com.robtopx.")) {
                continue;
            }

            CharSequence label = resolveInfo.loadLabel(packageManager);
            if (label != null) {
                String appLabel = label.toString().trim();
                if ("Geometry Dash".equalsIgnoreCase(appLabel)
                        || "Geometry Dash Lite".equalsIgnoreCase(appLabel)) {
                    return candidate;
                }
            }
        }

        throw new PackageManager.NameNotFoundException(
                "No installed RobTop app named Geometry Dash was visible to Android.");
    }

    /**
     * Reads resources through the target game's AssetManager first. This is the
     * Android-supported route for assets distributed across base and split APKs.
     */
    private static byte[] readLevelDataFromPackageAssets(Context context,
                                                          ApplicationInfo appInfo)
            throws PackageManager.NameNotFoundException, IOException {
        Context gameContext = context.createPackageContext(appInfo.packageName, 0);
        String[] assetPaths = {
                "Resources/LevelData.plist",
                "resources/LevelData.plist",
                "LevelData.plist",
                "assets/Resources/LevelData.plist"
        };
        for (String assetPath : assetPaths) {
            try {
                InputStream input = gameContext.getAssets().open(assetPath);
                return readBounded(input, MAX_PLIST_BYTES);
            } catch (IOException notFound) {
                // Try the next known resource path.
            }
        }

        // Cocos2d builds have used slightly different resource-directory casing.
        // Search only the common top-level resource folders, not the entire asset tree.
        String[] roots = gameContext.getAssets().list("");
        if (roots != null) {
            for (String root : roots) {
                if (!"resources".equalsIgnoreCase(root)) continue;
                String[] children = gameContext.getAssets().list(root);
                if (children == null) continue;
                for (String child : children) {
                    if ("LevelData.plist".equalsIgnoreCase(child)) {
                        InputStream input = gameContext.getAssets().open(root + "/" + child);
                        return readBounded(input, MAX_PLIST_BYTES);
                    }
                }
            }
        }
        return null;
    }

    /**
     * Finds numeric per-level files from the Geometry Dash 2.2+ Resources/levels
     * directory. AssetManager paths omit the APK's leading "assets/" component.
     */
    private static Map<Integer, byte[]> readLevelFilesFromPackageAssets(
            Context context, ApplicationInfo appInfo, int expectedLevelCount)
            throws PackageManager.NameNotFoundException, IOException {
        Context gameContext = context.createPackageContext(appInfo.packageName, 0);
        Map<Integer, byte[]> found = new LinkedHashMap<>();
        AssetManager assets = gameContext.getAssets();

        // The normal Geometry Dash layout is deterministic. Probe those exact paths
        // first instead of walking thousands of unrelated game assets on every import.
        String[] roots = {
                "Resources/levels/", "resources/levels/",
                "Resources/Levels/", "resources/Levels/"
        };
        for (int id = 1; id <= expectedLevelCount; id++) {
            boolean loaded = false;
            for (String root : roots) {
                String[] names = {id + ".txt", id + ".TXT"};
                for (String name : names) {
                    try (InputStream input = assets.open(root + name)) {
                        found.put(id, readBounded(input, MAX_LEVEL_FILE_BYTES));
                        loaded = true;
                        break;
                    } catch (IOException ignored) {
                        // Try the next common directory/file-name casing.
                    }
                }
                if (loaded) break;
            }
        }

        boolean complete = true;
        for (int id = 1; id <= expectedLevelCount; id++) {
            if (!found.containsKey(id)) {
                complete = false;
                break;
            }
        }
        if (!complete) {
            // Compatibility fallback for game builds using a different asset layout.
            int[] visited = new int[]{0};
            collectLevelAssets(assets, "", 0, visited, found);
        }
        return found;
    }

    private static void collectLevelAssets(AssetManager assets, String directory,
                                          int depth, int[] visited,
                                          Map<Integer, byte[]> found) throws IOException {
        if (depth > 7 || visited[0] >= MAX_ASSET_SCAN_ENTRIES
                || found.size() >= FULL_CLASSIC_LEVEL_COUNT) return;
        String[] children = assets.list(directory);
        if (children == null) return;

        for (String child : children) {
            if (++visited[0] > MAX_ASSET_SCAN_ENTRIES) return;
            String path = directory.isEmpty() ? child : directory + "/" + child;
            int levelId = getLevelFileId(path, FULL_CLASSIC_LEVEL_COUNT);
            if (levelId > 0 && !found.containsKey(levelId)) {
                try (InputStream input = assets.open(path)) {
                    found.put(levelId, readBounded(input, MAX_LEVEL_FILE_BYTES));
                } catch (IOException ignored) {
                    // An unreadable candidate should not prevent checking other assets.
                }
                continue;
            }

            if (depth < 7) {
                String[] nested = assets.list(path);
                if (nested != null && nested.length > 0) {
                    collectLevelAssets(assets, path, depth + 1, visited, found);
                }
            }
        }
    }

    private static int getLevelFileId(String path, int expectedLevelCount) {
        if (path == null) return -1;
        String normalized = path.replace('\\', '/');
        String[] parts = normalized.split("/");
        if (parts.length < 2) return -1;

        boolean insideLevelsDirectory = false;
        for (int i = 0; i < parts.length - 1; i++) {
            if ("levels".equalsIgnoreCase(parts[i])) {
                insideLevelsDirectory = true;
                break;
            }
        }
        if (!insideLevelsDirectory) return -1;

        String fileName = parts[parts.length - 1];
        int dot = fileName.lastIndexOf('.');
        if (dot <= 0 || !"txt".equalsIgnoreCase(fileName.substring(dot + 1))) {
            return -1;
        }
        try {
            int id = Integer.parseInt(fileName.substring(0, dot));
            return id >= 1 && id <= expectedLevelCount ? id : -1;
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    private static File[] getInstalledPackageApkFiles(ApplicationInfo appInfo) {
        List<File> apks = new ArrayList<>();
        if (appInfo.sourceDir != null && !appInfo.sourceDir.trim().isEmpty()) {
            apks.add(new File(appInfo.sourceDir));
        }
        if (appInfo.splitSourceDirs != null) {
            for (String splitPath : appInfo.splitSourceDirs) {
                if (splitPath != null && !splitPath.trim().isEmpty()) {
                    apks.add(new File(splitPath));
                }
            }
        }
        return apks.toArray(new File[0]);
    }

    static byte[] readLevelDataFromApks(File[] apks) throws IOException {
        boolean readableApkFound = false;
        if (apks != null) {
            for (File apk : apks) {
                if (apk == null || !apk.isFile() || !apk.canRead()) continue;
                readableApkFound = true;
                byte[] data = readLevelDataFromApk(apk);
                if (data != null) return data;
            }
        }
        if (!readableApkFound) {
            throw new IOException(
                    "Android did not allow access to the installed game package.");
        }
        return null;
    }

    static Map<Integer, byte[]> readLevelFilesFromApks(File[] apks, int expectedLevelCount)
            throws IOException {
        Map<Integer, byte[]> found = new LinkedHashMap<>();
        if (apks == null) return found;

        String[] roots = {
                "assets/Resources/levels/", "assets/resources/levels/",
                "assets/Resources/Levels/", "assets/resources/Levels/",
                "Resources/levels/", "resources/levels/",
                "Resources/Levels/", "resources/Levels/"
        };

        for (File apk : apks) {
            if (apk == null || !apk.isFile() || !apk.canRead()) continue;
            try (ZipFile zip = new ZipFile(apk)) {
                // ZipFile.getEntry() is a direct lookup. On standard installs this
                // avoids enumerating the entire APK just to find 21 small level files.
                for (int id = 1; id <= expectedLevelCount; id++) {
                    if (found.containsKey(id)) continue;
                    boolean loaded = false;
                    for (String root : roots) {
                        String[] names = {id + ".txt", id + ".TXT"};
                        for (String name : names) {
                            ZipEntry entry = zip.getEntry(root + name);
                            if (entry == null || entry.isDirectory()) continue;
                            try {
                                found.put(id, readBounded(
                                        zip.getInputStream(entry), MAX_LEVEL_FILE_BYTES));
                                loaded = true;
                                break;
                            } catch (IOException ignored) {
                                // Try another spelling or the next split APK.
                            }
                        }
                        if (loaded) break;
                    }
                }

                boolean complete = true;
                for (int id = 1; id <= expectedLevelCount; id++) {
                    if (!found.containsKey(id)) {
                        complete = false;
                        break;
                    }
                }

                if (!complete) {
                    // Last-resort compatibility scan for unusual capitalization/layouts.
                    java.util.Enumeration<? extends ZipEntry> entries = zip.entries();
                    while (entries.hasMoreElements()) {
                        ZipEntry entry = entries.nextElement();
                        if (entry.isDirectory()) continue;
                        int levelId = getLevelFileId(entry.getName(), expectedLevelCount);
                        if (levelId <= 0 || found.containsKey(levelId)) continue;
                        try {
                            found.put(levelId, readBounded(
                                    zip.getInputStream(entry), MAX_LEVEL_FILE_BYTES));
                        } catch (IOException ignored) {
                            // Continue scanning; a split APK may contain a readable copy.
                        }
                    }
                }
            }
            boolean complete = true;
            for (int id = 1; id <= expectedLevelCount; id++) {
                if (!found.containsKey(id)) {
                    complete = false;
                    break;
                }
            }
            if (complete) break;
        }
        return found;
    }

    private static byte[] readLevelDataFromApk(File apk) throws IOException {
        String[] likelyPaths = {
                "assets/Resources/LevelData.plist",
                "Resources/LevelData.plist",
                "assets/LevelData.plist",
                "LevelData.plist"
        };

        try (ZipFile zip = new ZipFile(apk)) {
            for (String path : likelyPaths) {
                ZipEntry entry = zip.getEntry(path);
                if (entry != null) return readBounded(zip.getInputStream(entry), MAX_PLIST_BYTES);
            }

            java.util.Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (!entry.isDirectory() && "LevelData.plist".equalsIgnoreCase(
                        entry.getName().substring(entry.getName().lastIndexOf('/') + 1))) {
                    return readBounded(zip.getInputStream(entry), MAX_PLIST_BYTES);
                }
            }
        }
        return null;
    }

    private static byte[] readBounded(InputStream input, int maximumBytes) throws IOException {
        try (InputStream source = input;
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[16 * 1024];
            int read;
            int total = 0;
            while ((read = source.read(buffer)) != -1) {
                total += read;
                if (total > maximumBytes) {
                    throw new IOException("The level resource is larger than the safety limit.");
                }
                output.write(buffer, 0, read);
            }
            return output.toByteArray();
        }
    }

    static ImportResult importPlistBytes(Context context, byte[] plistBytes) {
        return importPlistBytes(context, plistBytes, FULL_CLASSIC_LEVEL_COUNT);
    }

    static ImportResult importPlistBytes(Context context, byte[] plistBytes,
                                         int expectedLevelCount) {
        int requiredLevelCount = Math.max(1,
                Math.min(LEVEL_NAMES.length, expectedLevelCount));
        if (plistBytes == null || plistBytes.length == 0) {
            return new ImportResult(false, 0, 0, "The selected level data file is empty.");
        }
        if (plistBytes.length > MAX_PLIST_BYTES) {
            return new ImportResult(false, 0, 0, "The level data file is too large.");
        }

        try {
            NSObject parsed = PropertyListParser.parse(plistBytes);
            if (!(parsed instanceof NSDictionary)) {
                return new ImportResult(false, 0, 0,
                        "The level data file does not contain a property-list dictionary.");
            }

            NSDictionary dictionary = (NSDictionary) parsed;
            List<ParsedLevel> parsedLevels = new ArrayList<>();
            for (int id = 1; id <= requiredLevelCount; id++) {
                NSObject entry = dictionary.get(Integer.toString(id));
                if (entry == null) {
                    return new ImportResult(false, 0, 0,
                            "The installed game data is missing level " + id
                                    + " (" + LEVEL_NAMES[id - 1] + "); expected "
                                    + requiredLevelCount + " classic levels.");
                }

                Object javaValue = entry.toJavaObject();
                if (javaValue == null) {
                    return new ImportResult(false, 0, 0,
                            "Official level " + id + " has no readable level string.");
                }

                String decoded = decodeOfficialLevelString(javaValue.toString());
                ParsedLevel level = parseLevel(id, LEVEL_NAMES[id - 1], decoded);
                if (level.objects.isEmpty()) {
                    return new ImportResult(false, 0, 0,
                            "Official level " + id + " decoded, but contained no readable objects.");
                }
                parsedLevels.add(level);
            }
            return writeParsedLevelsToCache(context, parsedLevels, requiredLevelCount);
        } catch (Exception error) {
            return new ImportResult(false, 0, 0,
                    "Could not decode official levels: " + safeMessage(error));
        }
    }

    /**
     * Imports the 2.2+ numeric level files. These files contain gzip-compressed
     * raw level strings, rather than the truncated Base64 strings in LevelData.plist.
     */
    static ImportResult importLevelFiles(Context context, Map<Integer, byte[]> levelFiles,
                                         int expectedLevelCount) {
        int requiredLevelCount = Math.max(1,
                Math.min(LEVEL_NAMES.length, expectedLevelCount));
        if (levelFiles == null) {
            return new ImportResult(false, 0, 0, "No per-level resource files were found.");
        }

        try {
            List<ParsedLevel> parsedLevels = new ArrayList<>();
            for (int id = 1; id <= requiredLevelCount; id++) {
                byte[] bytes = levelFiles.get(id);
                if (bytes == null || bytes.length == 0) {
                    return new ImportResult(false, 0, 0,
                            "The installed game data is missing level file " + id
                                    + ".txt (" + LEVEL_NAMES[id - 1] + ").");
                }

                String raw = decodeLevelFileBytes(bytes);
                ParsedLevel level = parseLevel(id, LEVEL_NAMES[id - 1], raw);
                if (level.objects.isEmpty()) {
                    return new ImportResult(false, 0, 0,
                            "Level file " + id + ".txt was decoded but contained no readable objects.");
                }
                parsedLevels.add(level);
            }
            return writeParsedLevelsToCache(context, parsedLevels, requiredLevelCount);
        } catch (Exception error) {
            return new ImportResult(false, 0, 0,
                    "Could not decode the installed level files: " + safeMessage(error));
        }
    }

    static String decodeLevelFileBytes(byte[] bytes) throws IOException {
        if (bytes == null || bytes.length == 0) {
            throw new IOException("A level file is empty.");
        }
        if (bytes.length > MAX_LEVEL_FILE_BYTES) {
            throw new IOException("A level file exceeds the size limit.");
        }

        // Geometry Dash 2.2+ per-level files are gzip streams containing raw
        // level strings. Accept plain UTF-8 as a compatibility fallback.
        if (bytes.length >= 2 && (bytes[0] & 0xff) == 0x1f
                && (bytes[1] & 0xff) == 0x8b) {
            try (GZIPInputStream gzip =
                         new GZIPInputStream(new ByteArrayInputStream(bytes))) {
                return normalizeRawLevel(new String(
                        readBounded(gzip, MAX_DECOMPRESSED_LEVEL_BYTES),
                        StandardCharsets.UTF_8));
            }
        }

        String text = normalizeRawLevel(new String(bytes, StandardCharsets.UTF_8));
        if (text.indexOf(';') >= 0) return text;
        // Some legacy/custom builds may still store a truncated official string.
        return decodeOfficialLevelString(text);
    }

    private static String normalizeRawLevel(String text) {
        if (text == null) return "";
        String result = text.trim();
        if (!result.isEmpty() && result.charAt(0) == '\uFEFF') {
            result = result.substring(1);
        }
        return result;
    }

    private static ImportResult writeParsedLevelsToCache(Context context,
                                                          List<ParsedLevel> parsedLevels,
                                                          int expectedLevelCount)
            throws IOException, JSONException {
        JSONArray levels = new JSONArray();
        int totalObjects = 0;
        int totalHazards = 0;
        int totalOrbs = 0;
        int totalPads = 0;
        int totalPortals = 0;

        for (ParsedLevel level : parsedLevels) {
            JSONObject levelJson = new JSONObject();
            levelJson.put("id", level.id);
            levelJson.put("name", level.name);
            JSONArray objectsJson = new JSONArray();
            JSONArray eventSequence = new JSONArray();
            List<LevelObject> guideEvents = getGuideEventsInOrder(level);
            int levelHazards = 0;
            int levelOrbs = 0;
            int levelPads = 0;
            int levelPortals = 0;

            List<LevelObject> sortedObjects = new ArrayList<>(level.objects);
            Collections.sort(sortedObjects, Comparator.comparingDouble(object -> object.x));

            for (LevelObject object : sortedObjects) {
                JSONObject objectJson = new JSONObject();
                objectJson.put("id", object.id);
                objectJson.put("x", object.x);
                objectJson.put("y", object.y);
                objectJson.put("category", object.classification.category);
                objectJson.put("label", object.classification.label);
                objectJson.put("guideAction", object.classification.guideAction);
                objectJson.put("guideRelevant", object.classification.guideRelevant);
                objectsJson.put(objectJson);

                String category = object.classification.category;
                if ("SPIKE".equals(category) || "SAW".equals(category)) {
                    levelHazards++;
                } else if (category.endsWith("_ORB")) {
                    levelOrbs++;
                } else if (category.endsWith("_PAD")) {
                    levelPads++;
                } else if (category.endsWith("_PORTAL")
                        || "GRAVITY_NORMAL".equals(category)
                        || "GRAVITY_FLIP".equals(category)
                        || "OTHER_PORTAL".equals(category)
                        || category.startsWith("SPEED_")) {
                    levelPortals++;
                }
            }

            for (LevelObject object : guideEvents) {
                JSONObject event = new JSONObject();
                event.put("id", object.id);
                event.put("x", object.x);
                event.put("y", object.y);
                event.put("category", object.classification.category);
                event.put("label", object.classification.label);
                event.put("action", object.classification.guideAction);
                eventSequence.put(event);
            }

            levelJson.put("objects", objectsJson);
            levelJson.put("eventSequence", eventSequence);
            levelJson.put("objectCount", objectsJson.length());
            levelJson.put("eventCount", eventSequence.length());
            levelJson.put("hazards", levelHazards);
            levelJson.put("orbs", levelOrbs);
            levelJson.put("pads", levelPads);
            levelJson.put("portals", levelPortals);
            levels.put(levelJson);
            totalObjects += level.objects.size();
            totalHazards += levelHazards;
            totalOrbs += levelOrbs;
            totalPads += levelPads;
            totalPortals += levelPortals;
        }

        JSONObject cache = new JSONObject();
        cache.put("formatVersion", CACHE_FORMAT_VERSION);
        cache.put("editionLevelCount", expectedLevelCount);
        cache.put("classicLevelCount", levels.length());
        cache.put("totalObjects", totalObjects);
        cache.put("hazards", totalHazards);
        cache.put("orbs", totalOrbs);
        cache.put("pads", totalPads);
        cache.put("portals", totalPortals);
        cache.put("levels", levels);
        writeCache(context, cache);

        return new ImportResult(true, levels.length(), totalObjects,
                "Imported all " + expectedLevelCount + " official classic levels.");
    }

    static List<LevelObject> getGuideEventsInOrder(ParsedLevel level) {
        List<LevelObject> events = new ArrayList<>();
        if (level == null || level.objects == null) return events;

        for (LevelObject object : level.objects) {
            if (object != null && object.classification.guideRelevant) {
                events.add(object);
            }
        }
        Collections.sort(events, Comparator.comparingDouble(object -> object.x));
        return events;
    }

    static String decodeOfficialLevelString(String truncatedBase64) throws IOException {
        if (truncatedBase64 == null || truncatedBase64.trim().isEmpty()) {
            throw new IOException("An official level string is empty.");
        }

        // LevelData.plist stores a truncated URL-safe Base64 value, while some
        // installed 2.2+ builds expose the complete GZIP/Base64 string. Do not
        // prepend the legacy header when it is already present.
        String encoded = truncatedBase64.trim().replaceAll("\\s+", "");
        // GZIP headers can differ in their OS/flags bytes, so a complete
        // stream is identified by the stable Base64 GZIP signature, not the
        // one exact legacy prefix used by LevelData.plist.
        String completeBase64 = encoded.startsWith("H4sI")
                ? encoded : OFFICIAL_PREFIX + encoded;

        byte[] compressed = null;
        IllegalArgumentException urlError = null;
        try {
            compressed = Base64.getUrlDecoder().decode(completeBase64);
        } catch (IllegalArgumentException error) {
            urlError = error;
            try {
                // Accept standard Base64 as well as the URL-safe alphabet.
                compressed = Base64.getDecoder().decode(completeBase64);
            } catch (IllegalArgumentException standardError) {
                standardError.addSuppressed(urlError);
                throw new IOException(
                        "The installed level string is neither valid complete nor truncated Base64.",
                        standardError);
            }
        }

        if (compressed.length < 2 || (compressed[0] & 0xff) != 0x1f
                || (compressed[1] & 0xff) != 0x8b) {
            throw new IOException(
                    "The Base64 level data decoded, but it was not a GZIP level stream.");
        }

        try (GZIPInputStream gzip = new GZIPInputStream(new ByteArrayInputStream(compressed))) {
            byte[] raw = readBounded(gzip, MAX_DECOMPRESSED_LEVEL_BYTES);
            return normalizeRawLevel(new String(raw, StandardCharsets.UTF_8));
        }
    }

    static ParsedLevel parseLevel(int id, String name, String rawLevel) throws IOException {
        if (rawLevel == null || rawLevel.isEmpty()) {
            throw new IOException("The decoded level string is empty.");
        }

        String[] segments = rawLevel.split(";", -1);
        List<LevelObject> objects = new ArrayList<>();

        for (int i = 1; i < segments.length; i++) {
            String segment = segments[i].trim();
            if (segment.isEmpty()) continue;

            String[] pairs = segment.split(",");
            if (pairs.length < 6 || pairs.length % 2 != 0) continue;

            Integer objectId = null;
            Float x = null;
            Float y = null;

            for (int p = 0; p + 1 < pairs.length; p += 2) {
                String key = pairs[p].trim();
                String value = pairs[p + 1].trim();
                try {
                    if ("1".equals(key)) objectId = Integer.parseInt(value);
                    else if ("2".equals(key)) x = Float.parseFloat(value);
                    else if ("3".equals(key)) y = Float.parseFloat(value);
                } catch (NumberFormatException ignored) {
                    // Ignore malformed properties and validate the object below.
                }
            }

            if (objectId != null && x != null && y != null
                    && Float.isFinite(x) && Float.isFinite(y)) {
                objects.add(new LevelObject(objectId, x, y));
            }
        }

        return new ParsedLevel(id, name, objects);
    }

    private static void writeCache(Context context, JSONObject cache)
            throws IOException, JSONException {
        File target = new File(context.getFilesDir(), CACHE_NAME);
        File temporary = new File(context.getFilesDir(), CACHE_NAME + ".tmp");

        try (GZIPOutputStream gzip = new GZIPOutputStream(new FileOutputStream(temporary))) {
            gzip.write(cache.toString().getBytes(StandardCharsets.UTF_8));
        }

        if (target.exists() && !target.delete()) {
            temporary.delete();
            throw new IOException("Could not replace the previous level cache.");
        }
        if (!temporary.renameTo(target)) {
            temporary.delete();
            throw new IOException("Could not save the imported level cache.");
        }
        synchronized (LEVEL_DATA_CACHE_LOCK) {
            levelDataCache = Collections.emptyMap();
            levelDataCacheLastModified = Long.MIN_VALUE;
            levelDataCacheLength = Long.MIN_VALUE;
        }
    }


    /**
     * Returns the cached guide-relevant objects in ascending X order.
     * Empty result means the level is not imported or its cache is unreadable.
     */
    public static JSONArray getLevelEventSequence(Context context, int levelId) {
        CachedLevelData cached = getCachedLevelData(context, levelId);
        if (cached != null) return cached.events;
        if (Looper.myLooper() == Looper.getMainLooper()) return new JSONArray();

        File cacheFile = new File(context.getFilesDir(), CACHE_NAME);
        if (!cacheFile.isFile()) return new JSONArray();

        try (GZIPInputStream gzip = new GZIPInputStream(new FileInputStream(cacheFile))) {
            byte[] bytes = readBounded(gzip, MAX_DECOMPRESSED_LEVEL_BYTES);
            JSONObject cache = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            JSONArray levels = cache.optJSONArray("levels");
            if (levels == null) return new JSONArray();

            for (int i = 0; i < levels.length(); i++) {
                JSONObject level = levels.optJSONObject(i);
                if (level != null && level.optInt("id", -1) == levelId) {
                    JSONArray events = level.optJSONArray("eventSequence");
                    return events == null ? new JSONArray() : events;
                }
            }
        } catch (Exception ignored) {
            // A corrupt cache is treated as unavailable; import can be run again.
        }
        return new JSONArray();
    }

    /**
     * Returns the minimum and maximum X coordinates of every imported object in a level.
     * Null means that level bounds are unavailable in the local cache.
     */
    public static float[] getLevelXBounds(Context context, int levelId) {
        if (context == null || levelId < 1 || levelId > LEVEL_NAMES.length) return null;
        CachedLevelData cached = getCachedLevelData(context, levelId);
        if (cached != null) return cached.bounds.clone();
        if (Looper.myLooper() == Looper.getMainLooper()) return null;
        File cacheFile = new File(context.getFilesDir(), CACHE_NAME);
        if (!cacheFile.isFile()) return null;

        try (GZIPInputStream gzip = new GZIPInputStream(new FileInputStream(cacheFile))) {
            byte[] bytes = readBounded(gzip, MAX_DECOMPRESSED_LEVEL_BYTES);
            JSONObject cache = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            JSONArray levels = cache.optJSONArray("levels");
            if (levels == null) return null;

            for (int i = 0; i < levels.length(); i++) {
                JSONObject level = levels.optJSONObject(i);
                if (level == null || level.optInt("id", -1) != levelId) continue;

                JSONArray objects = level.optJSONArray("objects");
                if (objects == null || objects.length() == 0) return null;

                float minimumX = Float.POSITIVE_INFINITY;
                float maximumX = Float.NEGATIVE_INFINITY;
                for (int j = 0; j < objects.length(); j++) {
                    JSONObject object = objects.optJSONObject(j);
                    if (object == null) continue;
                    double value = object.optDouble("x", Double.NaN);
                    if (!Double.isFinite(value) || value < -1000000d
                            || value > 100000000d) continue;
                    minimumX = Math.min(minimumX, (float) value);
                    maximumX = Math.max(maximumX, (float) value);
                }

                if (!Float.isFinite(minimumX) || !Float.isFinite(maximumX)
                        || maximumX <= minimumX) return null;
                return new float[]{minimumX, maximumX};
            }
        } catch (Exception ignored) {
            // A missing or unreadable cache is reported as unavailable.
        }
        return null;
    }

    public static Summary getSummary(Context context) {
        File cacheFile = new File(context.getFilesDir(), CACHE_NAME);
        if (!cacheFile.isFile()) return null;

        try (GZIPInputStream gzip = new GZIPInputStream(new FileInputStream(cacheFile))) {
            byte[] bytes = readBounded(gzip, MAX_DECOMPRESSED_LEVEL_BYTES);
            JSONObject cache = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            return new Summary(
                    cache.optInt("classicLevelCount", 0),
                    cache.optInt("totalObjects", 0),
                    cache.optInt("hazards", 0),
                    cache.optInt("orbs", 0),
                    cache.optInt("pads", 0),
                    cache.optInt("portals", 0),
                    cache.optInt("editionLevelCount", FULL_CLASSIC_LEVEL_COUNT));
        } catch (Exception ignored) {
            return null;
        }
    }

    static boolean isSupportedCacheFormat(int formatVersion) {
        return formatVersion == CACHE_FORMAT_VERSION;
    }

    /**
     * Validates the entire compressed cache with one file read. The old activity
     * called getLevelXBounds() and getLevelEventSequence() for every level; each
     * call decompressed and reparsed the full cache, causing dozens of full reads.
     */
    public static boolean hasCompleteLevelMaps(Context context, int expectedLevelCount) {
        if (context == null) return false;
        int required = Math.max(1, Math.min(LEVEL_NAMES.length, expectedLevelCount));
        File cacheFile = new File(context.getFilesDir(), CACHE_NAME);
        if (!cacheFile.isFile()) return false;

        long sourceLastModified = cacheFile.lastModified();
        long sourceLength = cacheFile.length();
        Map<Integer, CachedLevelData> validatedLevelData = new LinkedHashMap<>();
        try (GZIPInputStream gzip = new GZIPInputStream(new FileInputStream(cacheFile))) {
            byte[] bytes = readBounded(gzip, MAX_DECOMPRESSED_LEVEL_BYTES);
            JSONObject cache = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            if (!isSupportedCacheFormat(cache.optInt("formatVersion", 0))
                    || cache.optInt("classicLevelCount", 0) < required
                    || cache.optInt("hazards", 0) <= 0) {
                return false;
            }

            JSONArray levels = cache.optJSONArray("levels");
            if (levels == null) return false;
            boolean[] found = new boolean[required + 1];

            for (int i = 0; i < levels.length(); i++) {
                JSONObject level = levels.optJSONObject(i);
                if (level == null) continue;
                int id = level.optInt("id", -1);
                if (id < 1 || id > required) continue;

                JSONArray objects = level.optJSONArray("objects");
                JSONArray events = level.optJSONArray("eventSequence");
                if (objects == null || objects.length() == 0
                        || events == null || events.length() == 0) {
                    return false;
                }

                double minimumX = Double.POSITIVE_INFINITY;
                double maximumX = Double.NEGATIVE_INFINITY;
                for (int j = 0; j < objects.length(); j++) {
                    JSONObject object = objects.optJSONObject(j);
                    if (object == null) continue;
                    double x = object.optDouble("x", Double.NaN);
                    if (!Double.isFinite(x) || x < -1000000d || x > 100000000d) continue;
                    minimumX = Math.min(minimumX, x);
                    maximumX = Math.max(maximumX, x);
                }
                if (!Double.isFinite(minimumX) || !Double.isFinite(maximumX)
                        || maximumX <= minimumX) {
                    return false;
                }
                found[id] = true;
                validatedLevelData.put(id, new CachedLevelData(
                        events, (float) minimumX, (float) maximumX));
            }

            for (int id = 1; id <= required; id++) {
                if (!found[id]) return false;
            }

            // Publish only if the source file stayed unchanged during validation.
            // The cache contains only cue events and X bounds, not every raw object.
            if (cacheFile.isFile()
                    && cacheFile.lastModified() == sourceLastModified
                    && cacheFile.length() == sourceLength) {
                synchronized (LEVEL_DATA_CACHE_LOCK) {
                    levelDataCache = Collections.unmodifiableMap(validatedLevelData);
                    levelDataCacheLastModified = sourceLastModified;
                    levelDataCacheLength = sourceLength;
                }
            }
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private static String safeMessage(Throwable error) {
        String message = error.getMessage();
        if (message == null || message.trim().isEmpty()) return "Unknown error";
        return message.length() > 160 ? message.substring(0, 160) : message;
    }
}
