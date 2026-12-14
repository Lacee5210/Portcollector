# OASYS PortCollector v0.3.4

## Armor 8 boot and storage validation

- Adds `boot_validation/android_boot_storage.json` with allowlisted Android bootloader, AVB, vbmeta, slot and Virtual A/B runtime property evidence.
- Captures `/proc/bootconfig` separately when the running Android build exposes it.
- Records by-name partition directory availability, entry names and resolved symlink targets when readable.
- Records `/sys/block` device and child-partition geometry, read-only/removable flags, queue geometry and `/sys/bus/mmc/devices` eMMC/MMC attributes.
- Root-authorized ZIP export adds a bounded, metadata-only storage snapshot. CID and per-unit serial fields are deliberately excluded.
- Adds explicit Fastboot evidence limitations and safe host-side collection commands; the app does not switch boot modes or execute Fastboot operations.
- Includes JVM regression coverage for the boot-property allowlist and identifier exclusion.
- The automated GitHub Actions build runs the JVM tests before packaging and publishing the debug APK.

## Safety
- No raw block-device reads, writes, mount/remount, flash, erase, unlock or reboot operations.
- Missing and access-restricted interfaces are represented as unavailable rather than interpreted as proof that a partition or device does not exist.
- The APK is a diagnostic collector only; it does not install firmware.

---

# OASYS PortCollector v0.3.3

## Fixes and changes
- Fix Android resource linking by referencing the original supplied image in the launcher mipmap resource.
- Preserve the root-verified, read-only module, bus, driver, thermal, power and live telemetry inventory from v0.3.2.
- Correct FDT root-node path formatting so root-level `model` and `compatible` values are extracted correctly.
- Add a synthetic FDT unit test for root-level properties and malformed input.
- Increase the content inset on known older MediaTek/Ulefone devices so the toolbar avoids overlap with the vendor diagnostic overlay. The system overlay itself is not hidden or modified.

## Artwork
- The exact image supplied by the project owner is used for both the README logo and Android launcher icon.
- The same source image is used in both locations, with no redraw or replacement artwork.

## Validation
- Automated unit tests and APK assembly must pass in GitHub Actions before release publication.
- The APK is a debug-signed test build. Physical-device validation with Magisk/KernelSU and the Ulefone Armor 8 vendor kernel is still required.
