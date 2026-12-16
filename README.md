# Ray-X

**Version 8.7** — integrates the PHANTOM device-control centre alongside Ray-X file transfer.

Ray-X is a native Android file-transfer app built with Kotlin and Jetpack Compose. It supports nearby Android-to-Android transfers, ZeroTier connections, QR pairing, PC browser transfers, and a multi-category file library.

## Current features

- **Send / Receive:** transfer files between approved Ray-X devices over Local Wi-Fi or a shared ZeroTier network.
- **Pairing:** expiring one-time Ray-X QR codes, manual IP entry, receiver approval, and saved peers.
- **Local discovery:** subnet scanning plus mDNS service discovery on the local network.
- **Temporary receiver hotspot:** create an Android LocalOnlyHotspot, display its Wi-Fi details in a QR code, and let the sender request the network through Android's system Wi-Fi approval flow.
- **Transfer integrity and recovery:** SHA-256 verification, resumable partial transfers, and a foreground bulk-send queue with notification pause, resume and cancel controls.
- **File library:** Apps, Photos, Videos, Music, Files and Contacts; multi-selection, select-all actions where supported, and selected-size totals.
- **Phone Replicate:** multi-category selection hub. App migration transfers APK installers only; Android does not permit copying another app's private data.
- **PC Connect:** PIN-protected local HTTP page for uploading files from a computer and downloading files already received by Ray-X.
- **History:** Room-backed sent/received records, clear sent history, open received files, and long-press to delete received files.
- **Storage:** received images, videos, audio and documents are copied into the corresponding public Android Ray-X folders on Android 10+; an app-private copy is retained for Ray-X's own file management.
- **PHANTOM Device Control (8.7):** integrated Ghost Mode, carrier call-forwarding setup, Android call-screening role controls, system Do Not Disturb controls, SIM/mobile/Wi-Fi details and live network-speed monitoring. Open it from Ray-X Settings.
- **Updates:** in-app update checker and APK installer flow.

## Connection and safety notes

- Local Wi-Fi transfers require both devices to be reachable on the same Wi-Fi or hotspot. Android may ask the joining device to approve a Wi-Fi connection.
- ZeroTier transfers require both devices to be online, joined to the same authorized ZeroTier network, and able to reach each other.
- Ray-X's Android-to-Android TCP transfer protocol is **not encrypted**. SHA-256 detects transfer corruption; it does not encrypt file contents. Use trusted networks only.
- PC Connect currently uses **HTTP**, not HTTPS. Its six-digit PIN is intended for a trusted local network, not public or untrusted Wi-Fi. Stop PC Connect when finished.
- Phone Replicate cannot copy app-private databases, credentials, or protected system settings. Some apps use split APKs and may require additional installation steps.
- Hotspot creation, Wi-Fi joining, mDNS discovery and transfer recovery vary by Android version and device manufacturer.

## Build and verification

- Android Gradle Plugin 8.7.3, Kotlin 2.0.21, Gradle 8.9, JDK 17, compile SDK 35.
- Minimum Android version: API 26.
- GitHub Actions feature workflow builds a debug APK for the feature branch.
- CI compilation does not replace physical testing. Verify hotspot compatibility, Android-to-Android and ZeroTier transfers, PC browser upload/download, interruption/resume, public-folder visibility, and install/update behavior on real devices before publishing.

## Project status

Version 8.7 is prepared for review and physical-device validation. PHANTOM call-screening, carrier forwarding, DND and phone/network information depend on Android version, carrier support and user-granted permissions. A successful debug build is not a production release. Do not treat a successful debug build as a production release. Release signing requires the project's release keystore configuration.
