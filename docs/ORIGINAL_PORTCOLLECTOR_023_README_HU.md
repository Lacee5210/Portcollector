# OASYS PortCollector 0.2.3 (Android)

OASYS PortCollector egy univerzális Android diagnosztikai és firmware-portolást előkészítő eszköz. Nem egyetlen készülékhez kötött: általános Android sysfs/procfs, Android framework és (jóváhagyott root esetén) védett kerneladatokat gyűjt.

## OASYS felület és élő monitor

- Sötét, letisztult OASYS sci-fi felület narancs technikai kiemelésekkel, saját alkalmazásikonnal.
- Élő CPU-terhelés és RAM-grafikon.
- GPU-terhelés, amennyiben a gyártói kernel publikál hozzá mérőszámot.
- Hőmérsékleti zónák, akkumulátor töltöttség/hőmérséklet/feszültség.
- Belső tárhely állapota, hálózati RX/TX sebesség, üzemidő és kernelverzió.
- Külön eszközprofil, Device Tree/FDT, driver/modul, portolási összegzés és ZIP export nézetek.
- A monitor az alkalmazás előtérben futása alatt kb. 1,2 másodpercenként frissít. A nem elérhető kerneladatoknál N/A jelenik meg.
- Android 15 / API 35 alatt a státuszsáv, a kivágás és az alsó navigációs sáv biztonságos területeit kezeli; a képernyőcímek nem csúsznak a rendszerikonok alá.
- A driver- és buszleltár különbséget tesz az üres lista és az Android / SELinux által korlátozott hozzáférés között; a korlátozott adat nem jelenik meg hamis 0 értékként.
- A root-only kerneladatok továbbra is kizárólag a felhasználó által jóváhagyott ZIP-exportban kérhetők le.
- A Device Tree cellatömbök (reg, interrupts, interrupt-parent, phandle-listák és kapcsolódó mezők) a tulajdonság neve alapján mindig hexadecimálisak, akkor is, ha a bájtjaik véletlenül nyomtatható UTF-8-nak látszanak; a NUL-lezárt szöveges listák olvashatók maradnak.
- A Device Tree sysfs-export a bináris cellák nyers bájtjait változatlanul őrzi; a buszleltár és az FDT-nézet ugyanazokat az értékeket hex: formában jeleníti meg.

## Exportált adatok

- Build fingerprint, gyártó/modell/board, ABI, Android build és system property-k (érzékeny értékek szűrésével).
- /proc: cpuinfo, stat, meminfo, vmstat, zoneinfo, buddyinfo, diskstats, partitions, mounts, net/dev, route, input/devices, cmdline, modules, softirqs, schedstat, swaps, pressure.
- CPU-magok: topológia, core/cluster/package ID, frekvencia, cache és idle állapotok.
- Device Tree sysfs property-k, feldolgozott FDT, kompatibilitás, reg, interrupts és clock mezők.
- Platform, I2C, SPI, USB, MMC, PCI, Serio, VirtIO és MIPI-DSI eszközleltár, driverkapcsolatok és modalias.
- /sys/class/input, DRM, video4linux, media, sound, graphics, thermal, power, devfreq, regulator, MMC és hálózati statisztikák.
- Betöltött kernelmodulok metaadatai és firmware-fájlnév leltár (a firmware-binárisokat nem csomagolja be).
- Szenzorok, kamerák, elérhető Android feature-ök, media codec képességek és HAL/VINTF szolgáltatások.
- Root módban: iomem, IRQ-k, kernelkonfiguráció, dmesg, kallsyms részlet, kernel memóriazónák és debugfs adatok, ha olvashatók; kiegészül a /proc/modules, /sys/module és a platform/I2C/SPI/USB/MMC/PCI/MIPI-DSI buszok eszköz- és driverleltárával.

## Adatvédelem és biztonság

- Nincs INTERNET permission; nincs hálózati feltöltés.
- A kimenet helyben készül, a mentési mappát a felhasználó választja ki az Android Storage Access Framework segítségével.
- Nincs általános tárhely-hozzáférés, nincs user fájlok bejárása, nincs kamera/mikrofon/telefon permission.
- A root mód opcionális, és gyűjtés előtt külön megerősítést, majd a root-kezelőtől engedélyt kér.
- A root parancsok kizárólag rögzített, olvasási célú lekérdezések; nincs mount/remount, partícióírás, flash, format vagy reboot.
- Nem exportál nyers blokkeszköz-tartalmat, userdata-t, fényképeket, kulcstárakat vagy alkalmazásadatokat.
- Sorozatszámok, IMEI/MEID, MAC-címek és jelszó-/token-/kulcsminták redakciója történik. A nyers FDT helyett az azonosítómezőktől szűrt, feldolgozott fa kerül az archívumba.

## Használat

1. Telepítse az OASYS PortCollector APK-t.
2. Nyissa meg az Élő monitor oldalt az eszköz pillanatnyi adatainak megtekintéséhez.
3. Az Adatgyűjtés / ZIP oldalon válassza ki a mentési mappát.
4. Normál módban root nélkül futtassa; rootolt eszközön engedélyezze a root-only diagnosztikát, ha a kiterjesztett kerneladatokat is kéri.
5. A ZIP-archívum a kiválasztott könyvtárban jelenik meg, és a 00_report/collection_report.txt összefoglalót is tartalmazza.

## Build

Java 17, Android Gradle Plugin 8.7.3, Gradle 8.10.2 és Android SDK 35.
Az android-collector könyvtárból: gradle clean testDebugUnitTest assembleDebug.
APK: app/build/outputs/apk/debug/app-debug.apk.

> A live telemetry és a ZIP-adatok az adott gyártói kernel által publikált interfészektől függnek. Egyes Android-verziók vagy SELinux-házirendek még root mellett is korlátozhatják a hozzáférést. A portoláshoz szükséges bootloader ABI és RAM layout továbbra is külön, bizonyíték-alapú ellenőrzést igényel.
