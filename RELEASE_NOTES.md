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
