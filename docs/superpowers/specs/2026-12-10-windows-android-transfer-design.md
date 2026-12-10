# Windows-to-Android Transfer Design

**Date:** 2026-12-10

## Intent
Make the existing Ray-X Windows foundation perform real transfers with an Android Ray-X device over the same local Wi-Fi network. This is the first working cross-device slice; it replaces the current UI-only receive toggle and file-selection placeholder with an actual connection to the Android PC Connect service.

## Goals
- Let the Windows user enter the Android device's IPv4 address and six-digit PC Connect PIN.
- Connect to the Android service on TCP port 8080 and verify the PIN.
- Upload selected Windows files to Android using the existing `POST /upload?pin=...&name=...` endpoint.
- List files already received by Android using `GET /api/files?pin=...` and download selected files using `GET /download?pin=...&name=...`.
- Stream file contents rather than loading entire files into memory.
- Show useful connection, transfer, and error states in the Windows UI.
- Keep all work on `desktop/windows-foundation`; do not change Android `main`.

## Non-goals for this slice
- PC-to-PC transfers or a Windows-hosted receive listener.
- Automatic LAN discovery, QR pairing, ZeroTier, relays, or internet transfers.
- Installer, auto-updater, transfer history, drag-and-drop, or multi-transfer queue.
- Claiming compatibility with every requested Windows version before real-device testing.

## Existing protocol and constraints
- Android `PcTransferServer` listens on TCP port 8080.
- It requires a six-digit PIN on the `pin` query parameter.
- Upload: `POST /upload?pin={pin}&name={url-encoded-file-name}`, with `Content-Length` and raw file bytes.
- List: `GET /api/files?pin={pin}`, returning JSON objects with `name`, `size`, and `url`.
- Download: `GET /download?pin={pin}&name={url-encoded-file-name}`.
- Windows app targets .NET Framework 4.8, WPF, and C# 7.3. Use framework APIs only; do not add a runtime dependency.
- Keep the Android protocol unchanged in this milestone.

## Architecture
Add a focused Windows-side PC Connect client that owns URL construction, PIN validation, HTTP requests, streaming, and parsing the Android file list. Keep WPF event handlers thin: collect user input, call the client asynchronously, and update UI state. Save downloads under the user's Downloads/Ray-X folder with collision-safe names.

## Approaches considered
1. **Use the existing Android HTTP protocol (selected):** fastest interoperable route and avoids duplicating the Android server. Trade-off: this first slice depends on Android PC Connect being enabled and reachable on the same network.
2. Create a new shared protocol and replace the Android service: more flexible long term, but risks regressions and expands scope before the Windows client can transfer anything.
3. Build a separate Windows-only protocol first: useful for PC-to-PC later, but does not deliver the approved Windows-to-Android path now.

## Security and reliability
- Never log or display the PIN in activity messages.
- Validate the six-digit PIN and host before sending requests.
- URL-encode file names; never trust a server-provided download path.
- Stream to a temporary file and rename only after a complete successful download.
- Use finite request timeouts and surface HTTP/network failures clearly.
- Do not silently overwrite existing local files or Android files.

## Acceptance criteria
- With Android PC Connect running on a reachable LAN address and a valid PIN, Windows can upload one or more selected files to the phone.
- Windows can refresh the phone's received-file list and download a selected file.
- Invalid PIN, unreachable host, missing file, interrupted transfer, and duplicate names produce safe, understandable outcomes.
- The Windows x86 and x64 CI builds pass; automated protocol tests pass.
- Android `main` remains unchanged.
