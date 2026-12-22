# NEXORA and PHANTOM Complete UI Refresh Implementation Plan

**Goal:** Deliver the requested NEXORA and PHANTOM visual corrections while preserving transfer, call-control, permission, and update behavior.

**Architecture:** Keep the existing Kotlin/Compose NEXORA app and Android View-based PHANTOM activity. Make PHANTOM icon-first and tile-based, correct gateway theme contrast, and wire the exact supplied launcher artwork. Avoid replacing working feature logic.

**Tech Stack:** Kotlin, Android Views, Jetpack Compose, Android resources, Gradle, GitHub Actions.

## Global Constraints
- Preserve existing transfer, call forwarding, call barring, DND, call-screening, network, and updater behavior.
- Every PHANTOM action button must display a visible icon.
- SIM 1 and SIM 2 share one SIM icon and use visible number labels.
- PHANTOM action controls use aligned rounded-square tiles; no long strip action buttons.
- Use the exact supplied NEXORA icon artwork without redrawing or recolouring.
- NEXORA keeps the original Dungeon Gateway layout and fixes contrast in both themes.
- Do not publish until the signed build and release contents are verified.

## Review Focus
- Small phone widths: grid tiles remain square and readable without clipping.
- Long labels: captions wrap without changing tile alignment.
- Disabled actions: icon and caption remain legible and state is clear.
- Light and dark themes: foreground/background pairs remain readable.
- Existing call and transfer actions: layout changes do not alter click handlers or permission flows.

## Task 1: Exact launcher artwork and background motion
- Inspect the current launcher resource and compare it with the supplied image.
- Replace app/src/main/res/drawable-nodpi/rayx_icon.webp with the supplied image bytes unchanged; preserve the full artwork.
- Remove background animation while retaining static background appearance.
- Verify manifest launcher icon resource resolution.

## Task 2: PHANTOM icon system and rounded-square layout
- Inventory every actionable button and its existing click handler.
- Replace Unicode glyph mapping with proper drawable/vector icon mapping.
- Make navigation icons consistent and clearly visible.
- Convert action buttons into a responsive rounded-square tile grid with icon and caption.
- Keep SIM 1 and SIM 2 on the same SIM icon with visible numeric labels.
- Replace Ghost Mode artwork only with the exact user-approved replacement asset if available; do not substitute a generated approximation.
- Keep every original action callback and permission-state behavior intact.
- Verify every clickable action has a non-empty icon.

## Task 3: NEXORA gateway theme and controls
- Trace Dungeon Gateway card, mode selector, Gate Detection, Send to Device, and bottom navigation styling.
- Preserve the original layout and spacing.
- Replace fixed dark card/text colours with theme-derived surface and content colours.
- Add or correct visible Wi-Fi, globe, device, QR scan, QR display, and connect icons.
- Verify device name, IP, and version remain readable in light and dark themes.
- Preserve connection and receiver-approval callbacks.

## Task 4: Versioning, CI, and release verification
- Inspect Android build workflows.
- Increment versionCode and versionName once for the complete UI release.
- Point update manifest to the matching release APK and version.
- Run Android build and tests through CI; fix failures before merge.
- Verify APK artifact and release asset.
- Merge and publish only after successful verification.