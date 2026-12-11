# OASYS PortCollector

**Version:** 0.3.0  
**Android minimum:** Android 6.0 (API 23)  
**Compile / target SDK:** 35  
**Application ID:** `hu.oasys.deviceport`

OASYS PortCollector is an Android hardware, kernel and Device Tree discovery app for firmware, UEFI and Linux kernel porting.

## 0.3.0 — startup root validation and live driver inventory

- Root is probed immediately at application startup using `su -c id -u`.
- Root is considered granted only when the process exits successfully and returns exactly `0`; detecting an `su` file is no longer treated as proof of privilege.
- Root status is visible on the home screen and can be rechecked manually.
- The driver screen displays live, root-backed inventory for loaded modules, registered bus drivers, device-to-driver bindings, modalias and Device Tree compatible values.
- The privileged driver snapshot refreshes every eight seconds while the driver screen is in the foreground.
- Expanded sysfs inventory includes IIO, AMBA, CoreSight, firmware, remoteproc, power supply, LEDs, RTC, watchdog, powercap, PHY and sensor classes.
- ZIP export root verification also uses the exact UID 0 check.
- New JVM regression tests validate the root-probe decision logic.

## Existing functionality

- Live CPU, RAM, GPU (where the kernel exposes load values), temperature, battery, storage, network and uptime telemetry.
- Device identity, system properties, CPU topology, kernel version, process/memory snapshots and boot command line.
- Device Tree/FDT parsing with binary-cell preservation.
- Kernel modules, registered drivers, platform/I2C/SPI/USB/MMC/PCI/MIPI-DSI/IIO devices and driver links.
- Sensor, camera, codec, input, display, thermal, power, devfreq, regulator, firmware filename and HAL/VINTF/service inventory.
- Read-only ZIP profile export through Android Storage Access Framework.

## Root and safety

Root access is probed at startup. The root manager may show its normal authorization prompt. Root is optional: if denied or unavailable, non-privileged telemetry and export remain usable.

Privileged commands are fixed read-only diagnostics. The app does not mount/remount filesystems, write partitions, flash firmware, format storage, reboot or read raw block-device contents. Firmware binaries are not packaged into exports. Device serial numbers, IMEI/MEID, MAC addresses and credential-like values are redacted; the app has no INTERNET permission.

## Build

Requirements: JDK 17, Android SDK Platform 35, Android Build Tools 35.0.0 and Gradle 8.10.2.

Open the repository root in Android Studio, or run:

```bash
gradle clean testDebugUnitTest assembleDebug
```

Debug APK path:

```
app/build/outputs/apk/debug/app-debug.apk
```

The CI workflow runs JVM unit tests and builds the debug APK. Passing CI does not replace a real-device test, especially for Magisk/KernelSU authorization, Android/SELinux access policies and vendor-specific sysfs nodes.

## Data handling

The app does not upload data. Choose the export destination through the Storage Access Framework. The archive intentionally excludes raw partition contents, user files, app data, key stores and credential stores.

## Source migration

The original PortCollector 0.2.3 Android project was migrated from the `android-collector/` directory on the `work/armor8-uefi-bringup` branch of the private `Lacee5210/Armor-8` repository. The source copy in this public repository is now the development home for PortCollector; the original repository copy is retained as provenance and backup.
