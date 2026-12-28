package com.limelight.computers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.net.InetAddress;
import java.net.ServerSocket;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class LocalNetworksTest {
    private static InetAddress ip(String address) throws Exception {
        return InetAddress.getByName(address);
    }

    @Test
    public void comparesNetworks() throws Exception {
        assertTrue(LocalNetworks.sameNetwork(ip("192.168.43.1"), ip("192.168.43.200"), 24));
        assertFalse(LocalNetworks.sameNetwork(ip("192.168.43.1"), ip("192.168.44.1"), 24));
        assertTrue(LocalNetworks.sameNetwork(ip("10.200.3.4"), ip("10.200.255.4"), 16));
        assertTrue(LocalNetworks.sameNetwork(ip("192.168.1.130"), ip("192.168.1.140"), 25));
        assertFalse(LocalNetworks.sameNetwork(ip("192.168.1.130"), ip("192.168.1.20"), 25));
        assertFalse(LocalNetworks.sameNetwork(ip("192.168.1.1"), ip("8.8.8.8"), 0));
    }

    @Test
    public void listsNeighbours() throws Exception {
        List<InetAddress> hotspot = LocalNetworks.neighbours(ip("192.168.43.1"), 24);
        assertEquals(253, hotspot.size());
        assertEquals(ip("192.168.43.2"), hotspot.get(0));
        assertEquals(ip("192.168.43.254"), hotspot.get(252));

        // Not 65534 addresses
        List<InetAddress> large = LocalNetworks.neighbours(ip("10.1.200.9"), 16);
        assertEquals(253, large.size());
        assertEquals(ip("10.1.200.1"), large.get(0));

        assertEquals(Collections.singletonList(ip("172.20.10.2")), LocalNetworks.neighbours(ip("172.20.10.1"), 30));
        assertTrue(LocalNetworks.neighbours(ip("10.0.0.1"), 32).isEmpty());
    }

    @Test
    public void skipsMobileData() {
        assertFalse(LocalNetworks.isLocal("rmnet_data0"));
        assertFalse(LocalNetworks.isLocal("ccmni1"));
        assertFalse(LocalNetworks.isLocal("tun0"));
        assertTrue(LocalNetworks.isLocal("wlan0"));
        assertTrue(LocalNetworks.isLocal("wlan2"));
        assertTrue(LocalNetworks.isLocal("ap0"));
        assertTrue(LocalNetworks.isLocal("swlan0"));
        assertTrue(LocalNetworks.isLocal("rndis0"));
    }

    @Test
    public void findsOnlyListeningHosts() throws Exception {
        try (ServerSocket server = new ServerSocket(0, 5, ip("127.0.0.2"))) {
            List<InetAddress> found = LocalNetworks.probe(Arrays.asList(ip("127.0.0.1"), ip("127.0.0.2"), ip("127.0.0.3")), server.getLocalPort(), 1000);
            assertEquals(Collections.singletonList(ip("127.0.0.2")), found);
        }
    }
}
