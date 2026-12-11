# OASYS PortCollector v0.3.2

## Fixes and changes
- Fixed false root-inventory failures caused by optional sysfs reads returning non-zero as the last shell expression.
- Replaced the root-enabled Drivers screen's non-root-only restricted cards with a root-verified live inventory.
- Added loaded modules, registered driver lists, device bindings, modalias values and Device Tree compatible values.
- Added root-readable boot command line, bootconfig and kernel version.
- Added binary FDT read/parse with a live procfs/sysfs Device Tree property fallback.
- Added root-backed GPU, thermal and CPU-frequency telemetry when exposed by the vendor kernel.
- Added more space above the toolbar to keep app content below device-level diagnostic overlays.
- Uses the exact supplied PortCollector image in both README and Android launcher icon; no vector redraw is used.
