# Haalbaarheidsanalyse: Auracast Auto Connect

Stand: december 2026. Doelplatform: Pixel 9 Pro, Android 16/17 (API 36/37), geen root.

Legenda: **[BEWEZEN]** = gecontroleerd in de broncode van Android (AOSP) of in de publieke SDK.
**[AANNAME]** = waarschijnlijk, maar moet op jouw Pixel getest worden.

## 1. Kan een gewone app zelf `addSource()` aanroepen?

Nee.

- **[BEWEZEN]** `BluetoothLeBroadcastAssistant` is in AOSP `main` als geheel `@SystemApi` gemarkeerd. `startSearchingForSources()` vereist `BLUETOOTH_SCAN` **en** `BLUETOOTH_PRIVILEGED`. Die laatste permissie krijgt alleen een systeem-/privileged app.
- **[BEWEZEN]** De klasse staat niet in de publieke `android.jar` van API 37.2 (gecontroleerd met `javap`). Een gewone app kan er dus niet tegen compileren.
- Reflectie of verborgen API's zouden óók op `BLUETOOTH_PRIVILEGED` stuklopen. Bovendien heb je gevraagd dat niet te doen.

## 2. Kan de app zelf BASS (0x184F) via GATT op de koptelefoon beschrijven?

Ik heb dit **niet** kunnen bewijzen of uitsluiten.

- **[AANNAME]** Technisch kan een app met `connectGatt()` naar de koptelefoon de *Broadcast Audio Scan Service* beschrijven ("Add Source"-opcode). Er zijn wel drie risico's:
  1. De Bluetooth-stack van Android is zelf al BASS-client van die koptelefoon. Twee clients tegelijk kan conflicten geven.
  2. Android kan GATT-toegang tot services die de stack zelf beheert afschermen. Dat heb ik niet hard kunnen verifiëren.
  3. Zonder PAST moet de koptelefoon de periodic advertising zelf vinden. Niet elke koptelefoon doet dat.
- Dit is een kandidaat voor een latere `ExternalBleAuracastController`, als experiment. Het is niet de basis.

## 3. Wat wél kan: de eigen Auracast-dialoog van Instellingen gebruiken

Dit is de belangrijkste vondst, en die maakt de aanpak veel robuuster dan door menu's navigeren.

- **[BEWEZEN in AOSP]** De app Instellingen heeft een *exported* activity zonder permissie: `AudioStreamConfirmDialogActivity`, met intent-action `android.settings.AUDIO_STREAM_DIALOG`. Android gebruikt dezelfde activity als je een Auracast-QR-code met de camera scant.
- **[BEWEZEN in AOSP]** Als extra `key_broadcast_metadata` neemt hij de Auracast-URI uit de QR-code: `BLUETOOTH:UUID:184F;BN:<base64 naam>;AT:..;AD:..;BI:..;AS:..;PI:..;;`. Alleen `BN` (de naam) is verplicht.
- **[BEWEZEN in AOSP]** De dialoog toont "Naar audiostream luisteren", de naam van de uitzending en de knoppen [Annuleren] [Luisteren]. Na "Luisteren" opent Instellingen de pagina Audiostreams, wacht tot de bron gevonden is en roept zelf `addSource()` aan, als systeem-app.
- **[BEWEZEN]** De gegevens voor die URI kan een gewone app zelf verzamelen met een korte BLE-scan via de publieke API: service data `0x1852` (Broadcast_ID), `0x1856` (Public Broadcast) en AD-type `0x30` (naam), plus `ScanResult.getAdvertisingSid()`, `getPeriodicAdvertisingInterval()` en `BluetoothDevice.getAddressType()`.
- **[AANNAME]** De Pixel-build van Instellingen gedraagt zich hierin gelijk aan AOSP: dezelfde action, extra, view-id's en teksten. Dit is test 3 in het testplan. Die test doe je met één `adb`-commando, nog vóór de app iets automatiseert.

De AccessibilityService hoeft daardoor maar **één** knop in te drukken. Daarbij controleert hij eerst dat de dialoog over jouw uitzending gaat. Daarna leest hij de status "Nu luisteren" af. Er komen geen coördinaten aan te pas en geen navigatie door vijf schermen.

Als terugvaloptie (niet gebouwd) kan een tweede controller via toegankelijkheid de route volgen: Instellingen > Verbonden apparaten > Verbindingsvoorkeuren > Audio delen > Een audiostream zoeken > uitzending aantikken. Die bouwen we alleen als test 3 faalt.

## 4. AccessibilityService: beperkingen

| Onderwerp | Status |
|---|---|
| Activity starten terwijl de app op de achtergrond staat (fase 3) | **[BEWEZEN, Android-docs]** Een app met een door het systeem gebonden AccessibilityService valt onder de uitzonderingen op de beperking voor het starten van activities vanaf de achtergrond. |
| Vergrendeld scherm | **[BEWEZEN]** Instellingen opent niet boven het vergrendelscherm. In v1 moet de telefoon dus ontgrendeld zijn, zoals je al aangaf. |
| "Beperkte instellingen" (Android 13+) | **[AANNAME]** Installeer je via Android Studio/adb, dan kun je de service gewoon aanzetten. Bij een APK uit een browser of bestandsbeheer moet je eerst App-info > ⋮ > *Beperkte instellingen toestaan*. |
| Service stopt na een app-update of crash | **[BEWEZEN]** Na het opnieuw installeren moet je de service soms opnieuw aanzetten. De app laat dit zien in "Instellen". |
| Google Play | **[AANNAME]** Play staat AccessibilityService voor niet-toegankelijkheidsdoelen alleen toe met een declaratie en een opvallende uitleg, en beoordeelt dat streng. Voor eigen gebruik (sideload) speelt dit niet. Voor publicatie moet je het beleid apart toetsen. |
| Batterij | De service krijgt alleen events van `com.android.settings` en doet niets tussen koppelacties door. Er is geen achtergrondscan. De BLE-scan draait alleen 15 s, op jouw verzoek. |

## 5. Meerdere koptelefoons (fase 4): het belangrijkste open risico

- **[BEWEZEN in AOSP]** Instellingen kiest zelf welke koptelefoon(s) de bron krijgen. Buiten de modus "audio delen" is dat één apparaat: het eerste via LE Audio verbonden apparaat, met de leden van zijn set (beide oordopjes). Onze app kan dat niet sturen.
- **[AANNAME]** Is koptelefoon A al aan het luisteren en verbindt daarna B, dan kiest Instellingen mogelijk opnieuw A in plaats van B. Testen met twee koptelefoons geeft uitsluitsel. Mogelijke uitwegen zijn: A na het koppelen loskoppelen (de audio loopt door, zoals je zelf zag toen je Bluetooth uitzette), of de koppelacties strikt na elkaar uitvoeren.

## 6. Hoe weten we dat het gelukt is?

- **[BEWEZEN]** Een gewone app kan de BASS-ontvangstatus van de koptelefoon niet uitlezen (`getAllSources()` is ook `@SystemApi`).
- Daarom gebruiken we de status die Instellingen zelf toont ("Nu luisteren" / "Listening now"). De app maakt onderscheid tussen *gelukt*, *niet bevestigd* (time-out) en *mislukt* (met de foutmelding van Instellingen).

## 7. Mijn feedback op het plan

- De gelaagde architectuur met `AuracastConnectionController` is precies goed. Die heb ik zo gebouwd.
- Ik wijk op één punt af van je plan: niet door de menu's navigeren, maar via de QR-/dialoog-ingang van Instellingen. Dat is één tik in plaats van vijf schermen, met een veel kleiner risico op breuk bij een Android-update.
- De voorkeursuitzending sla ik op als Auracast-URI. Die kun je ook delen, back-uppen of zelf in een QR-code zetten.
- Voor fase 3 is geen aparte achtergronddienst nodig: de AccessibilityService draait toch al. Een dynamische receiver op `BluetoothLeAudio.ACTION_LE_AUDIO_CONNECTION_STATE_CHANGED` (publiek) is genoeg. `HeadsetRepository` levert die gebeurtenis al aan.
- Een Quick Settings-tegel (fase 5) is eenvoudig, omdat hij dezelfde `JoinCoordinator` aanroept.
