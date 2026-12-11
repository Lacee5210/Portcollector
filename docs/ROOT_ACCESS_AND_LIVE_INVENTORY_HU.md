# Root-ellenőrzés és élő kernel-inventory

## Induláskori root-validálás

A PortCollector az Activity létrejötte után azonnal, háttérszálon futtatja a `su -c id -u` próbát. A fájlrendszerben talált `su` bináris önmagában nem root-bizonyíték. A jogosultságot kizárólag sikeres kilépési kód és pontosan `0` UID kimenet igazolja. A főképernyő a vizsgálat állapotát és eredményét jelzi; a felhasználó később újra próbálhatja.

## Élő driverleltár

Sikeres root után a Driverek és modulok nézet rögzített, csak olvasó shell-lekérdezéssel gyűjti:
- betöltött kernelmodulokat (`/proc/modules`);
- eszközöket és driverkapcsolatokat a platform, I2C, SPI, USB, MMC, PCI, MIPI-DSI, IIO, AMBA, CoreSight, firmware, serio és virtio buszokon;
- regisztrált buszdrivereket és a driverhez tartozó kernelmodul hivatkozást;
- hőzónákat, devfreq/GPU frekvenciát és load értéket, valamint power-supply állapotokat.

A nézet nyolc másodpercenként frissül, amíg előtérben van. Ha az eszköz kernelje nem tesz közzé egy attribútumot, az nem számítható ki találgatással. A root és a sysfs jelenléte önmagában nem bizonyítja, hogy minden hardverkomponenshez van működő driver.

## Biztonsági korlátok

A root parancslista fix és olvasási célú. Nincs nyers blokk-eszköz olvasás, flash, partícióírás, mount, remount vagy firmware-csere. A parancsok kimenete méret- és időkorlátos, a szöveges megjelenítés előtt érzékeny értékek szűrése történik.
