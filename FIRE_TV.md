# Stremio per Amazon Fire TV Stick Lite (e Android TV)

Questa versione del progetto aggiunge il supporto completo a TV e telecomando (D-pad) senza
rimuovere nulla: su telefoni e tablet l'app si comporta esattamente come prima, perché tutta la
logica TV si attiva solo quando l'app rileva un dispositivo TV (Fire TV, Android/Google TV o
qualunque dispositivo senza touchscreen).

## Cosa è stato modificato

| File | Modifica |
|---|---|
| `app/src/main/AndroidManifest.xml` | `android.software.leanback`, `android.hardware.touchscreen` e `android.hardware.faketouch` dichiarati `required="false"`; categoria `android.intent.category.LEANBACK_LAUNCHER` nella MainActivity; `android:banner` per la home di Fire TV. |
| `app/src/main/res/drawable/tv_banner.xml` | Nuovo banner 160×90 dp (320×180 px) per il launcher TV. |
| `presentation/tv/TvSupport.kt` (nuovo) | Rilevamento TV (`TvDevice`), `LocalIsTvDevice`, `TvFocusIndication` (evidenziazione del focus per tutti i `clickable`), modificatori `tvFocusRing`, `tvFocusScale`, `tvFocusTrap`, `notFocusable`. |
| `presentation/tv/TvNavigationRail.kt` (nuovo) | Barra di navigazione laterale (Cerca, Home, Discover, Library, Settings) usata su TV al posto della bottom bar. |
| `MainActivity.kt` | Su TV: testo scalato del 15% per la visione a distanza (tramite `LocalDensity`, vale anche per dialog e popup) e flag TV fornito a Compose. |
| `StremioMobileApp.kt` | Indicazione di focus TV globale; tasto Indietro: dalle sezioni secondarie torna a Home, su Home serve una doppia pressione per uscire; focus intrappolato nella sovrapposizione in primo piano (ricerca, dettaglio, addon, stream); ripristino del focus sull'elemento di partenza alla chiusura; rail laterale; griglie a 6 colonne; dettaglio/addon limitati a 820 dp di larghezza. |
| `PlayerScreen.kt` | Telecomando nel player: a controlli nascosti ←/→ = −/+ 10 s (durata configurabile nelle impostazioni), OK = play/pausa, ↑/↓/Menu = mostra i controlli; tasti media (Play/Pausa, Avanti veloce, Indietro veloce) sempre attivi; Indietro chiude prima i controlli e poi il player; auto-hide a 5 s su TV; il focus non esce mai dal player. |
| `player/PlayerControls.kt` | Anello di focus su tutti i pulsanti, gli slider e le voci di menu; focus iniziale sul pulsante play/pausa (o su Indietro durante il buffering). |
| `ThemedComponents.kt` | Anello di focus su Button/IconButton/TextButton/Switch/Slider; su TV vengono usati Switch e Slider Material (pilotabili con il D-pad) al posto delle varianti "Liquid Glass" solo touch. Le impostazioni restano identiche. |
| `PosterComponents.kt`, `FeaturedHero.kt` | Poster ingranditi dell'8% quando hanno il focus; il carosello in evidenza non scorre da solo mentre ha il focus. |
| `DetailSheet.kt`, `SettingsPanel.kt`, `AuthFlow.kt` | Anello di focus sugli elementi che non usano l'indicazione standard. |
| `UpdateRepository.kt`, `app/build.gradle.kts` | Repository degli aggiornamenti in-app configurabile (`-PUPDATE_REPOSITORY=utente/repo`), così una build Fire TV non propone di installare la versione upstream per telefoni. `-PTARGET_ABIS=armeabi-v7a` limita la build a una sola architettura. |
| `.gitignore` | Le librerie native precompilate (core Stremio) non sono più escluse dal repository. |
| `app/build.gradle.kts`, `settings.gradle.kts`, `player/` | Solo ExoPlayer: il modulo MPV (`third_party/mpv-android-lib`) non è più una dipendenza né un modulo della build e le sue librerie (`libmpv`, `libplayer`, FFmpeg `libav*`/`libsw*`, ~25 MB) sono escluse dal packaging. Nessun `System.loadLibrary` di MPV: un profilo con player "mpv" usa comunque ExoPlayer. Nelle impostazioni del player non compaiono più "Internal Player" e "ASS subtitles styling" (solo MPV). |
| `MainApplication.kt`, `ExoStreamPlayer.kt`, `MainViewModel.kt` e altri | Ottimizzazioni per 1 GB di RAM: vedi "Memoria e spazio su disco" più sotto. |
| `.github/workflows/firetv-apk.yml` (nuovo) | Workflow GitHub Actions che compila l'APK per Fire TV con lo streaming server nativo incluso. |

### Comandi del telecomando

| Dove | Tasto | Azione |
|---|---|---|
| Ovunque | ↑ ↓ ← → | Sposta il focus (riquadro bianco ben visibile) |
| Ovunque | OK (centrale) | Apre/attiva l'elemento selezionato |
| Board | ← dal bordo sinistro | Entra nella barra laterale |
| Board, sezione ≠ Home | Indietro | Torna a Home |
| Home | Indietro ×2 (entro 2 s) | Esce dall'app |
| Pannelli (dettaglio, stream, ricerca) | Indietro | Chiude il pannello, il focus torna dov'era |
| Player, controlli nascosti | ← / → | −/+ 10 s |
| Player, controlli nascosti | OK | Play/pausa e mostra i controlli |
| Player, controlli nascosti | ↑ / ↓ / Menu | Mostra i controlli |
| Player, controlli visibili | Indietro | Nasconde i controlli (seconda pressione: esce) |
| Player, sulla barra di avanzamento | ← / → | Sposta la posizione mostrata dell'1% della durata; il seek parte al rilascio del tasto (dopo 0,6 s senza altre pressioni) |
| Player, sulla barra di avanzamento | ↑ / ↓ | Sposta il focus sui pulsanti (non cambia la posizione) |
| Player, popup "prossimo episodio" / banner "Try Next Best Stream" | — | Quando compaiono ricevono il focus: OK li attiva |
| Player, popup "prossimo episodio" con il focus | Indietro | Chiude il popup (non esce dal player) |
| Player, menu "More" o dialog audio/sottotitoli/statistiche aperti | — | I controlli non si nascondono da soli |
| Player, statistiche torrent visibili | Indietro | Chiude il pannello statistiche |
| Player | ⏯ ⏪ ⏩ | Play/pausa, −10 s, +10 s |
| Login / Registrazione | Indietro | Torna alla schermata iniziale (non esce dall'app) |
| Login / Registrazione, tastiera | Avanti / Fine | Passa al campo successivo / invia il login |
| Impostazioni, sottomenu | Indietro | Torna al menu principale (Liquid Glass Lab: torna a Interface, come la freccia) |
| Cambio sezione/sottomenu, SEE ALL | — | Il focus va sul primo elemento del nuovo contenuto (se non si è sulla barra laterale) |
| Slider nelle impostazioni | ← / → | ±5% |
| Slider nelle impostazioni | ↑ / ↓ | Sposta il focus (non cambia il valore) |
| Carosello in evidenza | ← / → | Pagina precedente/successiva (← sulla prima pagina entra nella barra laterale) |
| Menu a tendina dei filtri | OK | Si apre con il focus sulla voce selezionata |
| Dialog con testo lungo (privacy) | ↑ / ↓ | Scorre il testo, poi passa ai pulsanti |
| Dialog "Downloading Update" | Indietro / Cancel | Annulla il download |
| Dialog "Streaming Server Error" | Indietro | Chiude il dialog (Exit esce dall'app) |

## Impostazioni su Fire TV

Su TV le impostazioni sono adattate al Fire TV Stick Lite (1 GB di RAM, ~8 GB di spazio, uscita
max 1080p, niente HDR/AV1, niente touch né vibrazione); su telefono non cambia nulla.

| Impostazione | Su TV |
|---|---|
| Torrent Connections Limit | Opzioni 80 / 150 / 200. Al primo avvio viene impostato **200** una sola volta (il default del server è 800); poi vale la scelta dell'utente. |
| Server Cache Size | Opzioni Disattivata / 1 / 2 / 3 GB. Al primo avvio, se la cache del server è illimitata, > 2 GB o > 40% dello spazio libero, viene impostata **2 GB** una sola volta. Si applica al riavvio dell'app (il server la legge solo all'avvio). |
| Seeding | Disattivato una sola volta al primo avvio. |
| Transcoding Profile | Rimossa (anche su telefono): il server Android non transcodifica e non riconosce quei valori. |
| Frame Rate Matching | Disattivato una sola volta al primo avvio. Se attivato cambia solo la frequenza di aggiornamento, mai la risoluzione ("Frame Rate & Resolution" vale come "Frame Rate Only"), e solo verso un multiplo intero dei fps del video (mai p.es. 23,976 → 50 Hz). All'uscita dal player torna la modalità di sistema. |
| Play in Background | Nascosta: su TV il player va sempre in pausa quando l'app passa in background. |
| Hardware Decoding | Nascosta e sempre attiva. |
| Internal Player, ASS subtitles styling | Rimosse (su TV e telefono): la build usa solo ExoPlayer, MPV non è incluso. |
| Preferred Video Quality | Default 1080p, senza l'opzione 4K. |
| Audio Passthrough | Con il passthrough attivo si usano le capacità reali dell'uscita HDMI, così AC3/E-AC3 5.1 arriva intatto al ricevitore. |
| Stile UI / Liquid Glass | Stile classico e effetti statici forzati (il blur non è supportato su API 28); nascoste Global UI Style, Player UI Style, Glass Effects, Glass Transparency, Adaptive Glass Contrast e Liquid Glass Lab. |
| Altre voci nascoste | Keep Screen On, Hide Spoilers, Gamepad Support, Haptic Feedback e intensità, Mobile Data warning, Auto-Start on Boot, Server Foreground Service (la voce "Android Settings" sparisce se resta vuota). |

Valide ovunque: il logout cancella solo la sessione (authKey/email), non le impostazioni locali; il
colore di sfondo dei sottotitoli ha l'opzione "None" (trasparente); "Default Audio Language" mostra
"Default / None" quando non è impostata; i valori fuori elenco (p.es. il default del core per
"Next Video Notification") sono mostrati in secondi o GB; il controllo "stream troppo lento" non
scatta mentre il video è in pausa; "Interface Language" cambia la lingua di cataloghi e sottotitoli,
non quella dei menu dell'app.

## Come ottenere l'APK

Il Fire TV Stick Lite usa Fire OS 7 (Android 9) a 32 bit: serve l'APK **armeabi-v7a**, ed è
l'unico che il workflow Fire TV produce.

> **Importante: le librerie native devono essere nel repository.** L'app non parte (si apre e si
> chiude subito) se nell'APK manca `libstremio_core_kotlin.so`. Si trova in
> `streamio-core-kotlin/stremio-core-kotlin/src/androidMain/jniLibs/`. Il `.gitignore` originale
> escludeva tutte le cartelle `jniLibs`: quello incluso qui è corretto, e il workflow ora si ferma
> con un errore chiaro se una libreria manca dal repository o dall'APK finale (o se nell'APK
> finisce per errore una libreria MPV/FFmpeg).

### Opzione A (consigliata): GitHub Actions, nessun SDK da installare

Lo streaming server per i torrent è una libreria Rust che va compilata con NDK, Rust e vcpkg.
Il workflow incluso fa tutto da solo.

1. Metti il progetto su un tuo repository GitHub (anche privato), in uno dei due modi:
   - **Dallo zip** (contiene già tutti i sorgenti, submodule inclusi):
     ```bash
     cd stremio-android
     git init -b main
     git add -A
     git commit -m "Stremio Android con supporto Fire TV"
     git remote add origin https://github.com/TUO_UTENTE/stremio-firetv.git
     git push -u origin main
     ```
   - **Da un fork** di `pinasu/stremio-android` applicando la patch inclusa nello zip:
     ```bash
     git clone --recurse-submodules https://github.com/TUO_UTENTE/stremio-android.git
     cd stremio-android
     git apply /percorso/FIRE_TV_CHANGES.patch
     git add -A && git commit -m "Fire TV / Android TV support" && git push
     ```
   Il workflow deve trovarsi sul branch predefinito per comparire nella scheda Actions.
2. (Facoltativo ma consigliato) crea una chiave di firma fissa, così i futuri aggiornamenti si
   installano sopra la versione precedente senza perdere i dati:
   ```bash
   keytool -genkeypair -v -keystore firetv.jks -alias firetv -keyalg RSA -keysize 2048 -validity 10000
   base64 -w0 firetv.jks > firetv.jks.b64   # su macOS: base64 -i firetv.jks -o firetv.jks.b64
   ```
   In Settings → Secrets and variables → Actions aggiungi: `ANDROID_RELEASE_KEYSTORE_BASE64`
   (contenuto di `firetv.jks.b64`), `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` (`firetv`),
   `ANDROID_KEY_PASSWORD`. Senza secret il workflow firma con una chiave temporanea.
3. Scheda **Actions** → **Fire TV APK** → **Run workflow**. Dopo 20–40 minuti (la prima volta;
   poi la cache accelera) trovi l'APK negli artifact dell'esecuzione e in **Releases**.
4. Scarica `StremioMobile-vX.Y.Z-armeabi-v7a-release.apk` (è l'unico APK generato).

Per aggiornare un repository già creato: copia il contenuto del nuovo zip sopra la cartella del
repository (sovrascrivendo i file), poi `git add -A`, `git commit` e `git push`.

### Opzione B: build locale con Android Studio

Requisiti: JDK 21, Android Studio aggiornato con Android SDK 37 e NDK `29.0.13846066`.

```bash
cd stremio-android
./gradlew :app:assembleRelease      # Windows: gradlew.bat ...
```

Senza chiave di firma Gradle produce APK *unsigned*, che Fire TV non installa. Firma con le
variabili d'ambiente lette da `app/build.gradle.kts`:

```bash
export ANDROID_KEYSTORE_FILE=/percorso/firetv.jks
export ANDROID_KEYSTORE_PASSWORD=...
export ANDROID_KEY_ALIAS=firetv
export ANDROID_KEY_PASSWORD=...
./gradlew :app:assembleRelease
```

L'APK è in `app/build/outputs/apk/release/` (file con `armeabi-v7a` nel nome). Per generare solo
quello aggiungi `-PTARGET_ABIS=armeabi-v7a` al comando.

In alternativa, per una prova veloce: `./gradlew :app:assembleDebug` (firma di debug automatica,
ma include LeakCanary ed è più pesante sul Fire Stick Lite).

Nota: in una build locale lo streaming server Rust (`libstream_server.so`) non viene compilato
automaticamente. L'app funziona lo stesso (stream HTTP e debrid), ma la riproduzione dei torrent
richiede la libreria: compilala con `./gradlew compileNativeLibs` (servono Rust, `cargo-ndk` e
vcpkg) oppure usa l'opzione A.

## Installazione sul Fire TV Stick Lite (sideload)

1. Sul Fire TV: **Impostazioni → La mia Fire TV → Informazioni**, premi 7 volte sul nome del
   dispositivo per attivare le **Opzioni sviluppatore**.
2. **Impostazioni → La mia Fire TV → Opzioni sviluppatore**: attiva **Debug ADB** e consenti
   le **app da fonti sconosciute** (per l'app che userai per installare, es. Downloader).
3. Installa l'APK in uno dei due modi:
   - **ADB dal computer** (stessa rete Wi-Fi; l'IP è in Impostazioni → La mia Fire TV →
     Informazioni → Rete):
     ```bash
     adb connect 192.168.1.50:5555
     adb install -r StremioMobile-vX.Y.Z-armeabi-v7a-release.apk
     ```
     Al primo collegamento conferma sulla TV la richiesta di debug.
   - **App Downloader** (dall'Appstore Amazon): inserisci il link diretto all'APK (ad es. quello
     della Release su GitHub, se il repository è pubblico) e conferma l'installazione.
4. L'app compare in **App e canali** con il banner Stremio; puoi spostarla nella riga principale.

Se esiste già una versione firmata con un'altra chiave: `adb uninstall com.stremio.mobile` prima
di installare.

## Note per il Fire TV Stick Lite

- Su TV lo stile è sempre **Classic** con effetti statici (vedi "Impostazioni su Fire TV"): su
  Fire OS 7 (Android 9) il blur "Liquid Glass" non esiste e Classic è il più leggero per 1 GB di RAM.
- Il player è solo **ExoPlayer** (decodifica hardware). MPV è stato rimosso da questa build:
  pesava ~25 MB nell'APK e molta RAM in riproduzione.
- Su TV il login con Facebook è nascosto (richiede app/browser). Autenticazione Trakt,
  "Configure" degli addon e i link delle impostazioni mostrano l'indirizzo in un dialog, da
  aprire sul telefono o sul computer (con "Open on this device" si può provare comunque, se è
  installato un browser come Silk). Nessuno di questi pulsanti fa più crashare l'app se manca
  il browser. Il login con email e password funziona direttamente.
- Su TV sono nascosti anche: import di sottotitoli locali (manca il selettore di file), il
  pulsante Mute del player (il volume è della TV) e le icone apri/copia URL dei sottotitoli.
- La disinstallazione di un addon chiede conferma (il focus parte su "Cancel").
- Il campo di ricerca apre la tastiera a schermo di Fire TV; ↑/↓ escono dal campo.

## Memoria e spazio su disco

Il Fire TV Stick Lite ha 1 GB di RAM (400–500 MB liberi per le app) e ~8 GB di spazio:

- **APK**: senza MPV/FFmpeg l'APK scende di circa 25 MB (le librerie native rimaste sono
  `libstremio_core_kotlin.so`, `libstream_server.so` e `libc++_shared.so`).
- **Buffer di ExoPlayer**: al massimo 40 MB in memoria (15–30 s di video; 2,5 s per partire,
  5 s dopo un rebuffering). La dimensione ha la precedenza sul tempo, così uno stream ad alto
  bitrate non fa crescere la memoria.
- **Immagini (Coil)**: cache in memoria al 15% della memoria dell'app, formato RGB_565 per le
  immagini opache, cache su disco di 80 MB (prima 250 MB). Lo sfondo del dettaglio viene
  decodificato al massimo a 1280×720 e quello del carosello a 800×460, non alla dimensione
  originale. Quando il sistema è a corto di memoria o l'app va in background
  (`onTrimMemory`) la cache in memoria delle immagini viene svuotata.
- **Sotto il player**: la board resta in memoria (posizione di scorrimento e focus tornano come
  prima alla chiusura) ma non viene disegnata, e il carosello in evidenza smette di scorrere.
- **Liquid Glass**: i livelli di backdrop vengono creati solo da Android 12 (API 31), dove esiste
  il blur; su Fire OS 7 non occupano memoria.
- **Streaming server**: il servizio non è più "sticky". Se l'app resta in background per 5 minuti
  senza player aperto né stream in caricamento, il server si ferma e libera memoria; riparte da
  solo quando l'app torna in primo piano o quando si apre uno stream.
- **Statistiche torrent**: lette ogni 2 s solo con il pannello statistiche aperto e l'app in
  primo piano; in pausa viene letta una sola istantanea.

## Aggiornamenti in-app, telemetria e sicurezza

- **Updater**: attivo solo se la build riceve `-PUPDATE_REPOSITORY=owner/repo`. Il workflow
  `firetv-apk.yml` usa `pinasu/stremio-firesticklite` (sovrascrivibile con la variabile di
  repository `UPDATE_REPOSITORY`); una build locale senza la proprietà ha l'updater disattivato e
  la sezione "App updates" nascosta. Il controllo automatico avviene all'avvio al massimo una
  volta ogni 24 ore (se l'interruttore è attivo).
- **Release**: il tag deve essere `firetv-vX.Y.Z` con tre componenti numeriche (il workflow si
  ferma altrimenti); l'updater estrae `X.Y.Z` dal tag. Ogni release contiene
  `StremioMobile-vX.Y.Z-SHA256SUMS.txt`: senza il file o senza la riga dell'APK l'aggiornamento
  viene rifiutato, così come un APK con checksum diverso o firmato con una chiave diversa da
  quella dell'app installata. Gli APK scaricati vengono eliminati al successivo avvio.
- Se il permesso "installa app sconosciute" non è concesso: Impostazioni di Fire TV → La mia
  Fire TV → Opzioni sviluppatore → Installa app sconosciute → abilita Stremio.
- **Telemetria disattivata**: Firebase Analytics, Performance e Crashlytics sono disattivati via
  manifest e PostHog non viene inizializzato. Per riattivarli: `-PTELEMETRY_ENABLED=true`.
- **Backup disattivato** (`allowBackup="false"`): la chiave di accesso Stremio non può essere
  estratta con `adb backup`.
- I link `magnet:`, `stremio://` e i file `.torrent` non vengono più associati all'app (non erano
  gestiti).
- Workflow: `release-apk.yml` (APK multi-ABI per telefoni) è stato rimosso, `android-nightly.yml`
  si avvia solo manualmente. Il workflow Fire TV installa l'NDK `29.0.13846066` così che tutte le
  librerie native (incluso `libc++_shared.so`) vengano strippate, e fallisce se una libreria ha
  ancora sezioni di debug.
