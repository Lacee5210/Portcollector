## OASYS PortCollector v0.2.3

This release closes a remaining binary-cell edge case in the v0.2.2 export path.

- Device Tree binary properties are classified by property semantics (reg, IRQ specifiers, phandles, cell-count fields and common phandle arrays), not by UTF-8 appearance alone.
- Printable-looking binary register/IRQ bytes are forced to exact lowercase hex in the FDT and bus snapshots.
- Raw sysfs Device Tree cell files bypass text redaction and remain byte-for-byte unchanged in the ZIP.
- NUL-terminated strings and string lists continue to be decoded as text and passed through identifier redaction.
- Added a JVM regression using the printable byte sequence 31 32 33 34, plus source-contract checks for both raw ZIP and rendered snapshot paths.

## OASYS PortCollector v0.2.2

This release includes the lossless binary sysfs and Device Tree export required for the next Armor 8 hardware capture.

- Fixed a data-loss bug that could interpret binary Device Tree/sysfs cell arrays as UTF-8 text.
- Binary `reg`, `interrupts`, and related values are now preserved and exported as hex; valid NUL-terminated strings and string lists remain readable.
- The FDT parser now exports up to 64 KiB of each binary property instead of silently limiting values to 128 bytes.
- Added JVM regression tests for binary register cells, IRQ arrays, malformed UTF-8, NUL-terminated strings, and identifier redaction.

## OASYS PortCollector v0.2.1

GitHub release publication for this build.

- Fixed Android 15 / target SDK 35 edge-to-edge layout: system bar and display-cutout insets now protect the toolbar and bottom content.
- Improved toolbar title truncation on narrow displays.
- Driver inventory and porting summary now distinguish inaccessible kernel interfaces from genuinely empty device lists; restricted directories no longer appear as zero devices.
- Added explicit root-export guidance for protected procfs/sysfs data without silently invoking privileged commands.
- Root-approved ZIP collection now also snapshots `/proc/modules`, `/sys/module`, and platform/I2C/SPI/USB/MMC/PCI/MIPI-DSI bus device metadata and driver links.
- Clarified that CPU0 frequency is an instantaneous, dynamically changing clock value.
- Added a kernel-version fallback using the Android runtime system property when proc version is restricted.
- Replaced inert, always-checked collection-category checkboxes with a read-only list.

## OASYS PortCollector v0.2.0

- OASYS sci-fi dashboard with custom launcher icon and live telemetry.
- Real-time CPU and RAM sampling with charts, GPU telemetry where exposed by the vendor kernel, thermal zones, battery, storage, network throughput, uptime and kernel version.
- Dedicated screens for device identity, Device Tree/FDT, kernel drivers and modules, and porting summary.
- Expanded device inventory: per-core CPU topology/frequencies/cache, media codecs, input devices, DRM/display, V4L2/media, MMC/PCI/Serio/virtio/MIPI-DSI buses, devfreq, regulators, network interfaces and firmware file names.
- Extended procfs and root-only kernel memory diagnostics, while keeping partition access read-only and excluding raw partition contents.
- Folder selection and ZIP export using Android Storage Access Framework.
- No INTERNET permission; identifiers and sensitive strings are redacted before export.
