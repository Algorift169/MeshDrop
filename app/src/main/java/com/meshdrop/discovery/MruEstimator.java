package com.meshdrop.discovery;

public final class MruEstimator {
    private final double referenceRssiAtOneMeter;
    private final double pathLossExponent;
    private final double smoothingFactor;
    private Double filteredRssi;

    public MruEstimator(double referenceRssiAtOneMeter,
                         double pathLossExponent,
                         double smoothingFactor) {
        if (!Double.isFinite(referenceRssiAtOneMeter)) {
            throw new IllegalArgumentException("Reference RSSI must be finite");
        }
        if (!Double.isFinite(pathLossExponent) || pathLossExponent <= 0) {
            throw new IllegalArgumentException("Path-loss exponent must be finite and positive");
        }
        if (!Double.isFinite(smoothingFactor)
                || smoothingFactor <= 0 || smoothingFactor > 1) {
            throw new IllegalArgumentException("Smoothing factor must be in (0, 1]");
        }
        this.referenceRssiAtOneMeter = referenceRssiAtOneMeter;
        this.pathLossExponent = pathLossExponent;
        this.smoothingFactor = smoothingFactor;
    }

    public void addRssiSample(double rssi) {
        if (!Double.isFinite(rssi)) {
            throw new IllegalArgumentException("RSSI must be finite");
        }
        filteredRssi = filteredRssi == null
                ? rssi
                : smoothingFactor * rssi + (1 - smoothingFactor) * filteredRssi;
    }

    public boolean hasSample() {
        return filteredRssi != null;
    }

    public double getFilteredRssi() {
        if (filteredRssi == null) {
            throw new IllegalStateException("No RSSI samples have been received");
        }
        return filteredRssi;
    }

    public double getMru() {
        return Math.pow(10,
                (referenceRssiAtOneMeter - getFilteredRssi()) / (10 * pathLossExponent));
    }

    public void reset() {
        filteredRssi = null;
    }
}