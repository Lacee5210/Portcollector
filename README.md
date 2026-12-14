# OASYS PortCollector

<p align="center">
  <img src="docs/images/portcollector-logo.webp" alt="The original OASYS PortCollector logo supplied by the project owner" width="520">
</p>

<p align="center">
  <strong>Android Hardware Discovery · Kernel and Driver Inventory · Device Tree · Firmware Porting</strong>
</p>

<p align="center">
  <a href="https://github.com/Lacee5210/Portcollector/releases"><strong>Download the latest release</strong></a>
  ·
  <a href="https://github.com/Lacee5210/Portcollector/actions"><strong>Build status</strong></a>
</p>

| Project details | |
|---|---|
| Current version | **0.3.4** |
| Android compatibility | Android 6.0+ (API 23+) |
| Application ID | `hu.oasys.deviceport` |
| Primary use | Hardware and kernel data collection for Android ROM, UEFI and Linux kernel porting |

## What is PortCollector?

OASYS PortCollector is an Android diagnostic and inventory application for device-porting work. It collects information about the phone's hardware, active Device Tree, kernel modules, device buses, drivers and Android build environment.

The project is designed to work across different Android devices. It gathers the information exposed by each device and organizes it into a structured porting profile that can be used when preparing a device tree, evaluating kernel support or planning a firmware port.

PortCollector is a **read-only diagnostic tool**. It does not install or modify firmware. Collected information can be exported locally as a ZIP archive.

## Features

### Live system monitor

The live monitor displays available runtime information, including:

- CPU load and CPU frequency.
- RAM usage and memory statistics.
- GPU load, when the vendor kernel exposes a readable metric.
- Thermal zones and battery temperature, charge level and voltage.
- Internal storage usage, network throughput and system uptime.
- Standard telemetry refreshes approximately every 1.2 seconds. With root granted, GPU load, thermal zones and CPU frequency are supplemented by privileged kernel reads.

Not every vendor kernel exposes every metric. Values that cannot be read are reported as unavailable rather than being guessed.

### Root access and kernel inventory

PortCollector checks for root access when the application starts by executing `su -c id -u`. Root is considered available only when the command exits successfully and returns exactly `0`. The presence of an `su` binary alone is not treated as proof of root access.

After root access has been granted by the installed root manager, the **Drivers and Modules** screen uses a dedicated root-verified read-only query to display:

- Loaded kernel modules from `/proc/modules`.
- Registered bus drivers and their associated kernel modules.
- Device-to-driver bindings, including devices that are not currently bound to a driver.
- Device modalias and Device Tree `compatible` values.
- Platform, I2C, SPI, USB, MMC, PCI, MIPI-DSI, IIO, AMBA, CoreSight, firmware, serio and virtio buses.
- Thermal zones, devfreq/GPU information and power-supply status.

The privileged driver inventory refreshes every eight seconds while the Drivers screen is in the foreground. Optional sysfs attributes no longer cause an otherwise successful partial inventory to be marked as a failed command. Data availability still depends on the device kernel, Android version and SELinux policy.

### Hardware and firmware-porting information

The collector can gather available information about:

- Device identity and Android build properties.
- SoC, board, CPU topology and frequency policies.
- Active Device Tree / FDT and binary cell properties.
- Device buses, drivers, loaded modules and firmware filenames.
- Sensors, cameras, media codecs, display and input devices.
- Thermal, power, regulator, devfreq and storage components.
- Android HAL, VINTF and system services.
- Boot command line, bootconfig and kernel version when root access exposes them.

### Device Tree / FDT inspection

The Device Tree screen now follows this read order:

1. Try to read and parse the active binary FDT blob using root access.
2. If the kernel does not expose a single FDT blob, enumerate the live `/proc/device-tree` or `/sys/firmware/devicetree/base` property tree.
3. Decode string properties and preserve binary properties as hexadecimal data.
4. Skip identity-like property names such as serial, MAC and IMEI fields.

The on-screen preview is size-limited to keep the interface responsive. The ZIP collection remains the place for the complete porting profile.

### Porting profile export

The ZIP export stores collected data in a folder selected by the user through the Android document picker. The archive includes a collection report describing the captured data and any access limitations.

The Armor 8 validation profile also stores a structured `boot_validation/android_boot_storage.json` report. It captures the Android-visible bootloader, AVB/vbmeta and slot properties, by-name partition directory inventory, block-device geometry, MMC/eMMC metadata, and explicit access/availability states. Root-approved collection adds a read-only storage sysfs snapshot. Unit-specific MMC CID/serial identifiers and raw block contents are excluded.

The ZIP also contains a Fastboot follow-up guide. Fastboot `getvar` values must be collected separately from a host while the phone is manually in Fastboot mode; the app never reboots the device or invokes Fastboot.

Raw block-partition contents are not included.

## User guide

### 1. Install and launch the app

1. Download the latest APK from [GitHub Releases](https://github.com/Lacee5210/Portcollector/releases).
2. Install the APK. Android may ask you to allow installation from the browser or file manager that opened the APK.
3. Launch **OASYS PortCollector**.
4. The app checks root access during startup. On a rooted device, Magisk, KernelSU or another root manager may display its normal authorization prompt.

> The published APK is a debug-signed pre-release intended for testing. It is not signed with a production release key.

### 2. Configure root access

- When your root manager asks for authorization, grant PortCollector root access.
- The home screen reports **ROOT: GRANTED / UID 0** when the check succeeds.
- If access was denied or has not yet been granted, review the app's permission in your root manager and use the **ROOT CHECK / RETRY** action on the home screen.
- The app remains usable without root. Standard Android telemetry and accessible hardware information remain available, while protected kernel data may be limited.

### 3. View live device information

- Open **Live System Monitor** to view CPU, RAM, GPU, temperature, battery, storage and network metrics.
- Open **Device Information** for Android build, SoC, CPU, memory and root-readable boot details.
- Open **Device Tree / FDT** to inspect the device tree exposed by the running kernel. Root access enables the binary FDT read attempt and the live sysfs/procfs property-tree fallback.
- Open **Drivers and Modules** to inspect loaded modules, bus devices and driver bindings. When root is granted, the app replaces the restricted non-root list with the actual privileged inventory.

The current application interface uses Hungarian labels. Screen names and status messages in this English guide are translated equivalents; the wording shown on your device may therefore be different.

### 4. Create a complete porting profile

1. Open the **Data Collection / ZIP** screen.
2. Select an output folder using the Android document picker.
3. Decide whether to include root-only diagnostics. When enabled, the app checks UID 0 again before running privileged collection.
4. Start collection and wait for the completion message.
5. The generated `OASYS_PortProfile_*.zip` archive can be shared with the firmware or kernel porting workflow.

The file `00_report/collection_report.txt` summarizes what was collected and what was unavailable or skipped.

## Troubleshooting

| Issue | What to check |
|---|---|
| Root is reported as unavailable | Check the app's authorization in Magisk, KernelSU or your root manager, then run the root check again. |
| The driver inventory is restricted | Confirm that the home screen reports UID 0. The Drivers screen uses a separate root-verified command after that check. |
| The Device Tree screen has no data | Some kernels do not expose a raw FDT blob. The app then attempts a live property-tree read from procfs/sysfs. If neither interface is published, the kernel does not expose the active tree to userspace. |
| GPU load is unavailable | The vendor kernel may not expose a generic GPU-load metric. |
| Thermal data is unavailable | The kernel may hide thermal zones or expose only the battery temperature. |
| A bus or component is missing | The device may not contain that component, or the kernel may not publish its interface. |
| ZIP export does not complete | Check that the selected destination folder is writable and try again. |

### About the red “GoogleKeyState: fail” text

This message is not generated by PortCollector. It is a MediaTek/vendor firmware attestation-key status overlay that can remain visible over other applications. PortCollector cannot repair or safely hide a missing factory attestation key. Do not edit vendor build properties or write arbitrary key files to try to remove it; use the correct device-specific factory firmware/service procedure.

## Privacy and safety

- The application does not request the Android `INTERNET` permission and does not upload collected data.
- Root commands are fixed, time-bounded and read-only.
- PortCollector does not write partitions, flash firmware, format storage, mount or remount filesystems, or reboot the device.
- It does not read raw block partitions, user data, photos, application data or keystores.
- Serial numbers, IMEI/MEID values, MAC addresses and credential-like strings are redacted from exported text where detected.
- The user chooses where the ZIP archive is saved.

## Automated releases

Every successful push build on `main`, `develop/**`, `fix/**` or `release/**`, and every manual workflow run, publishes its APK to the GitHub pre-release matching the app's `versionName`. The release keeps an always-current `app-debug.apk` and a separate build-numbered APK for each published build. Pull-request runs remain validation-only and do not publish unreviewed code as a release.

## Build from source

Requirements:

- JDK 17.
- Android SDK Platform 35 and Build Tools 35.0.0.
- Gradle 8.10.2.

From the repository root, run:

```bash
gradle clean testDebugUnitTest assembleDebug
```

The debug APK is generated at:

```
app/build/outputs/apk/debug/app-debug.apk
```

GitHub Actions runs the unit tests and builds the debug APK on repository updates. A successful CI build does not replace testing on physical devices, especially for Magisk/KernelSU authorization, SELinux restrictions and vendor-specific kernel interfaces.

## Contributing and bug reports

The source code and development history are available in the [Lacee5210/Portcollector repository](https://github.com/Lacee5210/Portcollector).

When reporting a problem, include the Android version, kernel version, SoC/board information and, where possible, a PortCollector ZIP profile with personal identifiers removed.
