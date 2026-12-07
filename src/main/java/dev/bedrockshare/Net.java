package dev.bedrockshare;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Finds the address a console on the same network can actually reach. */
public final class Net {
    private Net() {
    }

    /**
     * Best guess at this machine's LAN IPv4. Prefers 192.168.x.x, then 10.x.x.x, and avoids
     * docker/VM bridges where possible - loopback is useless to any other device.
     */
    public static String localIpv4() {
        List<String> candidates = new ArrayList<>();
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback() || ni.isVirtual()) {
                    continue;
                }
                for (InterfaceAddress ia : ni.getInterfaceAddresses()) {
                    InetAddress addr = ia.getAddress();
                    if (addr instanceof Inet4Address && addr.isSiteLocalAddress()) {
                        candidates.add(addr.getHostAddress());
                    }
                }
            }
        } catch (Exception ignored) {
            // fall through to loopback
        }
        for (String c : candidates) {
            if (c.startsWith("192.168.")) {
                return c;
            }
        }
        for (String c : candidates) {
            if (c.startsWith("10.")) {
                return c;
            }
        }
        return candidates.isEmpty() ? "127.0.0.1" : candidates.get(0);
    }
}
