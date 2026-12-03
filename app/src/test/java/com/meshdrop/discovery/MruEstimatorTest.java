package com.meshdrop.discovery;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

public class MruEstimatorTest {
    @Test
    public void referenceSignalEstimatesOneMru() {
        MruEstimator estimator = new MruEstimator(-60, 2, 1);
        estimator.addRssiSample(-60);

        assertEquals(1, estimator.getMru(), 0.000001);
    }

    @Test
    public void weakerSignalEstimatesGreaterMru() {
        MruEstimator estimator = new MruEstimator(-60, 2, 1);
        estimator.addRssiSample(-80);

        assertEquals(10, estimator.getMru(), 0.000001);
    }

    @Test
    public void filtersRssiSamplesBeforeEstimating() {
        MruEstimator estimator = new MruEstimator(-60, 2, 0.5);
        estimator.addRssiSample(-60);
        estimator.addRssiSample(-80);

        assertEquals(-70, estimator.getFilteredRssi(), 0.000001);
        assertEquals(Math.sqrt(10), estimator.getMru(), 0.000001);
    }

    @Test
    public void resetClearsFilteredSample() {
        MruEstimator estimator = new MruEstimator(-60, 2, 1);
        estimator.addRssiSample(-60);
        estimator.reset();

        assertFalse(estimator.hasSample());
        try {
            estimator.getMru();
            fail("Expected missing RSSI sample to be rejected");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("No RSSI samples"));
        }
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsNonPositivePathLossExponent() {
        new MruEstimator(-60, 0, 1);
    }
}