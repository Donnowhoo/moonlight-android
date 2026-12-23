package com.limelight.computers;

import org.junit.Test;
import static org.junit.Assert.*;

public class AddressRefreshTest {
    @Test public void rejectsNonPublicAnswers() {
        for (String ip : new String[]{null, "", "10.0.0.1", "127.0.0.1", "172.16.0.2", "192.168.1.1",
                "100.100.100.100", "100.127.255.254", "169.254.2.3", "255.255.255.255", "224.0.0.1",
                "1.2.3.256", "08.0.1.2", "198.18.0.1", "192.0.2.1", "203.0.113.1", "::1", "host", "8.8.8.8."}) {
            assertFalse(ip, AddressRefresh.isPublic(ip));
        }
        assertTrue(AddressRefresh.isPublic("8.8.8.8"));
        assertTrue(AddressRefresh.isPublic("1.1.1.1"));
    }

    @Test public void requiresDirectPrivateSubnet() {
        assertTrue(AddressRefresh.isLan("10.0.0.9"));
        assertFalse(AddressRefresh.isLan("100.80.0.3"));
        assertFalse(AddressRefresh.isLan("office.example.org"));
        assertTrue(AddressRefresh.onLink("192.168.4.20", "192.168.4.99", 24));
        assertTrue(AddressRefresh.onLink("10.1.1.9", "10.1.4.8", 16));
        assertFalse(AddressRefresh.onLink("10.1.1.9", "10.1.4.8", 24));
        assertFalse(AddressRefresh.onLink("100.90.1.3", "100.90.1.4", 24));
        assertFalse(AddressRefresh.onLink("10.1.1.9", "10.1.4.8", 0));
        assertFalse(AddressRefresh.onLink("192.168.4.20", "192.168.4.20", 24));
        assertFalse(AddressRefresh.onLink("8.8.8.8", "8.8.8.9", 24));
        assertFalse(AddressRefresh.onLink("example.com", "192.168.4.20", 24));
    }

    @Test public void keepHostnameDistinctFromAddresses() {
        assertTrue(AddressRefresh.isDnsName("office.example.org"));
        assertFalse(AddressRefresh.isDnsName("192.168.2.4"));
        assertFalse(AddressRefresh.isDnsName("::1"));
        assertFalse(AddressRefresh.isDnsName("::ffff:10.0.0.1"));
        assertFalse(AddressRefresh.isDnsName(null));
    }

    @Test public void sameNetworkRetainsLookupAndFallbackDelays() {
        AddressRefresh policy = new AddressRefresh();
        assertTrue(policy.beginPoll("home"));
        policy.finish(0, true, "8.8.8.8");
        policy.recoveryAttempt(0);
        // Android may provide a new Network instance for the same handle.
        assertFalse(policy.beginPoll(new String("home")));
        assertFalse(policy.due(1500));
        assertFalse(policy.recoveryDue(1500));
        assertTrue(policy.recoveryDue(15000));
        assertTrue(policy.due(300000));
    }

    @Test public void newWifiWithSameSubnetStartsImmediately() {
        AddressRefresh policy = new AddressRefresh();
        policy.beginPoll("wifi-1");
        assertEquals("8.8.8.8", policy.finish(0, true, "8.8.8.8"));
        assertTrue(policy.beginPoll("wifi-2"));
        assertTrue(policy.due(1500));
        assertEquals("1.1.1.1", policy.finish(1500, true, "1.1.1.1"));
        assertFalse(policy.due(3000));
    }

    @Test public void retryImmediatelyWhenVpnGoesAwayOrReconnects() {
        AddressRefresh policy = new AddressRefresh();
        policy.beginPoll("vpn-1");
        policy.recoveryAttempt(0);
        assertNull(policy.finish(0, false, null));
        assertFalse(policy.due(1000));
        assertTrue(policy.beginPoll("wifi"));
        assertTrue(policy.due(1000));
        assertTrue(policy.beginPoll("vpn-2"));
        assertTrue(policy.recoveryDue(2000));
        policy.recoveryAttempt(2000);
        policy.recoverySucceeded();
        assertTrue(policy.recoveryDue(3000));
    }

    @Test public void ignoreStaleWifiResponseAndResetAfterDisconnect() {
        AddressRefresh policy = new AddressRefresh();
        policy.beginPoll("wifi-1");
        assertNull(policy.finish(0, policy.sameNetwork("wifi-2"), "1.1.1.1"));
        assertFalse(policy.sameNetwork(null));
        assertTrue(policy.beginPoll(null));
        assertFalse(policy.beginPoll(null));
        assertTrue(policy.beginPoll("wifi-1"));
        assertTrue(policy.due(1000));
    }

    @Test public void rolloverFailureAndCooldown() {
        AddressRefresh r = new AddressRefresh();
        assertTrue(r.due(0));
        assertEquals("8.8.8.8", r.finish(0, true, "8.8.8.8"));
        for (int i = 1; i < 300000; i += 1500) assertFalse(r.due(i));
        assertTrue(r.due(300000));
        assertEquals("1.1.1.1", r.finish(300000, true, "1.1.1.1"));
        assertNull(r.finish(600000, false, "9.9.9.9"));
        assertFalse(r.due(659999));
        assertTrue(r.due(660000));
        assertNull(r.finish(660000, true, null));
        assertNull(r.finish(720000, true, "10.1.0.1"));
    }

    @Test public void restrictsRecoveryToTailnetPeerAndSimpleHostnames() {
        assertTrue(AddressRefresh.tailIp("100.64.0.1"));
        assertTrue(AddressRefresh.tailIp("100.127.255.254"));
        assertFalse(AddressRefresh.tailIp("100.128.0.1"));
        assertFalse(AddressRefresh.tailIp("100.100.100.100"));
        assertFalse(AddressRefresh.tailIp("1.1.1.1"));
        assertTrue(AddressRefresh.machineName("office-2"));
        assertFalse(AddressRefresh.machineName("other.example.com"));
        assertFalse(AddressRefresh.machineName("-x"));
        assertFalse(AddressRefresh.machineName("123"));
        assertFalse(AddressRefresh.machineName(null));
    }
}
