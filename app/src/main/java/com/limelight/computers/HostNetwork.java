package com.limelight.computers;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkInfo;
import android.os.Build;
import android.os.SystemClock;

import com.limelight.nvstream.NvConnection;
import com.limelight.nvstream.http.ComputerDetails;

import java.io.IOException;
import java.net.InetAddress;

/** Owned by one PC-list worker. No process-wide routing changes or background timers. */
final class HostNetwork {
    private final ConnectivityManager manager;
    private final AddressRefresh refresh = new AddressRefresh();
    private String tailAddress;

    HostNetwork(Context context) {
        manager = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
    }

    void beginPoll() {
        if (refresh.beginPoll(snapshot())) tailAddress = null;
    }

    boolean currentPoll() {
        return !Thread.currentThread().isInterrupted() && refresh.sameNetwork(snapshot());
    }

    private Network snapshot() {
        try {
            return activeNetwork();
        } catch (RuntimeException ignored) {
            // Network information may disappear during a handover.
            return null;
        }
    }

    @SuppressWarnings("deprecation")
    private Network activeNetwork() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) return manager.getActiveNetwork();
        NetworkInfo active = manager.getActiveNetworkInfo();
        if (active == null || !active.isConnected()) return null;
        for (Network network : manager.getAllNetworks()) {
            NetworkInfo info = manager.getNetworkInfo(network);
            if (info != null && info.isConnected() && info.getType() == active.getType()) return network;
        }
        return null;
    }

    private Network directLan(String peer) {
        Network network = activeNetwork();
        if (network == null) return null;
        NetworkCapabilities caps = manager.getNetworkCapabilities(network);
        if (caps == null || caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN) ||
                !(caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))) return null;
        LinkProperties link = manager.getLinkProperties(network);
        if (link != null) {
            for (LinkAddress a : link.getLinkAddresses()) {
                if (AddressRefresh.onLink(peer, a.getAddress().getHostAddress(), a.getPrefixLength())) {
                    return network;
                }
            }
        }
        return null;
    }

    String discover(String peer) {
        long now = SystemClock.elapsedRealtime();
        if (!refresh.due(now) || !AddressRefresh.isLan(peer)) return null;
        try {
            Network before = directLan(peer);
            if (before != null && refresh.sameNetwork(before)) {
                String ip = NvConnection.findExternalAddressForMdns("stun.moonlight-stream.org", 3478);
                return refresh.finish(now, !Thread.currentThread().isInterrupted() &&
                        before.equals(directLan(peer)), ip);
            }
        } catch (RuntimeException ignored) {
            // Network capabilities can disappear during a handover.
        }
        return refresh.finish(now, false, null);
    }

    // Only ask a Tailscale-like VPN's resolver. Never use a public DNS answer for this fallback.
    private Network tailnet() {
        Network network = activeNetwork();
        if (network == null) return null;
        NetworkCapabilities caps = manager.getNetworkCapabilities(network);
        if (caps == null || !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return null;
        LinkProperties link = manager.getLinkProperties(network);
        if (link == null) return null;
        for (LinkAddress a : link.getLinkAddresses()) {
            if (AddressRefresh.tailIp(a.getAddress().getHostAddress())) return network;
        }
        return null;
    }

    ComputerDetails.AddressTuple fallback(ComputerDetails pc) {
        long now = SystemClock.elapsedRealtime();
        if (pc.serverCert == null || !refresh.recoveryDue(now) || !AddressRefresh.machineName(pc.name)) {
            return null;
        }
        try {
            Network network = tailnet();
            if (network == null || !refresh.sameNetwork(network)) return null;
            refresh.recoveryAttempt(now);
            if (tailAddress == null) {
                for (InetAddress a : network.getAllByName(pc.name)) {
                    if (AddressRefresh.tailIp(a.getHostAddress())) {
                        tailAddress = a.getHostAddress();
                        break;
                    }
                }
            }
            if (tailAddress != null && network.equals(tailnet())) {
                int port = pc.localAddress != null ? pc.localAddress.port : pc.guessExternalPort();
                return new ComputerDetails.AddressTuple(tailAddress, port);
            }
        } catch (IOException | RuntimeException ignored) {
            // MagicDNS unavailable. Preserve the other addresses.
        }
        return null;
    }

    void recoveryResult(boolean success) {
        if (success) refresh.recoverySucceeded();
        else tailAddress = null;
    }
}
