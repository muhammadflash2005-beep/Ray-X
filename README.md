# NEXORA

**Version 8.14** — combines NEXORA file transfer with the PHANTOM device-control centre under the NEXORA brand.

NEXORA is a native Android connectivity app built with Kotlin and Jetpack Compose. It supports nearby Android-to-Android transfers, ZeroTier connections, QR pairing, PC browser transfers, and device-control tools.

## Current features

- **Send / Receive:** transfer files between approved devices over Local Wi-Fi or a shared ZeroTier network.
- **Pairing:** expiring one-time QR codes, manual IP entry, receiver approval, and saved peers.
- **Local discovery:** subnet scanning plus mDNS service discovery on the local network.
- **Temporary receiver hotspot:** create an Android LocalOnlyHotspot and share its Wi-Fi details through QR.
- **Transfer integrity and recovery:** SHA-256 verification, resumable partial transfers, and a foreground bulk-send queue.
- **File library:** Apps, Photos, Videos, Music, Files and Contacts.
- **Phone Replicate:** multi-category selection hub. App migration transfers APK installers only; Android does not permit copying another app's private data.
- **PC Connect:** PIN-protected local HTTP page for computer uploads and downloads.
- **History:** Room-backed sent/received records and file management.
- **Storage:** received media and documents are copied into corresponding public Android NEXORA folders on Android 10+; an app-private copy is retained for app management.
- **PHANTOM Device Control:** integrated Ghost Mode, carrier call-forwarding setup, Android call-screening role controls, system Do Not Disturb controls, SIM/mobile/Wi-Fi details and live network-speed monitoring.
- **Updates:** in-app update checker and APK installer flow.

## Connection and safety notes

- Local Wi-Fi transfers require both devices to be reachable on the same Wi-Fi or hotspot.
- ZeroTier transfers require both devices to be online, joined to the same authorized network, and able to reach each other.
- The Android-to-Android TCP transfer protocol is **not encrypted**. SHA-256 detects corruption; it does not encrypt file contents. Use trusted networks only.
- PC Connect currently uses **HTTP**, not HTTPS. Its PIN is intended for a trusted local network, not public or untrusted Wi-Fi.
- Phone Replicate cannot copy app-private databases, credentials, or protected system settings.
- Call screening, carrier forwarding, DND and some SIM/network details depend on Android version, carrier support and user-granted permissions.

## Build and verification

- Android Gradle Plugin 8.7.3, Kotlin 2.0.21, Gradle 8.9, JDK 17, compile SDK 35.
- Minimum Android version: API 26.
- CI compilation does not replace physical testing. Verify transfer modes, hotspot compatibility, PC browser upload/download, interruption/resume, storage visibility and install/update behavior on real devices before publishing.

## Project status

Version 8.8 aligns all user-facing branding with NEXORA, synchronizes PHANTOM with the selected app theme and animated circuit background, and retains the existing application ID and stored preferences. CI compilation does not replace physical-device testing.



## NEXORA 8.14

Game Mode has been fully removed, including its dashboard, game detection, gaming profiles, session monitoring, floating overlay, manifest components and dedicated permissions. File transfer and PHANTOM device-control functionality remain separate and unchanged.
