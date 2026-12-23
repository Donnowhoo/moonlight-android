# Automatic WAN address refresh

Open the PC list on the same home Wi-Fi or Ethernet subnet after pairing. A PC that responds over authenticated HTTPS can have its public IPv4 learned via Moonlight STUN. The PC is displayed before lookup. The worker checks that the link has not changed and rejects VPN, cellular, special-use and off-subnet results. A failed lookup leaves the last working address intact. Pollers wait five minutes after success or one minute after failure. A change of Android's active network resets both timers and the cached MagicDNS peer. Replies that cross a network change are discarded, so switching Wi-Fi or disabling a VPN does not keep the previous network's retry delay. No process-wide network binding or separate background service is required.

A manual DDNS name stays in the database. The client learns its public IPv4 from the authenticated HTTPS connection. A host-supplied address takes priority.

If all saved addresses fail, a connected Tailscale VPN with MagicDNS can recover a paired PC using its machine name. The VPN address is used only for that connection. The client checks UUID and paired HTTPS and does not turn on the VPN itself. An active stream cannot migrate across network changes. If there is no reachable fallback, reopen the PC list on the home network.
