# Duo Status for Android

Duo Status is a separate app that displays the existing Duo status view on other home screens as an accessibility overlay. Its package is `com.tobyyu.duostatus`; Arlecchino Home keeps its own independent status display and data.

Build with `./scripts/build-android-duo.sh`. The signed output is `outputs/Duo-Status-Android-1.10.apk`. The build copies the current status view and its required support classes and artwork from the launcher, adapting them to a service context, so both displays use the same implementation without modifying the launcher.

Open Duo Status and enable **Duo Status overlay** in Android Accessibility settings. The overlay observes window-state package names to show itself only on other home screens and does not retrieve window content. It does not intercept touches. It hides when any app is open, in Arlecchino Home, and while the screen is locked. Android's normal status bar continues to appear, and system windows or individual device policies may cover or restrict accessibility overlays.

Dual SIM signal readings need the optional phone permission. The separate app keeps its own battery calibration. Once the device reports a full charge, the app can estimate a decimal percentage from the charge counter. This is an estimate and falls back to Android's whole-number reading when unavailable or inconsistent.

The image resources include artwork obtained from [Apple's iPhone status icon guide](https://support.apple.com/en-my/guide/iphone/iphef7bb57dc/ios). Its presence in this project does not establish a license for redistribution.
