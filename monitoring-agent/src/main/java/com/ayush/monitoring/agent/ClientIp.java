package com.ayush.monitoring.agent;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Works out which address a request really came from.
 *
 * <p>Behind a proxy, that's in the X-Forwarded-For header. Anyone can send that header too, so it's
 * only used when the request comes from a private address or a proxy the client has listed.
 */
final class ClientIp {

    static final String UNKNOWN = "(unknown)";

    private static final Pattern IPV4 = Pattern.compile("\\d{1,3}(\\.\\d{1,3}){3}");
    private static final Pattern IPV6 = Pattern.compile("[0-9a-fA-F:.]*:[0-9a-fA-F:.]*");
    private static final Pattern IPV4_WITH_PORT = Pattern.compile("(\\d{1,3}(?:\\.\\d{1,3}){3}):\\d+");
    private static final int MAX_FORWARDED = 20;

    private final List<Network> trustedProxies = new ArrayList<>();
    private final boolean shortened;

    /**
     * @param trustedProxies public proxies, such as "203.0.113.7;198.51.100.0/24". Private addresses are always trusted
     * @param shortened      whether to drop the last part of each address
     */
    ClientIp(String trustedProxies, boolean shortened) {
        this.shortened = shortened;
        for (String proxy : (trustedProxies == null ? "" : trustedProxies).split(";")) {
            if (!proxy.isBlank()) {
                this.trustedProxies.add(Network.parse(proxy.strip()));
            }
        }
    }

    String find(String remoteAddress, Enumeration<String> forwardedFor) {
        InetAddress address = parse(remoteAddress);
        if (address == null) {
            return UNKNOWN;
        }
        if (forwardedFor != null && forwardedFor.hasMoreElements() && isTrusted(address)) {
            // Each proxy adds the address it got the request from at the end, so the first untrusted
            // one from the right is the client. Anything before it could be made up.
            List<String> chain = new ArrayList<>();
            while (forwardedFor.hasMoreElements()) {
                chain.addAll(Arrays.asList(forwardedFor.nextElement().split(",")));
            }
            for (int i = chain.size() - 1; i >= Math.max(0, chain.size() - MAX_FORWARDED); i--) {
                InetAddress previous = parse(chain.get(i));
                if (previous == null) {
                    break;
                }
                address = previous;
                if (!isTrusted(address)) {
                    break;
                }
            }
        }
        return format(address);
    }

    private boolean isTrusted(InetAddress address) {
        return isPrivate(address) || trustedProxies.stream().anyMatch(network -> network.contains(address));
    }

    private static boolean isPrivate(InetAddress address) {
        byte[] b = address.getAddress();
        return address.isLoopbackAddress() || address.isSiteLocalAddress() || address.isLinkLocalAddress()
                || b.length == 16 && (b[0] & 0xfe) == 0xfc // fc00::/7
                || b.length == 4 && (b[0] & 0xff) == 100 && (b[1] & 0xc0) == 64; // 100.64.0.0/10
    }

    private String format(InetAddress address) {
        if (!shortened) {
            return text(address);
        }
        byte[] b = address.getAddress();
        Arrays.fill(b, b.length == 4 ? 3 : 6, b.length, (byte) 0);
        try {
            return text(InetAddress.getByAddress(b));
        } catch (UnknownHostException e) {
            return UNKNOWN;
        }
    }

    /** With the usual "::" in place of a run of zeros. */
    private static String text(InetAddress address) {
        return address.getHostAddress().replaceFirst("(^|:)0(:0)+(:|$)", "::");
    }

    /** Null if the text isn't an address. Never looks up a host name. */
    private static InetAddress parse(String text) {
        if (text == null) {
            return null;
        }
        String address = text.strip();
        if (address.startsWith("[")) {
            address = address.substring(1, Math.max(1, address.indexOf(']'))); // [2001:db8::1]:443
        }
        int zone = address.indexOf('%');
        if (zone >= 0) {
            address = address.substring(0, zone);
        }
        var withPort = IPV4_WITH_PORT.matcher(address);
        if (withPort.matches()) {
            address = withPort.group(1);
        }
        if (!IPV4.matcher(address).matches() && !IPV6.matcher(address).matches()) {
            return null;
        }
        try {
            return InetAddress.getByName(address);
        } catch (UnknownHostException e) {
            return null;
        }
    }

    private record Network(byte[] address, int prefix) {

        static Network parse(String text) {
            String[] parts = text.split("/", 2);
            InetAddress address = ClientIp.parse(parts[0]);
            if (address == null) {
                throw new IllegalArgumentException("invalid trusted-proxies entry '" + text + "'");
            }
            int bits = address.getAddress().length * 8;
            int prefix = parts.length == 1 ? bits : Integer.parseInt(parts[1]);
            if (prefix < 0 || prefix > bits) {
                throw new IllegalArgumentException("invalid trusted-proxies entry '" + text + "'");
            }
            return new Network(address.getAddress(), prefix);
        }

        boolean contains(InetAddress other) {
            byte[] b = other.getAddress();
            if (b.length != address.length) {
                return false;
            }
            for (int bit = 0; bit < prefix; bit++) {
                int mask = 0x80 >> (bit % 8);
                if ((b[bit / 8] & mask) != (address[bit / 8] & mask)) {
                    return false;
                }
            }
            return true;
        }
    }
}
