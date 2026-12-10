# Ray-X Windows

The native Windows desktop client is developed separately from the Android application.

## Current working milestone: Android PC Connect over local Wi-Fi

The Windows client can connect to an Android Ray-X device when both are reachable on the same local network:

1. Start **PC Connect** on the Android app.
2. Enter the phone's displayed IPv4 address and six-digit PIN in Ray-X Windows.
3. Choose one or more files on Windows and send them to the phone.
4. Refresh the phone's received-file list and download a selected file to `Downloads/Ray-X`.

The Windows client reuses the existing Android PC Connect HTTP protocol on TCP port 8080. Uploads and downloads are streamed; downloads use temporary files and are only finalized after the complete response arrives. Duplicate local file names are preserved by choosing a numbered destination name. Transfers can be cancelled from the Windows UI.

This milestone is a first functional PC-to-Android slice, not the complete Ray-X desktop product.

## Not implemented yet

- Windows-to-Windows (PC-to-PC) transfers.
- A Windows-hosted receiver for incoming Android or PC transfers.
- Automatic local network discovery or QR pairing.
- ZeroTier integration and internet/LAN-over-overlay transfers.
- Persistent transfer history, drag-and-drop, transfer queue, and a signed installer.

## Compatibility target

- Windows 7 SP1, Windows 8, Windows 8.1, Windows 10 and Windows 11, subject to real-device validation.
- Separate x86 and x64 builds. Windows 11 is supported as x64 only.
- WPF on .NET Framework 4.8 is selected as the compatibility-oriented desktop UI stack. Windows 7 requires Service Pack 1 and the required .NET Framework 4.8 prerequisites.

## Windows auto-updates

The app checks the public `windows-update.json` manifest when it opens and also provides a manual **Check for updates** action. When a newer version is published, Ray-X displays the release notes, downloads the architecture-matched executable, verifies its SHA-256 checksum, and stages the replacement. Installation starts only after the user confirms; a small PowerShell helper waits for Ray-X to close, replaces the executable, and relaunches it.

Run Ray-X from a folder the current Windows user can write to for seamless replacement. If the app is installed under a protected location such as Program Files, Windows permissions may block the replacement; a signed installer/updater with elevation support is a future hardening step. Updates are not silently installed.

Windows releases are published by pushing a tag named `windows-vMAJOR.MINOR.PATCH` to this branch. The release workflow builds x86 and x64 executables, runs tests, publishes the two executables and a manifest as GitHub Release assets, then updates the live raw manifest on this branch. GitHub Actions build artifacts are not used as the update source because they expire.

## Build and tests

GitHub Actions builds the WPF application for x86 and x64 and runs the PC Connect protocol tests on Windows Server. This verifies compilation and the tested HTTP protocol behaviors; it does not prove compatibility on every Windows release or replace physical Android/Windows device testing.

## Planned implementation order

1. Validate real Android-to-Windows PC Connect interoperability on physical devices.
2. Implement the Windows-hosted receiver and PC-to-PC transfers.
3. Add local Wi-Fi discovery, manual address pairing improvements and QR pairing.
4. Add ZeroTier integration after the LAN transfer foundation is stable.
5. Add persistent history, transfer queue, save-location settings, and a signed installer with elevated update support.

Do not merge this branch into Android `main` until desktop integration is deliberately reviewed.
