# OASYS PortCollector

<p align="center">
  <img src="docs/images/portcollector-logo.svg" alt="OASYS PortCollector – Android hardware discovery and device porting" width="620">
</p>

<p align="center">
  <strong>Android hardverfelderítés • Kernel- és driverleltár • Device Tree • Firmware-portolás</strong>
</p>

**Jelenlegi verzió:** 0.3.1  
**Android:** 6.0+ (API 23+)  
**Application ID:** `hu.oasys.deviceport`  
**Cél:** általános Android-eszközök hardver- és kerneladatainak összegyűjtése ROM-, UEFI- és Linux-kernelportoláshoz.

## Mi a PortCollector?

Az OASYS PortCollector olyan Android diagnosztikai alkalmazás, amely egy telefon hardveres felépítéséről, az aktív Device Tree-ről, a kernelmodulokról, az eszközbuszokról és a működő driverekről készít áttekintést. A cél az, hogy a portolást megelőző adatgyűjtés ne egyetlen készülékhez legyen kötve: a program más Android-eszközökön is használható, és az elérhető adatokat egységes portprofilba rendezi.

A PortCollector nem módosítja a készülék firmware-ét. Diagnosztikai és adatgyűjtő eszköz; a ZIP-exportot a felhasználó által kiválasztott mappába menti.

## Fő funkciók

### Élő rendszerfigyelő
- CPU-terhelés és CPU-órajel.
- RAM-használat és memóriaadatok.
- GPU-terhelés, amennyiben a gyártói kernel publikál hozzá mérőértéket.
- Hőmérsékleti zónák, akkumulátor-hőmérséklet, töltöttség és feszültség.
- Belső tárhely, hálózati forgalom és rendszer-üzemidő.
- A normál telemetria körülbelül 1,2 másodpercenként frissül.

### Root és kerneladatok
Az alkalmazás induláskor ellenőrzi a root-hozzáférést a `su -c id -u` paranccsal. A root állapotot csak a sikeres parancs és a pontosan `0` UID igazolja. Az `su` fájl puszta jelenléte nem elegendő.

Sikeres root-jóváhagyás után a Driverek és modulok képernyőn bővített, élő leltár kérhető le:
- betöltött kernelmodulok (`/proc/modules`);
- regisztrált buszdriverek és driverhez tartozó kernelmodulok;
- eszköz–driver kapcsolatok és nem kötött (UNBOUND) eszközök;
- modalias és Device Tree `compatible` értékek;
- platform, I2C, SPI, USB, MMC, PCI, MIPI-DSI, IIO, AMBA, CoreSight, firmware, serio és virtio buszok;
- hőzónák, devfreq/GPU és power-supply állapotok.

A privilegizált driverleltár a Driverek képernyő előterében nyolc másodpercenként frissül. Az egyes adatok elérhetősége a kernel, az Android-verzió és a SELinux-házirend függvénye.

### Hardver- és firmware-portolási adatok
- Eszközazonosító és Android build-információk.
- SoC-, board-, CPU-topológia- és frekvenciaadatok.
- Aktív Device Tree/FDT és bináris cellatulajdonságok.
- Buszok, driverek, modulok és firmware-fájlnevek.
- Szenzorok, kamerák, média-codecek, kijelző- és bemeneti eszközök.
- Thermal, power, regulator, devfreq és tárolóadatok.
- HAL/VINTF szolgáltatások és rendszerkomponensek.

### Portprofil export
A ZIP-export a kiválasztott könyvtárba menti a készülék adatait. A csomag tartalmazza a gyűjtési jelentést és a hozzáférési korlátozások felsorolását is. A nyers blokkpartíciók tartalma nem kerül bele.

## Felhasználói útmutató

### 1. Telepítés és első indítás
1. Töltsd le a legfrissebb APK-t a [GitHub Releases](https://github.com/Lacee5210/Portcollector/releases) oldalról.
2. Telepítsd az APK-t. A telepítéshez szükség lehet az adott fájlkezelő vagy böngésző „Ismeretlen alkalmazások telepítése” engedélyére.
3. Indítsd el az **OASYS PortCollector** alkalmazást.
4. Az alkalmazás induláskor ellenőrzi a rootot. Rootolt készüléken a Magisk, KernelSU vagy más rootkezelő megjelenítheti a saját engedélykérő ablakát.

### 2. Root-hozzáférés beállítása
- Ha megjelenik a rootkezelő kérdése, engedélyezd a PortCollector számára a root-hozzáférést.
- A főképernyőn a **ROOT: ENGEDÉLYEZVE / UID 0** állapot jelzi a sikeres ellenőrzést.
- Ha elutasítottad a kérést, vagy a rootkezelő még nem adott engedélyt, állítsd be a jogosultságot a rootkezelő alkalmazásban, majd használd a **ROOT-ELLENŐRZÉS / ÚJRA** gombot.
- Root nélkül is használhatók az alkalmazásszintű telemetriai és hardverinformációs funkciók. A védett kerneladatok ilyenkor korlátozottak lehetnek.

### 3. Élő adatok megtekintése
- Nyisd meg az **Élő rendszer monitor** oldalt a CPU, RAM, GPU, hőmérséklet, akkumulátor, tárhely és hálózat figyeléséhez.
- Az **Eszköz információk** oldal a build-, SoC-, CPU- és memóriainformációkat mutatja.
- A **Device Tree / FDT** oldal az aktív kernel által átadott eszközfát jeleníti meg.
- A **Driverek és modulok** oldalon ellenőrizd a betöltött modulokat, a buszeszközöket és a driverkapcsolatokat. Root esetén az élő, privilegizált leltár automatikusan frissül.

### 4. Teljes portprofil készítése
1. Nyisd meg az **Adatgyűjtés / ZIP** oldalt.
2. Válaszd ki a mentési könyvtárat az Android dokumentumválasztójával.
3. Döntsd el, hogy kérsz-e root-only adatokat. Root esetén az alkalmazás export előtt ismét ellenőrzi a UID 0 jogosultságot.
4. Indítsd el az adatgyűjtést, és várd meg a sikeres befejezés visszajelzését.
5. A létrejövő `OASYS_PortProfile_*.zip` csomagot oszd meg a firmware-/kernelportolási munkához. A `00_report/collection_report.txt` fájl összefoglalja a gyűjtött és kihagyott adatokat.

## Hibaelhárítás

| Jelenség | Teendő |
|---|---|
| A root állapota „nem elérhető” | Ellenőrizd a rootkezelőben az alkalmazás jogosultságát, majd futtasd újra a root-ellenőrzést. |
| A driverek listája korlátozott | Ellenőrizd a root-hozzáférést. Egyes kernel- és SELinux-beállítások root mellett is elrejthetnek sysfs/procfs adatokat. |
| A GPU-terhelés N/A | A gyártói kernel nem feltétlenül tesz közzé általános GPU-terhelési attribútumot. |
| Egy busz vagy komponens nem jelenik meg | Lehet, hogy az eszköz nem rendelkezik az adott komponenssel, vagy a kernel nem publikálja a hozzá tartozó interfészt. |
| Az export megszakad | Ellenőrizd, hogy a kiválasztott célmappa írható-e, majd próbáld újra. |

## Adatvédelem és biztonság

- Nincs hálózati feltöltés, az alkalmazás nem kér INTERNET engedélyt.
- A root-lekérdezések rögzített, korlátozott idejű, csak olvasási célú parancsok.
- Nincs partícióírás, flash, formázás, mount/remount vagy reboot.
- A program nem olvas nyers blokkpartíciókat, userdata-t, fényképeket, alkalmazásadatokat vagy kulcstárakat.
- A sorozatszámok, IMEI/MEID, MAC-címek és titoknak minősülő karakterláncok redakciója az exportban megtörténik.

## Buildelés fejlesztőknek

- JDK 17
- Android SDK Platform 35 és Build Tools 35.0.0
- Gradle 8.10.2

```bash
gradle clean testDebugUnitTest assembleDebug
```

A debug APK helye: `app/build/outputs/apk/debug/app-debug.apk`.

A GitHub Actions automatikusan lefuttatja az egységteszteket és elkészíti a debug APK-t. A CI-siker nem helyettesíti a fizikai eszközön végzett Magisk/KernelSU, SELinux és OEM-kernel tesztelést.

## Közreműködés és hibajelentés

A forrás és a fejlesztés a [Lacee5210/Portcollector](https://github.com/Lacee5210/Portcollector) repositoryban található. Hibajelentésnél add meg az Android-verziót, a kernelverziót, a SoC/board nevét és – személyes azonosítók nélküli – PortCollector ZIP-profilt.
