# NEXORA

**Android app version:** 8.31

NEXORA is a native Android connectivity app built with Kotlin and Jetpack Compose. It supports nearby Android-to-Android transfers, WebRTC internet transfers, QR pairing, PC browser transfers, and PHANTOM device-control tools.

## Transfer features

- **Local Wi-Fi:** existing Android-to-Android transfer over the same Wi-Fi network or a phone hotspot. Existing local discovery, receiver approval, resumable TCP transfer and SHA-256 checks remain separate from Internet mode.
- **Internet:** WebRTC DataChannel peer-to-peer transfer with an 8-character pairing code, 10-minute signaling-room expiry, QR display, receiver approval, 16 KB binary chunks, backpressure and SHA-256 verification.
- **Signaling:** Firebase Realtime Database carries only SDP and ICE connection metadata. File names and file bytes are not written to Firebase.
- **TURN:** NEXORA can fetch temporary TURN credentials from a configured HTTPS endpoint. Without that endpoint, the app falls back to public STUN only; some carrier/Wi-Fi NAT combinations will fail without TURN.
- **Background session:** a foreground data-sync service, ongoing notification with cancel action, and partial wake lock keep an active WebRTC session alive while the screen is off or the user visits another NEXORA page.
- **PC Connect:** PIN-protected local HTTP page for computer uploads and downloads.
- **File library:** Apps, Photos, Videos, Music, Files and Contacts.
- **Phone Replicate:** multi-category selection hub. App migration transfers APK installers only; Android does not permit copying another app's private data.
- **History and storage:** existing sent/received history and file management.
- **PHANTOM Device Control:** Ghost Mode, carrier call-forwarding setup, call-screening role controls, DND controls, SIM/mobile/Wi-Fi details and network-speed monitoring.
- **Updates:** existing in-app update checker and APK installer flow.

## Firebase setup for Internet Transfer

The Internet transfer mode requires a Firebase project. This repository does not contain a Firebase project configuration.

1. Create a Firebase project and add an Android app with application ID `com.rayx`.
2. In Firebase Authentication, enable **Anonymous** sign-in.
3. Create a Realtime Database and copy its database URL.
4. Deploy the rules in `database.rules.json` to that Realtime Database.
5. In the GitHub repository, open **Settings → Secrets and variables → Actions** and add these repository secrets:
   - `FIREBASE_API_KEY`
   - `FIREBASE_APP_ID`
   - `FIREBASE_PROJECT_ID`
   - `FIREBASE_DATABASE_URL`
   - `NEXORA_TURN_CREDENTIALS_URL` (optional; must be an HTTPS endpoint returning short-lived TURN credentials)
6. Push a commit to the WebRTC feature branch to build with the configured values.

The TURN endpoint response must have this shape:

```json
{
  "iceServers": [
    {
      "urls": ["turn:turn.example.net:3478?transport=udp"],
      "username": "short-lived-username",
      "credential": "short-lived-password"
    }
  ]
}
```

The endpoint must mint short-lived credentials. Do not put a TURN provider's permanent secret in the APK or in source code. If no endpoint is configured, NEXORA uses STUN only.

## Signaling and expiry limits

- Firebase is used for anonymous-authenticated signaling only.
- The pairing code is a bearer secret and should be shared only with the intended receiver.
- Firebase rules reject expired rooms after 10 minutes. The sender attempts to delete the room after the data channel opens or when the handshake fails.
- Firebase Spark does not provide scheduled server-side cleanup. If the sender process is killed before cleanup, an expired room record can remain stored, although rules prevent it from being used after expiry.
- Direct peer-to-peer routing is not guaranteed on every mobile carrier or NAT. TURN credentials are required on networks where STUN cannot establish a route.

## Current implementation limits

The WebRTC screen accepts multiple selected files and offers them sequentially, with one file in flight at a time. Android process-death recovery, automatic retry/resume, and full network-switch recovery still require implementation and physical-device testing. CI compilation is not proof of successful transfers between two phones.

## Build and verification

- Android Gradle Plugin 8.7.3, Kotlin 2.0.21, Gradle 8.9, JDK 17, compile SDK 35.
- Minimum Android version: API 26.
- Feature-branch CI runs unit tests and assembles a debug APK.
- Verify local transfer, WebRTC on separate networks, direct versus relayed routing, file sizes including 1 GB+, screen-off/background behavior, rejection, expiry, app termination and storage visibility on real devices before release.

## Project status

WebRTC internet transfer is under development on `feature/nexora-webrtc-internet-transfer`. It is not yet a production-ready replacement release. Local Wi-Fi transfer and the existing in-app update system are intended to remain unchanged.
