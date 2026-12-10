# Windows-to-Android Transfer Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [x]`) syntax for tracking.

**Goal:** Enable the Ray-X Windows client to upload files to and download received files from an Android Ray-X device over local Wi-Fi.

**Architecture:** A .NET Framework 4.8 PC Connect client will speak the existing Android HTTP protocol on port 8080. The WPF screen will collect the phone IP and six-digit PIN, invoke async streaming operations, and display the phone's file list and transfer status.

**Tech Stack:** C# 7.3, WPF, .NET Framework 4.8, HttpWebRequest/HttpListener, MSTest.

**Spec:** `docs/superpowers/specs/2026-12-10-windows-android-transfer-design.md`

## Global Constraints
- Work only on `desktop/windows-foundation`.
- Do not modify Android `main` or the Android PC Connect server.
- Keep the app on .NET Framework 4.8 and C# 7.3; no runtime NuGet dependencies.
- Android PC Connect remains the protocol authority: port 8080, six-digit PIN, existing `/upload`, `/api/files`, and `/download` routes.
- Stream files; do not buffer full file contents in memory.
- Never overwrite local or remote files silently.

## Review Focus
- File names with spaces, Unicode, ampersands, and reserved URL characters are encoded correctly.
- Empty, malformed, or non-six-digit PINs are rejected before network requests.
- Large files stream without loading the complete file into memory.
- Interrupted downloads do not leave a final-looking partial file.
- HTTP errors, connection timeouts, and unavailable Android PC Connect are reported without crashing the WPF UI.

---

### Task 1: Protocol client and automated tests

**Files:**
- Create: `desktop/windows/PcConnectClient.cs`
- Create: `tests/windows/RayX.Windows.Tests.csproj`
- Create: `tests/windows/PcConnectClientTests.cs`
- Modify: `.github/workflows/windows-desktop.yml`

**Interfaces:**
- Produces: `PcConnectClient(string host, string pin)`, `Task UploadFileAsync(string filePath, IProgress<long> progress, CancellationToken cancellationToken)`, `Task<IReadOnlyList<PhoneFile>> ListFilesAsync(CancellationToken cancellationToken)`, and `Task DownloadFileAsync(PhoneFile file, string destinationDirectory, IProgress<long> progress, CancellationToken cancellationToken)`.
- Produces: `PhoneFile` with read-only `Name` and `Size` properties.

- [x] Write tests using a loopback `HttpListener` fixture for PIN validation, URL-encoded upload names, file listing JSON parsing, successful streamed download, and incomplete-download cleanup.
- [x] Run the tests and confirm they fail because `PcConnectClient` is not implemented.
- [x] Implement the client with asynchronous `HttpWebRequest` streaming, finite timeouts, safe file names, unique destination names, and temporary download files.
- [x] Run the tests and confirm all pass.
- [x] Update the Windows workflow to restore/build x86 and x64 and run the protocol test project on `windows-latest`.
- [x] Commit as `feat(windows): add Android PC Connect transfer client`.

### Task 2: Wire the WPF transfer workspace

**Files:**
- Modify: `desktop/windows/MainWindow.xaml`
- Modify: `desktop/windows/MainWindow.xaml.cs`

**Interfaces:**
- Consumes: `PcConnectClient` and `PhoneFile` from Task 1.
- Produces: user-visible connect, upload, refresh-list, and download actions.

- [x] Add host and PIN inputs, a connect/disconnect control, and a phone-file list with a download action.
- [x] Replace the UI-only receive toggle with a real Android PC Connect connection state.
- [x] Wire upload of selected files, file-list refresh, and download actions using async event handlers and cancellation-aware progress updates.
- [x] Show concise errors and transfer progress; do not expose the PIN in activity text.
- [x] Run the Windows build and protocol tests for x86/x64; inspect the resulting workflow run.
- [x] Commit as `feat(windows): connect transfer workspace to Android`.

## Completion criteria
The x86 and x64 Windows builds and automated protocol tests pass, and the WPF UI can exercise the Android upload/list/download routes. Physical-device verification remains a separate required release check.


## Execution record

- Implemented on `desktop/windows-foundation`; Android `main` was not modified.
- GitHub Actions run [#22](https://github.com/muhammadflash2005-beep/Ray-X/actions/runs/48608827418) passed x86 and x64 builds and all six protocol tests at commit `5911db24`.
- Follow-up hardening: disable HTTP 100-continue for compatibility with the Android server's simple request parser; leave the phone address blank until the user enters it; prevent disconnect while a transfer is active; sanitize reserved Windows device names; keep Download disabled until a phone file is selected.
- Physical-device interoperability remains unverified and is a release gate.


- Final review: self-review (no subagent tool available). Checked the transfer client, WPF event wiring, CI workflow, test coverage, and documentation. No remaining Critical or Important findings identified. Physical-device interoperability and older-Windows compatibility remain outside CI verification.


## Windows auto-update milestone

- Added an in-app update panel with an automatic check on launch and a manual check action.
- The client reads `windows-update.json` from the desktop branch's raw GitHub URL, selects the x86 or x64 executable based on the OS, compares numeric versions, and displays release notes.
- Downloads stream to the per-user Ray-X Updates folder with progress and cancellation. The executable's PE header and SHA-256 checksum are verified before installation.
- Installation is user-confirmed. A PowerShell helper waits for the current process to exit, replaces the executable, and relaunches Ray-X.
- Added a tag-driven Windows release workflow. Pushing `windows-vMAJOR.MINOR.PATCH` builds both architectures, runs tests, publishes permanent GitHub Release assets, and refreshes the live manifest.
- GitHub Actions run [#32](https://github.com/muhammadflash2005-beep/Ray-X/actions/runs/48609995578) passed both x86 and x64 builds and all eight tests, including the two updater version-comparison tests, at commit `7976fdb7`.
- A first versioned Windows Release has not yet been published. The update checker is integrated, but existing installations will only discover a newer build after a `windows-v*` release tag is published.
- Installer elevation support and physical-device/update-cycle testing remain outstanding.
