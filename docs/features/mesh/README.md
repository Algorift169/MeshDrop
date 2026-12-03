# Mesh Screen

## Discovery behavior

The Mesh destination uses Nearby Connections to advertise and continuously discover direct peers. Failed starts retry with bounded backoff. A foreground service keeps scanning in the background and shows an ongoing notification. `RefreshRadar` shows usernames for directly discovered endpoints in a tree. Its refresh button restarts discovery.

Settings control scanning and advertising independently. Force Scan controls automatic discovery; with it off, scanning starts only from Refresh. Auto Advertise and Device Visibility must both be on for this device to advertise. These controls do not disable the system Bluetooth adapter.

Discovered peers remain unconnected until a user taps a username and both users accept the Nearby authentication token. Peer names in the tree are not physical distance or GPS measurements.

## Mesh Range Unit (MRU)

MRU is an estimated proximity ratio derived from filtered RSSI, not a physical
distance in meters. One MRU corresponds to the calibrated RSSI measured at one
meter. The estimator uses:

`MRU = 10^((R_1m - RSSI_f) / (10n))`

where `R_1m` is the calibrated one-meter RSSI, `RSSI_f` is filtered RSSI, and
`n` is the environmental path-loss exponent. `MruEstimator` smooths incoming
RSSI samples before calculating MRU. Reference RSSI and `n` are editable in
Settings under Proximity; first-run values (`-59 dBm`, `n = 2`) are starting
assumptions and should be calibrated for the receiving device and environment.

Nearby Connections does not expose RSSI, so MeshDrop uses a companion,
non-connectable BLE service-data beacon. Each discovery session generates a
random token and includes it in both the beacon and the Nearby endpoint name,
allowing RSSI to be associated with the exact peer without matching by device
name or transmitting a stable peer identifier. BLE scanning follows the
discovery scan windows. The radar shows a rounded estimated MRU for peers
running this beacon protocol; legacy peers and relayed peers have no local RSSI
sample and are marked as not measurable.

## Peer categories

- Discovered peers: endpoints found directly through Nearby.
- Connected peers: direct peers accepted by both users for chat.
- Relayed peers: topology may be displayed when learned from an approved direct peer; text messages are never forwarded through relays.

## Implementation

- Screen: `app/src/main/java/com/meshdrop/ui/fragment/MeshFragment.java`
- Peer tree and refresh control: `app/src/main/java/com/meshdrop/ui/RefreshRadar.java`
- Lifecycle and prerequisites: `app/src/main/java/com/meshdrop/ui/activity/MainActivity.java`
- Nearby, connection, and endpoint registry: `app/src/main/java/com/meshdrop/discovery/NearbyDiscoveryManager.java`
- Background lifecycle: `app/src/main/java/com/meshdrop/discovery/DiscoveryForegroundService.java`
- Layout: `app/src/main/res/layout/fragment_mesh.xml`
- Detailed guide: [discovery.md](discovery.md)
- Settings behavior: [../settings/README.md](../settings/README.md)
