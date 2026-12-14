# PortCollector 0.3.4 – Armor 8 boot/storage validation

## Purpose

This extension adds a structured evidence report to the normal ZIP export. It is designed to fill the remaining read-only validation gaps for the Ulefone Armor 8 firmware port while preserving PortCollector's cross-device behavior.

## ZIP additions

| Path | Content |
|---|---|
| `boot_validation/android_boot_storage.json` | Android build identity, selected boot/AVB/slot properties, partition-name directory inventory, block-device geometry and MMC/eMMC metadata |
| `kernel/proc_bootconfig.txt` | Redacted `/proc/bootconfig`, when readable |
| `00_report/fastboot_followup_hu.txt` | Host-side Fastboot capture and audit commands |
| `root/storage_validation_snapshot.txt` | Bounded root-authorized sysfs metadata snapshot |

## Android properties

The collector reads only an explicit allowlist, including:
- `ro.boot.verifiedbootstate`, `ro.boot.flash.locked`, `ro.boot.vbmeta.device_state`;
- `ro.boot.avb_version`, `ro.boot.vbmeta.avb_version`, `ro.boot.vbmeta.digest`;
- `ro.boot.slot_suffix`, `ro.boot.slot`, `ro.boot.slot_count`;
- `ro.build.ab_update`, `ro.virtual_ab.enabled`, `ro.virtual_ab.retrofit`;
- board, hardware, boot-device and dynamic-partition hints.

An empty/missing property is represented as `not_exposed_or_not_readable`; it is not guessed. The runtime property values are supporting evidence only and cannot independently establish single-slot or A/B support.

## Storage inventory

The app inventories:
- `/dev/block/by-name`;
- `/dev/block/platform/bootdevice/by-name`;
- `/sys/block` devices and their child partitions;
- block device size, read-only/removable flags, logical/physical block size and I/O queue metadata;
- `/sys/bus/mmc/devices` device type and manufacturer/capability attributes.

For each directory, the report distinguishes readable, access-denied, not-published and listing-failed states where Android exposes enough information. A hidden or inaccessible directory is not treated as an empty partition table.

The collector deliberately excludes MMC `cid` and per-unit serial values. It reads no raw partition content.

## Fastboot follow-up

Fastboot bootloader variables cannot be queried reliably by an ordinary app while Android is running. PortCollector therefore does not switch boot modes or launch Fastboot commands. The ZIP includes the following read-only host workflow:

```bash
python3 tools/collect-armor8-bootloader-state.py --output armor8-state-adb
# Manually enter Fastboot mode on the phone, then:
python3 tools/collect-armor8-bootloader-state.py --output armor8-state-fastboot
python3 tools/audit-armor8-bootloader-state.py \
  --input armor8-state-adb/armor8-bootloader-state.json \
  --fastboot-input armor8-state-fastboot/armor8-bootloader-state.json \
  --output armor8-bootloader-readiness.json
```

The required Fastboot variables include product, unlocked, secure, is-userspace, current-slot, slot-count, has-slot values and partition sizes/types. The host collector hashes the device serial fingerprint instead of storing the raw value.

## Safety contract

- No raw block-device reads.
- No partition writes, mount/remount, erase, flash, unlock or reboot.
- No Fastboot commands from the APK.
- No internet permission or automatic upload.
- Sensitive identifiers and command-line serial/MAC patterns are redacted.
- The app reports unavailable interfaces instead of fabricating empty results.
- ZIP generation does not authorize booting or flashing firmware.

## Version and release

- Version name: 0.3.4
- Version code: 10
- Build: automated GitHub Actions unit tests and Android debug APK assembly.
- Release: pre-release with `app-debug.apk`, build-numbered APK and SHA-256 files.
