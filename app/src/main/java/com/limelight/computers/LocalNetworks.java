package com.limelight.computers;

import com.limelight.LimeLog;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.SocketChannel;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The networks this device is directly part of, including the hotspot it provides itself. Android's own network
 * list leaves the hotspot out.
 */
public class LocalNetworks {
    // A PC on the same network answers within a few milliseconds, but a sleeping Wi-Fi adapter takes longer
    private static final int CONNECT_TIMEOUT_MS = 800;

    // Mobile data and VPNs. The addresses there belong to other people or to nobody.
    private static final String[] NOT_LOCAL = {"rmnet", "ccmni", "pdp", "wwan", "seth", "clat", "v4-", "tun", "ppp", "wg", "ipsec", "dummy"};

    public static boolean isOnLink(InetAddress address) {
        if (!(address instanceof Inet4Address)) {
            return false;
        }
        for (InterfaceAddress local : localAddresses()) {
            if (sameNetwork(local.getAddress(), address, local.getNetworkPrefixLength())) {
                return true;
            }
        }
        return false;
    }

    /** Every local address that accepts connections on this port */
    static List<InetAddress> findHosts(int port, Collection<String> exclude) {
        Set<InetAddress> candidates = new LinkedHashSet<>();
        Set<InetAddress> own = new LinkedHashSet<>();
        for (InterfaceAddress local : localAddresses()) {
            own.add(local.getAddress());
            candidates.addAll(neighbours(local.getAddress(), local.getNetworkPrefixLength()));
        }
        candidates.removeAll(own);

        List<InetAddress> targets = new ArrayList<>();
        for (InetAddress candidate : candidates) {
            if (!exclude.contains(candidate.getHostAddress())) {
                targets.add(candidate);
            }
        }
        return probe(targets, port, CONNECT_TIMEOUT_MS);
    }

    private static List<InterfaceAddress> localAddresses() {
        List<InterfaceAddress> addresses = new ArrayList<>();
        try {
            for (NetworkInterface network : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!network.isUp() || network.isLoopback() || !isLocal(network.getName())) {
                    continue;
                }
                for (InterfaceAddress address : network.getInterfaceAddresses()) {
                    if (address.getAddress() instanceof Inet4Address && address.getAddress().isSiteLocalAddress()) {
                        addresses.add(address);
                    }
                }
            }
        } catch (SocketException | RuntimeException e) {
            // Some broken Android devices throw a NullPointerException from getNetworkInterfaces()
            LimeLog.warning("Can't list the local networks: " + e);
        }
        return addresses;
    }

    static boolean isLocal(String interfaceName) {
        for (String prefix : NOT_LOCAL) {
            if (interfaceName.startsWith(prefix)) {
                return false;
            }
        }
        return true;
    }

    static boolean sameNetwork(InetAddress a, InetAddress b, int prefixLength) {
        if (prefixLength <= 0 || prefixLength > 32) {
            return false;
        }
        return ((toInt(a) ^ toInt(b)) >>> (32 - prefixLength)) == 0;
    }

    /** The other addresses of the network. Of large networks only the 254 around this one. */
    static List<InetAddress> neighbours(InetAddress address, int prefixLength) {
        List<InetAddress> result = new ArrayList<>();
        if (prefixLength <= 0 || prefixLength > 30) {
            return result;
        }
        final int size = 1 << (32 - Math.max(prefixLength, 24));
        final int own = toInt(address);
        final int first = own & -size;
        for (int i = 1; i < size - 1; i++) {
            final int value = first + i;
            if (value != own) {
                try {
                    result.add(InetAddress.getByAddress(new byte[] {(byte) (value >>> 24), (byte) (value >>> 16), (byte) (value >>> 8), (byte) value}));
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            }
        }
        return result;
    }

    private static int toInt(InetAddress address) {
        int value = 0;
        for (byte part : address.getAddress()) {
            value = value << 8 | part & 0xff;
        }
        return value;
    }

    /** Tries all addresses at the same time */
    static List<InetAddress> probe(List<InetAddress> addresses, int port, int timeoutMs) {
        List<InetAddress> found = new ArrayList<>();
        List<SocketChannel> channels = new ArrayList<>();
        try (Selector selector = Selector.open()) {
            for (InetAddress address : addresses) {
                try {
                    SocketChannel channel = SocketChannel.open();
                    channels.add(channel);
                    channel.configureBlocking(false);
                    if (channel.connect(new InetSocketAddress(address, port))) {
                        found.add(address);
                    } else {
                        channel.register(selector, SelectionKey.OP_CONNECT, address);
                    }
                } catch (IOException | RuntimeException e) {
                    // No route to this address, or too many open files
                }
            }

            final long deadline = System.nanoTime() + timeoutMs * 1000000L;
            while (!Thread.currentThread().isInterrupted()) {
                final long remainingMs = (deadline - System.nanoTime()) / 1000000L;
                if (remainingMs <= 0 || selector.keys().isEmpty()) {
                    break;
                }
                selector.select(remainingMs);
                for (Iterator<SelectionKey> i = selector.selectedKeys().iterator(); i.hasNext(); ) {
                    SelectionKey key = i.next();
                    i.remove();
                    try {
                        if (((SocketChannel) key.channel()).finishConnect()) {
                            found.add((InetAddress) key.attachment());
                        }
                    } catch (IOException e) {
                        // Nothing listens there
                    }
                    key.cancel();
                }
            }
        } catch (IOException e) {
            LimeLog.warning("Local network scan failed: " + e);
        } finally {
            for (SocketChannel channel : channels) {
                try {
                    channel.close();
                } catch (IOException ignored) {}
            }
        }
        return found;
    }
}
