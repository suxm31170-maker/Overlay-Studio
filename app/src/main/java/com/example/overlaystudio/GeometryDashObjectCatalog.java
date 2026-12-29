package com.example.overlaystudio;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Curated Geometry Dash object semantics.
 * Unknown IDs intentionally remain UNKNOWN instead of being guessed.
 */
public final class GeometryDashObjectCatalog {
    private GeometryDashObjectCatalog() { }

    public static final class Classification {
        public final String category;
        public final String label;
        public final String guideAction;
        public final boolean guideRelevant;

        Classification(String category, String label, String guideAction, boolean guideRelevant) {
            this.category = category;
            this.label = label;
            this.guideAction = guideAction;
            this.guideRelevant = guideRelevant;
        }
    }

    private static final Map<Integer, Classification> OBJECTS;

    static {
        Map<Integer, Classification> objects = new HashMap<>();

        add(objects, "SPIKE", "Spike", "PLAN_JUMP", true,
                8, 39, 103, 177, 178, 179, 363, 364, 365, 366, 367, 368,
                392, 397, 398, 399, 421, 422, 458, 459,
                1701, 1703, 1708, 1709, 1710, 1716, 1717, 1718,
                1725, 1726, 1727);
        add(objects, "SAW", "Saw/round hazard", "PLAN_AVOIDANCE", true,
                88, 89, 98, 183, 184, 185, 186, 187, 446, 447,
                1702, 1705, 1706, 1707, 1728, 1729);

        add(objects, "YELLOW_PAD", "Yellow jump pad", "AUTO_LAUNCH", true, 35);
        add(objects, "PINK_PAD", "Pink jump pad", "AUTO_LAUNCH", true, 140);
        add(objects, "RED_PAD", "Red jump pad", "AUTO_LAUNCH", true, 1332);
        add(objects, "GRAVITY_PAD", "Gravity jump pad", "AUTO_LAUNCH_GRAVITY", true, 67);

        add(objects, "YELLOW_ORB", "Yellow jump orb", "TAP_WHEN_ALIGNED", true, 36);
        add(objects, "PINK_ORB", "Pink jump orb", "TAP_WHEN_ALIGNED", true, 141);
        add(objects, "RED_ORB", "Red jump orb", "TAP_WHEN_ALIGNED", true, 1333);
        add(objects, "GRAVITY_ORB", "Gravity orb", "TAP_WHEN_ALIGNED", true, 84);
        add(objects, "GREEN_ORB", "Green jump orb", "TAP_WHEN_ALIGNED", true, 1022);
        add(objects, "BLACK_ORB", "Black jump orb", "TAP_WHEN_ALIGNED", true, 1330);
        add(objects, "DASH_ORB", "Green dash orb", "TAP_WHEN_ALIGNED", true, 1704);
        add(objects, "REVERSE_DASH_ORB", "Pink gravity dash orb",
                "TAP_WHEN_ALIGNED", true, 1751);
        // Trigger orbs are not direct player-tap inputs.
        add(objects, "TRIGGER_OBJECT", "Trigger object (not a player tap)",
                "NONE", false, 1594);

        add(objects, "GRAVITY_NORMAL", "Normal gravity portal", "GRAVITY_DOWN", true, 10);
        add(objects, "GRAVITY_FLIP", "Reverse gravity portal", "GRAVITY_UP", true, 11);
        add(objects, "CUBE_PORTAL", "Cube portal", "MODE_CUBE", true, 12);
        add(objects, "SHIP_PORTAL", "Ship portal", "MODE_SHIP", true, 13);
        add(objects, "BALL_PORTAL", "Ball portal", "MODE_BALL", true, 47);
        add(objects, "SIZE_NORMAL_PORTAL", "Normal-size portal", "SIZE_NORMAL", true, 99);
        add(objects, "MINI_PORTAL", "Mini portal", "SIZE_MINI", true, 101);
        add(objects, "UFO_PORTAL", "UFO portal", "MODE_UFO", true, 111);
        add(objects, "WAVE_PORTAL", "Wave portal", "MODE_WAVE", true, 660);

        // Identified as portals by the object table, but subtype is not verified.
        add(objects, "OTHER_PORTAL", "Portal (mode not identified)", "MODE_CHANGE", true,
                45, 46, 286, 287, 745, 1331, 1933, 2064, 2902, 2926);

        add(objects, "SPEED_SLOW", "Slow speed portal", "SPEED_SLOW", true, 200);
        add(objects, "SPEED_NORMAL", "Normal speed portal", "SPEED_NORMAL", true, 201);
        add(objects, "SPEED_FAST", "Fast speed portal", "SPEED_FAST", true, 202);
        add(objects, "SPEED_VERY_FAST", "Very fast speed portal", "SPEED_VERY_FAST", true, 203);

        add(objects, "COIN", "Secret coin", "OPTIONAL_COLLECTIBLE", false, 142, 1329);

        // These ground/pit sprites are not spike-shaped jump cues.
        add(objects, "PIT_MARKER", "Pit/ground marker (not a spike cue)", "NONE", false,
                9, 61, 719, 721, 768, 990, 992,
                1711, 1712, 1713, 1714, 1715, 1716, 1717, 1718,
                1719, 1720, 1721, 1722, 1723, 1724, 1725, 1726,
                1728, 1729, 1730, 1731, 1732, 1733);

        add(objects, "SOLID", "Solid platform/block", "NONE", false,
                1, 2, 3, 4, 6, 7, 40, 62, 63, 64, 65, 66, 68, 69, 70,
                72, 73, 75, 80, 83, 91, 92, 93, 94, 95, 96,
                116, 117, 118, 119, 120, 121, 122,
                160, 161, 162, 163, 164, 165, 166, 167, 168, 169,
                170, 171, 172, 173, 174, 175, 176,
                192, 193, 194, 195, 196, 197, 245, 246);

        // Known decorative item. Not a solid or hazard.
        add(objects, "DECORATION", "Decoration (not an obstacle)", "NONE", false, 5);

        OBJECTS = Collections.unmodifiableMap(objects);
    }

    private static void add(Map<Integer, Classification> target,
                            String category, String label, String action,
                            boolean guideRelevant, int... ids) {
        Classification value = new Classification(category, label, action, guideRelevant);
        for (int id : ids) target.put(id, value);
    }

    public static Classification classify(int objectId) {
        Classification result = OBJECTS.get(objectId);
        if (result != null) return result;
        return new Classification("UNKNOWN", "Unclassified object #" + objectId,
                "NONE", false);
    }

    public static boolean isKnown(int objectId) {
        return OBJECTS.containsKey(objectId);
    }

    public static int knownObjectCount() {
        return OBJECTS.size();
    }
}
