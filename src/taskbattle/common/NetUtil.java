package taskbattle.common;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Helpers to find this laptop's LAN IP address (what the other laptops must connect to). */
public final class NetUtil {

    private static final String[] VIRTUAL_HINTS = {
        "virtual", "vmware", "vbox", "vethernet", "hyper-v", "docker", "wsl", "loopback", "tap", "tun", "vpn"
    };

    private NetUtil() {
    }

    /** All IPv4 addresses of active interfaces, as "ip (interface name)". */
    public static List<String> describeLanAddresses() {
        List<String> result = new ArrayList<>();
        for (NetworkInterface ni : interfaces()) {
            for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                if (a instanceof Inet4Address && !a.isLoopbackAddress()) {
                    result.add(a.getHostAddress() + "  (" + ni.getDisplayName() + ")");
                }
            }
        }
        return result;
    }

    /** Best guess of the real Wi-Fi/Ethernet IPv4 address; skips virtual adapters. */
    public static String bestLanAddress() {
        String fallback = null;
        for (NetworkInterface ni : interfaces()) {
            String name = (ni.getDisplayName() + " " + ni.getName()).toLowerCase();
            boolean virtual = false;
            for (String hint : VIRTUAL_HINTS) {
                if (name.contains(hint)) {
                    virtual = true;
                    break;
                }
            }
            for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                if (!(a instanceof Inet4Address) || a.isLoopbackAddress()) {
                    continue;
                }
                if (!virtual && a.isSiteLocalAddress()) {
                    return a.getHostAddress();
                }
                if (fallback == null) {
                    fallback = a.getHostAddress();
                }
            }
        }
        return fallback != null ? fallback : "127.0.0.1";
    }

    private static List<NetworkInterface> interfaces() {
        List<NetworkInterface> list = new ArrayList<>();
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                try {
                    if (ni.isUp() && !ni.isLoopback()) {
                        list.add(ni);
                    }
                } catch (SocketException ignored) {
                    // skip this interface
                }
            }
        } catch (SocketException e) {
            Log.warn("Could not list network interfaces: " + e.getMessage());
        }
        return list;
    }
}
