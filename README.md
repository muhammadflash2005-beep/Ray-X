# Ray-X

Android-to-Android file transfer over a shared ZeroTier virtual network.

## Current MVP
- Native Android app (Kotlin + Jetpack Compose).
- TCP receiver listens on port **47821**.
- Choose a file and send it to the recipient's ZeroTier IP.
- Incoming files are saved in the app's private external **Received** folder.
- GitHub Actions builds a debug APK on every push to `main`.

## Use
1. Install ZeroTier One on both Android phones.
2. Join both phones to the same ZeroTier network and authorize them in the ZeroTier Central console.
3. Keep ZeroTier connected on both phones.
4. Install and open Ray-X on both phones. Keep the receiving phone's Ray-X app running.
5. On the sending phone, enter the receiving phone's ZeroTier IP, choose a file, and send.
6. On the receiving phone, find files under Android/data/com.rayx/files/Received (or the app's file storage view).

Port: TCP 47821.

## Important MVP limitations
This is the first transport prototype, not a production-secure release. The current transfer handshake is not encrypted or paired, and the app does not yet implement a receiver approval prompt, transfer history, cancel/resume, or background-safe long-running transfer management. Only use it on a ZeroTier network you control with trusted participants. Do not expose port 47821 to the public internet.

## Build
GitHub Actions workflow: `.github/workflows/android.yml`. Download the `Ray-X-debug-apk` artifact from a successful Actions run.

Local build: `gradle assembleDebug` with JDK 17 and Android SDK installed.
