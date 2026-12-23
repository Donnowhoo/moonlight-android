package com.limelight.computers;

/** Per foreground poller. Deadlines use a monotonic clock. */
final class AddressRefresh {
    private long nextLookup;
    private long nextRecovery;
    private Object network;

    // A Network identity (not a subnet string) distinguishes different Wi-Fi networks
    // even when both routers use the same private addresses.
    boolean beginPoll(Object current) {
        if (sameNetwork(current)) return false;
        network = current;
        nextLookup = 0;
        nextRecovery = 0;
        return true;
    }

    boolean sameNetwork(Object current) {
        return java.util.Objects.equals(network, current);
    }

    boolean recoveryDue(long now) {
        return now >= nextRecovery;
    }

    void recoveryAttempt(long now) {
        nextRecovery = now + 15_000;
    }

    void recoverySucceeded() {
        nextRecovery = 0;
    }

    boolean due(long now) {
        return now >= nextLookup;
    }

    String finish(long now, boolean sameLan, String result) {
        boolean accepted = sameLan && isPublic(result);
        nextLookup = now + (accepted ? 300_000 : 60_000);
        return accepted ? result : null;
    }

    // Parse only canonical dotted decimal. Never resolve hostnames during address classification.
    private static long parse(String address) {
        if (address == null || address.length() < 7 || address.length() > 15) return -1;
        long ip = 0;
        int parts = 0, octet = -1;
        for (int i = 0; i <= address.length(); i++) {
            char c = i == address.length() ? '.' : address.charAt(i);
            if (c == '.') {
                if (octet < 0 || ++parts > 4) return -1;
                ip = (ip << 8) | octet;
                octet = -1;
            } else {
                if (c < '0' || c > '9' || octet == 0) return -1;
                octet = Math.max(octet, 0) * 10 + (c - '0');
                if (octet > 255) return -1;
            }
        }
        return parts == 4 ? ip : -1;
    }

    private static boolean privateLan(long ip) {
        return ip >>> 24 == 10 || ip >>> 20 == 0xac1 || ip >>> 16 == 0xc0a8;
    }

    static boolean isLan(String peer) {
        return privateLan(parse(peer));
    }

    static boolean onLink(String peer, String local, int prefix) {
        long a = parse(peer), b = parse(local);
        return prefix > 0 && prefix < 32 && a != b && privateLan(a) && privateLan(b) &&
                (a ^ b) >>> (32 - prefix) == 0;
    }

    // Exclude CGNAT, link-local, special-purpose, benchmark and documentation networks.
    static boolean isPublic(String address) {
        long ip = parse(address);
        long first = ip >>> 24, subnet = ip >>> 8;
        return first > 0 && first < 224 && first != 127 && !privateLan(ip) &&
                ip >>> 22 != 0x191 && ip >>> 16 != 0xa9fe && ip >>> 17 != 0x6309 &&
                subnet != 0xc00000 && subnet != 0xc00002 && subnet != 0xc05863 &&
                subnet != 0xc63364 && subnet != 0xcb0071;
    }

    static boolean tailIp(String address) {
        return parse(address) >>> 22 == 0x191 && !"100.100.100.100".equals(address);
    }

    static boolean isDnsName(String name) {
        return name != null && name.indexOf('.') > 0 && name.indexOf(':') < 0 && parse(name) < 0;
    }

    static boolean machineName(String name) {
        return name != null && name.length() <= 63 && name.matches("[a-zA-Z0-9](?:[a-zA-Z0-9-]*[a-zA-Z0-9])?")
                && name.matches(".*[a-zA-Z].*");
    }
}
