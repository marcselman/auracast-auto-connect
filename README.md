# Auracast Auto Connect

Android-app (Kotlin, Jetpack Compose) die een goedgekeurde LE Audio-koptelefoon met één druk op de knop laat deelnemen aan een vooraf gekozen Auracast-uitzending. Je hebt er geen root, verborgen API's of Tasker voor nodig.

Lees eerst [docs/HAALBAARHEID.md](docs/HAALBAARHEID.md): daarin staat waarom de app werkt zoals hij werkt, en wat bewezen is en wat nog getest moet worden.

## Status

| Fase | Inhoud | Status |
|---|---|---|
| 1 | Project, permissies, apparatenlijst, whitelist, handmatige trigger | gebouwd |
| 2 | AccessibilityService, uitzending kiezen, koppelen, bevestigen, loggen | **werkt op Pixel 9 Pro** (15-12-2026); bevestiging aangepast in v0.2 |
| 3 | Automatisch bij verbinden | gebouwd in v0.3, **test 7 op toestel** |
| 4-5 | Meerdere koptelefoons, tegel, Silent Cinema | nog niet |

## Hoe het werkt

1. Op het tabblad **Uitzending** doet de app een korte BLE-scan (15 s) en vindt hij de JBL Smart Tx. Uit de advertenties bouwt hij een Auracast-URI (`BLUETOOTH:UUID:184F;BN:...;;`). Die wordt je voorkeursuitzending.
2. Je zet de Sony op de whitelist.
3. **Nu aan uitzending koppelen** start de `JoinCoordinator`. Die controleert de whitelist, de voorkeursuitzending, of de koptelefoon via LE Audio verbonden is en of er al een poging loopt.
4. `AccessibilityAuracastController` opent de Auracast-dialoog van Instellingen (`android.settings.AUDIO_STREAM_DIALOG`, dezelfde ingang als de QR-scanner). Hij controleert dat de dialoog jouw uitzending noemt, tikt op **Luisteren** en wacht tot Instellingen **Nu luisteren** toont.
5. Instellingen voegt de bron zelf toe aan de koptelefoon. De audio gaat rechtstreeks van de JBL naar de koptelefoon, niet via de telefoon.

## Architectuur

```
ui/                 Compose-schermen + MainViewModel (MVVM)
bluetooth/          HeadsetRepository: gekoppelde/verbonden apparaten, LE Audio-status, events
broadcast/          AuracastBroadcast, BroadcastScanner (BLE), BroadcastQrCodec, AdvertisementParser
data/               SettingsRepository (DataStore): whitelist, voorkeursuitzending, schakelaars
auracast/           AuracastConnectionController (interface) + AccessibilityAuracastController
accessibility/      AuracastAccessibilityService (dun), SettingsUiDriver, SettingsUiStrings
automation/         JoinCoordinator: regels, serialisatie (Mutex), cooldown, status per apparaat
log/                EventLog: UI + logcat (tag AuracastAuto) + bestand
```

Een andere koppelmethode (`NativeAuracastController`, `ExternalBleAuracastController`) is één nieuwe klasse plus één regel in `AppContainer`.

## Bouwen en op je Pixel 9 Pro zetten

Vereisten: een recente Android Studio (met Android Gradle Plugin 9.5) en Android SDK Platform **37.2**. Studio vraagt zelf om die te installeren. Het project gebruikt Gradle 9.9.4 via de wrapper.

1. **Telefoon klaarmaken:** Instellingen > Over de telefoon > 7x op *Buildnummer* tikken. Zet daarna onder Systeem > Ontwikkelaarsopties *USB-foutopsporing* aan (of *Draadloze foutopsporing*).
2. **Project openen:** in Android Studio *File > Open* en kies de map `AuracastAutoConnect`. Wacht tot de Gradle-sync klaar is.
3. **Installeren:** sluit de Pixel aan, kies hem bovenin als apparaat en druk op **Run ▶**. Vanaf de command line kan het ook: `./gradlew installDebug`.
4. **Android-versie controleren:** `adb shell getprop ro.build.version.release` en `adb shell getprop ro.build.version.sdk`.

## Testplan met de Sony WH-CH530 en JBL Smart Tx

Voer de tests in volgorde uit. Lukt een stap niet, stuur me dan het **Logboek** (tab Logboek > Delen) en waar gevraagd de uitvoer van `adb`.

### Test 1: Apparaten en whitelist
1. Open de app en geef de Bluetooth-toestemming.
2. Zet de Sony aan zodat hij met de Pixel verbindt.
3. Verwacht: de Sony staat in de lijst als **Verbonden via LE Audio** met **LE Audio, Auracast-ontvanger (BASS)**.
   - Staat er *klassiek*? Zet dan in Android onder Verbonden apparaten > Sony > *LE Audio* aan.
4. Zet de whitelist-schakelaar aan.

### Test 2: JBL vinden
1. Zet de tv en de JBL aan. Open tab **Uitzending** en kies **Zoeken**.
2. Verwacht: binnen 15 s verschijnt de JBL met naam en ID. Tik erop en kies **Instellen**. Vraagt hij om een wachtwoord, dan is de uitzending versleuteld: vul de code in.
3. Kopieer de URI die verschijnt (lang indrukken) voor test 3.

### Test 3: De kernaanname, zonder app-automatisering
Dit bewijst dat de dialoog-ingang op jouw Pixel bestaat. Doe dit met de Sony verbonden, en **nog zonder** de toegankelijkheidsservice:

```bash
adb shell am start -a android.settings.AUDIO_STREAM_DIALOG -p com.android.settings \
  --es key_broadcast_metadata "'BLUETOOTH:UUID:184F;BN:...;;'"
```

(Plak je eigen URI tussen de enkele aanhalingstekens.)

Verwacht: de dialoog "Naar audiostream luisteren" met de JBL-naam. Tik zelf op **Luisteren**. Hoor je het tv-geluid, dan is de kern bewezen.

Stuur me in ieder geval een UI-dump van die dialoog:
```bash
adb shell uiautomator dump /sdcard/dialoog.xml && adb pull /sdcard/dialoog.xml
```
En na "Luisteren" ook een dump van de pagina Audiostreams (`audiostreams.xml`, hetzelfde commando). Daarmee controleer ik de view-id's en teksten.

### Test 4: Toegankelijkheidsservice aanzetten
Ga naar Instellingen > Toegankelijkheid > Gedownloade apps > **Auracast Auto Connect** > aan. In de app staat "Toegankelijkheidsservice aan" dan op ✓.

### Test 5: Het eerste doel, koppelen met één knop
1. Haal de Sony eerst uit de uitzending: koptelefoon uit en weer aan.
2. Druk in de app op **Nu aan uitzending koppelen**.
3. Verwacht: Instellingen opent kort, tikt zelf op Luisteren, de JBL-regel gaat van "Verbinden…" naar de programma-info (bij jou "PBP DEMO") en de app springt terug. Het logboek toont stap 1-3 en eindigt met een groene regel. Je hoort tv-geluid.

### Test 6: Randgevallen
- Druk nog een keer op de knop terwijl de koptelefoon al luistert. Verwacht: gelukt, zonder dubbele bron.
- Zet de JBL uit en druk op de knop. Verwacht: na ~25 s "niet bevestigd" of een melding van Instellingen, en geen crash.
- Zet de Sony uit de whitelist. Verwacht: de knop verdwijnt.

### Test 7: Automatisch koppelen (fase 3)
1. Zet in de app **Automatisch verbinden** aan. Controleer dat de toegankelijkheidsservice aan staat.
2. Sluit de app (veeg hem weg uit Recent). De service houdt hem op de achtergrond actief.
3. Ontgrendel de Pixel en zet de Sony uit en weer aan.
4. Verwacht: ~3 s na het verbinden opent Instellingen vanzelf, de Sony gaat luisteren en de app komt naar voren. In het logboek staat "Automatisch: ... → 'JBL Smart Tx'" met een groene regel.
5. Variant: zet de Sony aan terwijl de Pixel **vergrendeld** is en ontgrendel binnen 5 minuten. Verwacht: koppelen direct na het ontgrendelen.
6. Variant: zet de Sony binnen 15 s twee keer aan en uit. Verwacht: geen dubbele of gelijktijdige pogingen (logboek: "overgeslagen" of "er loopt al een koppelactie").

### Test 8: Koppelen afschermen
1. Laat **Koppelen afschermen** en **Na koppelen terug naar vorig scherm** aan (standaard).
2. Open een willekeurige app, bv. Chrome, en druk in de app op de knop, of laat de automatische koppeling lopen.
3. Verwacht: ~2 s een effen scherm "WH-CH530 Mint koppelen aan JBL Smart Tx…", daarna ben je terug in de vorige app of op het startscherm, en de Sony speelt.
4. Lukt het niet, dan verdwijnt de laag en blijft Instellingen zichtbaar met de foutmelding. Tik op de laag om hem direct weg te halen.

Live meekijken tijdens tests:
```bash
adb logcat -s AuracastAuto AudioStreamConfirmDialog AudioStreamConfirmDialogActivity \
  AudioStreamsProgressCategoryController AudioStreamsHelper BtLeBroadcastMetadataExt
```

## Bevindingen op de Pixel 9 Pro (v0.2)

- De dialoog-ingang werkt: na "Luisteren" doet Instellingen zelf `addSource()` op de Sony.
- De dialoog is op de Pixel een standaard AlertDialog (`android:id/button1` = Luisteren), niet de AOSP-`right_button`.
- Een spelende stream toont op de Pixel **niet** "Nu luisteren", maar de programma-info van de zender ("PBP DEMO"). De app beschouwt de stream daarom als actief bij een samenvatting die geen tussenstand ("Verbinden…", "Onderbroken door host") en geen foutmelding is, en die 1,5 s stabiel blijft. *Aanname:* een niet-verbonden stream toont in deze flow nooit stabiel zijn programma-info.

## Bekende beperkingen

- De telefoon moet ontgrendeld zijn.
- Teksten en view-id's van Instellingen komen uit AOSP (Engels + Nederlands). Wijkt de Pixel af, dan pas je `SettingsUiStrings` aan.
- Met meerdere verbonden LE Audio-koptelefoons kiest Instellingen zelf het doel (zie haalbaarheid §5).
