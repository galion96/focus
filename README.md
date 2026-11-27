# Fokus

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
5. Pritisni Home → prođi čarobnjak → Zaključaj.
6. Vrati račune (Google za Play/WhatsApp backup, itd.).
7. Kad je sve namješteno: Fokus postavke → "Blokiraj USB debugging".

## Izlaz
Fokus postavke → Otključaj → "Deaktiviraj Fokus" vraća sve u normalu i uklanja device owner.

## Struktura
- `Policy.kt`: sakrivanje aplikacija, ograničenja, always-on VPN, deaktivacija
- `Rules.kt`: pravila (domena ili domena/putanja), paketi zabrana
- `BrowserActivity.kt`: WebView browser; provjera u shouldOverrideUrlLoading, shouldInterceptRequest i doUpdateVisitedHistory (SPA, npr. YouTube Shorts)
- `DnsVpnService.kt`: lokalni VPN koji hvata samo DNS (NXDOMAIN za zabranjene domene)
- `UnlockActivity.kt`: prepisivanje teksta bez lijepljenja + odgoda; otključano 15 min
- `WizardActivity.kt`, `SettingsActivity.kt`, `LauncherActivity.kt`
