# Release notes

## OASYS PortCollector 0.3.0

- Added startup root validation using `su -c id -u`; only exit code 0 plus exact UID output `0` is accepted.
- Added a persistent root status panel and a manual re-check action.
- Added root-backed live driver inventory with an eight-second refresh loop on the Drivers screen.
- Added registered driver and device binding details for platform, I2C, SPI, USB, MMC, PCI, MIPI-DSI, IIO, AMBA, CoreSight, firmware, serio and virtio buses.
- Added live thermal, devfreq/GPU and power-supply snapshots.
- Expanded archive inventory across IIO, remoteproc, power, LED, RTC, watchdog, powercap, PHY and sensor sysfs classes.
- Changed ZIP export to verify UID 0 strictly.

## PortCollector 0.2.3 inherited

- Lossless Device Tree binary property handling.
- Redaction for hardware identifiers and sensitive strings.
- Root-approved read-only kernel diagnostics.
- Expanded Android hardware and kernel inventory.
