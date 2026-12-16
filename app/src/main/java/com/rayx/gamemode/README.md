# NEXORA GameMode

GameMode is implemented inside the existing `:app` Gradle module. These packages
form independently owned feature boundaries without introducing new Gradle modules
or changing NEXORA's application ID, signing configuration, or minSdk.

## Package boundaries

| Package | Responsibility |
| --- | --- |
| `profile` | Built-in/custom profiles and per-game assignments |
| `detection` | Game discovery and foreground start/stop events |
| `monitor` | Honest session metrics, thermal observations/governor, and bounded session history |
| `overlay` | Overlay state and foreground overlay lifecycle |
| `focus` | Focus/DND control, persisted restore snapshots, restore guard |
| `network` | Network observations and optional Wi-Fi lock |
| `ui` | GameMode screens and navigation |

## Compatibility and safety rules

- Keep `minSdk = 26`; gate GameMode capabilities that require Android 10+ at runtime.
- Do not claim actual in-game FPS without a supported source. Frame-pacing estimates
  must be explicitly labelled as estimates.
- Capture reversible system state durably before changing it. Restore only settings
  still owned by the active GameMode session; do not overwrite later user changes.
- Request special permissions only when the user enables the feature that needs them.
- Never kill other apps or promise CPU/GPU overclocking or OEM-level performance changes.
- Game detection is opt-in and uses Android-supported visibility/usage APIs.
- Metrics remain on-device; no telemetry is uploaded.

## Delivery phases

1. Package boundaries and platform-neutral contracts.
2. Detection, profile persistence, and restore-safe focus controls.
3. Monitoring, thermal governor, and network observations.
4. Overlay service and GameMode screens.
5. NEXORA Home cards, permissions/onboarding, tests, and signed release validation.
