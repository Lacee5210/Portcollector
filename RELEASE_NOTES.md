# OASYS PortCollector v0.3.3

## Fixes and changes
- Fix Android resource linking by referencing the existing valid launcher mipmap resource instead of the missing drawable resource.
- Preserve the root-verified, read-only module, bus, driver, thermal, power and live telemetry inventory from v0.3.2.
- Correct FDT root-node path formatting so root-level `model` and `compatible` values are extracted correctly.
- Add a synthetic FDT unit test for root-level properties and malformed input.
- Increase the content inset on known older MediaTek/Ulefone devices so the toolbar avoids overlap with the vendor diagnostic overlay. The system overlay itself is not hidden or modified.

## Artwork
- The original owner-supplied artwork is still pending binary integration into the Android resources and README. This build retains the repository's existing launcher image temporarily; it does not claim that the uploaded original has already been applied.

## Validation
- Automated unit tests and APK assembly must pass in GitHub Actions before release publication.
- The APK is a debug-signed test build. Physical-device validation with Magisk/KernelSU and the Ulefone Armor 8 vendor kernel is still required.
