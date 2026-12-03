package com.meshdrop.discovery;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class MruBeaconManagerTest {
    @Test
    public void sessionTokensAreRandomAndFixedWidth() {
        String first = MruBeaconManager.createSessionToken();
        String second = MruBeaconManager.createSessionToken();

        assertEquals(12, first.length());
        assertNotEquals(first, second);
    }

    @Test
    public void nearbyNameCarriesTokenAndKeepsDisplayName() {
        String token = MruBeaconManager.createSessionToken();
        String endpointName = MruBeaconManager.createNearbyEndpointName("Pixel Phone", token);

        assertEquals(token, MruBeaconManager.getSessionToken(endpointName));
        assertEquals("Pixel Phone", MruBeaconManager.getDisplayName(endpointName));
    }

    @Test
    public void nearbyNameTruncationRespectsByteLimitAndCodePoints() {
        String token = MruBeaconManager.createSessionToken();
        String threeEmojis = "\uD83D\uDCF1\uD83D\uDCF1\uD83D\uDCF1";
        String endpointName = MruBeaconManager.createNearbyEndpointName(
            threeEmojis + "\uD83D\uDCF1", token);

        assertTrue(endpointName.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 32);
        assertEquals(threeEmojis, MruBeaconManager.getDisplayName(endpointName));
    }

    @Test
    public void legacyEndpointNamesRemainUnchanged() {
        assertNull(MruBeaconManager.getSessionToken("Older MeshDrop peer"));
        assertEquals("Older MeshDrop peer",
                MruBeaconManager.getDisplayName("Older MeshDrop peer"));
    }
}