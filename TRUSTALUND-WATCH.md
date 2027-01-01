# Trustalund Watch 0.1 – first integrated development build

Native Wear OS tiles and a scrollable dashboard activity, alongside existing HA features. Uses active HA Companion registration; no tokens in source. The data source configuration contains only HA entity identifiers; no server address or credentials. All actions require an explicit press; presets and house mode are confirmed, manual temperature and fan changes require manual heat mode, and actual HA readback is shown. IVT IR state is assumed, not physical feedback. Car scripts report HA state, not physical success. Do not retry wood registration when the outcome is unknown without checking the stock.

Tiles: Energi, Värmedrift, Klimat, Volvo, Eldvakt, Driftvakt. Tap controls to open details or preset menu. Graphs show only locally collected watch readings, not Recorder history. Gaps are not filled. HA automations remain responsible for background notifications; Driftvakt only summarizes available states. Unavailable scripts are disabled. Original official app is unaffected by the debug package. No modifications to HA are performed by the build.

Signing: first build without a secret is validation only. For repeatable APK updates, generate an Android debug keystore locally with alias androiddebugkey and store/key password android, save its base64 as repository Actions secret TRUSTALUND_DEBUG_KEYSTORE_B64. Never commit the keystore or base64. Both apps use the same signing key. The initial ephemeral baseline APK must be replaced once (debug app only), unless its original key is available. Do not install before build verification.

Known validation work: compile, verify signing and package IDs, then device UI/round-screen testing, manual-mode safety and state readback tests. No physical commands executed during development.

Energy: use the Trustalund daily utility meter only once its last reset is at local midnight (within 60 seconds); otherwise use Tibber daily consumption, marked with an asterisk and identified in details. Script timestamps are serialized as strings. Verified HA data template against live state without executing actions.

Debug build: preserve upstream locked LeakCanary dependencies and disable automatic watchers and launcher icon via debug-only resource overrides. Do not pass -PnoLeakCanary with unchanged lockfiles.
