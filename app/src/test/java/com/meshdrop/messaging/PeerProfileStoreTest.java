package com.meshdrop.messaging;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import android.content.Context;

import com.meshdrop.data.model.PeerProfile;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class PeerProfileStoreTest {
    @Test
    public void storesAndSeparatesPeerProfilesByStableUserId() {
        Context context = RuntimeEnvironment.getApplication();

        PeerProfileStore.save(context, "peer-a", "Alex", "Nearby developer", "12345");
        PeerProfileStore.save(context, "peer-b", "Alex", "Another Alex", null);

        PeerProfile first = PeerProfileStore.get(context, "peer-a");
        PeerProfile second = PeerProfileStore.get(context, "peer-b");

        assertEquals("Alex", first.username);
        assertEquals("Nearby developer", first.bio);
        assertEquals("12345", first.phoneNumber);
        assertEquals("Another Alex", second.bio);
        assertNull(second.phoneNumber);
        assertNull(PeerProfileStore.get(context, "peer-c"));
    }
}
