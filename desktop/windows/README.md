# Ray-X Windows (early foundation)

This is the native Windows desktop client, developed separately from the Android application.

## Compatibility target

- Windows 7 SP1, Windows 8, Windows 8.1, Windows 10 and Windows 11, subject to real-device validation.
- Separate x86 and x64 builds. Windows 11 is supported as x64 only.
- WPF on .NET Framework 4.8 is selected as the initial compatibility-oriented desktop UI stack. Windows 7 requires Service Pack 1 and the required .NET Framework 4.8 prerequisites.

## Current milestone

The first commit establishes the desktop project, initial transfer workspace, multi-file selection UI, and Windows x86/x64 CI build. The current buttons are interface scaffolding: no network discovery, socket listener, transfer protocol, Android interoperability, installer, or auto-updater is implemented yet.

## Planned implementation order

1. Connection and transfer protocol shared with Android PC Connect / Ray-X.
2. PC-to-PC and PC-to-Android send/receive, including progress, cancellation, integrity checks and history.
3. Local Wi-Fi discovery, manual address entry and QR pairing.
4. Save-location settings, drag-and-drop, installer and update flow.
5. Test x86/x64 packages on each supported Windows generation before release.

Do not merge this branch into Android `main` until desktop integration is deliberately reviewed. A successful CI compile is not proof of compatibility on every Windows version.
