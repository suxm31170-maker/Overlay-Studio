package com.example.overlaystudio;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class GeometryDashObjectCatalogTest {
    @Test
    public void classifiesSpikesAndSawHazards() {
        assertEquals("SPIKE", GeometryDashObjectCatalog.classify(8).category);
        assertEquals("SPIKE", GeometryDashObjectCatalog.classify(103).category);
        assertEquals("SAW", GeometryDashObjectCatalog.classify(88).category);
        assertEquals("SAW", GeometryDashObjectCatalog.classify(186).category);
    }

    @Test
    public void distinguishesJumpOrbsFromAutomaticPads() {
        assertEquals("TAP_WHEN_ALIGNED",
                GeometryDashObjectCatalog.classify(36).guideAction);
        assertEquals("TAP_WHEN_ALIGNED",
                GeometryDashObjectCatalog.classify(141).guideAction);
        assertEquals("AUTO_LAUNCH",
                GeometryDashObjectCatalog.classify(35).guideAction);
        assertEquals("AUTO_LAUNCH",
                GeometryDashObjectCatalog.classify(140).guideAction);
    }

    @Test
    public void classifiesNewerKnownSpikeAndOrbVariants() {
        assertEquals("SPIKE", GeometryDashObjectCatalog.classify(397).category);
        assertEquals("SPIKE", GeometryDashObjectCatalog.classify(421).category);
        assertEquals("SPIKE", GeometryDashObjectCatalog.classify(459).category);
        assertEquals("TAP_WHEN_ALIGNED",
                GeometryDashObjectCatalog.classify(1022).guideAction);
        assertEquals("TAP_WHEN_ALIGNED",
                GeometryDashObjectCatalog.classify(1330).guideAction);
        assertEquals("TAP_WHEN_ALIGNED",
                GeometryDashObjectCatalog.classify(1704).guideAction);
        assertEquals("TAP_WHEN_ALIGNED",
                GeometryDashObjectCatalog.classify(1751).guideAction);
        assertEquals("NONE", GeometryDashObjectCatalog.classify(1594).guideAction);
        assertFalse(GeometryDashObjectCatalog.classify(1594).guideRelevant);
    }

    @Test
    public void doesNotTreatPitMarkerOrDecorationAsSpike() {
        assertEquals("PIT_MARKER", GeometryDashObjectCatalog.classify(9).category);
        assertFalse(GeometryDashObjectCatalog.classify(9).guideRelevant);
        assertEquals("DECORATION", GeometryDashObjectCatalog.classify(5).category);
        assertFalse(GeometryDashObjectCatalog.classify(5).guideRelevant);
    }

    @Test
    public void recognizesMainModePortals() {
        assertEquals("MODE_SHIP", GeometryDashObjectCatalog.classify(13).guideAction);
        assertEquals("MODE_WAVE", GeometryDashObjectCatalog.classify(660).guideAction);
        assertEquals("GRAVITY_UP", GeometryDashObjectCatalog.classify(11).guideAction);
    }

    @Test
    public void unknownObjectsStayUnclassified() {
        assertEquals("UNKNOWN", GeometryDashObjectCatalog.classify(999999).category);
        assertFalse(GeometryDashObjectCatalog.isKnown(999999));
        assertTrue(GeometryDashObjectCatalog.knownObjectCount() >= 50);
    }

    @Test
    public void blackHazardVariantsKeepTheirIntendedClassification() {
        for (int id : new int[]{1716, 1717, 1718, 1725, 1726}) {
            assertEquals("SPIKE", GeometryDashObjectCatalog.classify(id).category);
            assertTrue(GeometryDashObjectCatalog.classify(id).guideRelevant);
        }
        for (int id : new int[]{1728, 1729}) {
            assertEquals("SAW", GeometryDashObjectCatalog.classify(id).category);
            assertTrue(GeometryDashObjectCatalog.classify(id).guideRelevant);
        }
    }
}
