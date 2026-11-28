# Focus

Minimalistički, zaključani Android: početni ekran s odabranim aplikacijama, browser s pravilima,
DNS filter za cijeli telefon. Postrožiti se može uvijek, a za popuštanje treba prepisati tekst (i po želji čekati).

## Build
```
export JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home
./gradlew assembleDebug        # -> app/build/outputs/apk/debug/app-debug.apk
```

## Instalacija na telefon
1. Postavke → O telefonu → Informacije o softveru → 7× tapni "Broj izrade" (uključuje opcije za programere).
2. Opcije za programere → USB debugging ON. Spoji kabl, na telefonu potvrdi "Allow".
3. Postavke → Računi i sigurnosna kopija → Upravljanje računima → ukloni SVE račune (Samsung, Google…).
   (Device owner se ne može postaviti dok postoji ijedan račun. Poslije ih vratiš.)
4. Na Macu:
   ```
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   adb shell dpm set-device-owner com.fokus.os/.FokusAdmin
   ```
5. Uključi zaštitu od Shortsa (isto se može ručno u Postavke → Pristupačnost → Instalirane usluge):
   ```
   adb shell settings put secure enabled_accessibility_services com.fokus.os/com.fokus.os.ShortsGuardService
   adb shell settings put secure accessibility_enabled 1
   ```
6. Pritisni Home → prođi čarobnjak → Zaključaj.
7. Vrati račune (Google za Play/WhatsApp backup, itd.).
8. Kad je sve namješteno: Focus postavke → "Blokiraj USB debugging".

## Izlaz
Focus postavke → Otključaj → "Deaktiviraj Focus" vraća sve u normalu i uklanja device owner.

## Struktura
- `Policy.kt`: sakrivanje aplikacija, ograničenja, always-on VPN, deaktivacija
- `Rules.kt`: pravila (domena ili domena/putanja), paketi zabrana
- `BrowserActivity.kt`: WebView browser; provjera u shouldOverrideUrlLoading, shouldInterceptRequest i doUpdateVisitedHistory (SPA, npr. YouTube Shorts)
- `DnsVpnService.kt`: lokalni VPN koji hvata samo DNS (NXDOMAIN za zabranjene domene)
- `ShortsGuardService.kt`: accessibility servis, zatvara Shorts u YouTube aplikaciji; ako je ugašen, YouTube se sakrije. ID-eve provjeri sa `scripts/yt_shorts_ids.sh`
- `Bloat.kt`: grupe pozadinskih aplikacija koje se sakrivaju
- `UnlockActivity.kt`: prepisivanje teksta bez lijepljenja + odgoda; otključano 15 min
- `WizardActivity.kt`, `SettingsActivity.kt`, `LauncherActivity.kt`
