# Akkar Flutter

RSS-leser for Android 8 og nyere på ARM64. Flutter viser et lokalt pakket grensesnitt i Android WebView.

[Last ned nyeste APK](https://github.com/slart11/akkar-flutter/releases/latest/download/Akkar-Flutter.apk)

## Personvern

Nye installasjoner starter med tom kildeliste. Importer en OPML-fil lokalt eller legg til kilder manuelt. Kilder, lesehistorikk og automatiske sikkerhetskopier lagres lokalt. En oppdatering av en eksisterende installasjon beholder lokale data. Kildene får forespørsler direkte fra enheten. En valgfri, selvvalgt server for synkronisering og opplesing kan motta abonnementer, innstillinger og lesestatus. Bruk bare en server du stoler på.

Appen spør GitHub om siste publiserte versjon ved oppstart eller retur til appen, normalt maksimalt én gang per 12 timer. Velg Innstillinger → Se etter oppdateringer for manuell kontroll. Forespørselen inneholder ingen abonnementer. Du velger selv om du vil laste ned og installere en oppdatering.

## Bygg

Bruk Flutter 3.50.4, JDK 21 og Android SDK 36. Kjør `npm ci`, `npm run build` og `node privacy.cjs` i web. Kjør så `flutter pub get` og `flutter build apk --release --target-platform android-arm64` i rotmappen.

Endringer på main bygger en ny APK i GitHub Actions. Utgivelsesnummeret er 46 pluss kjøringsnummeret. Signeringsfilen og passordet ligger utenfor kildekoden i Actions-hemmelighetene AKKAR_ANDROID_KEY og AKKAR_ANDROID_PASSWORD. Signering skjer etter kompilering. Oppdateringer må ha samme sertifikat og høyere versjonskode.


## Import fra Android

Velg **Importer OPML** på startsiden eller i sidemenyen for å velge én fil uten ekstra lagringstilgang. Du kan også dele en OPML-fil med Akkar fra en filbehandler.

**Finn OPML på telefonen** søker lokalt etter filnavn som slutter på .opml. På Android 11 og nyere er det valgfritt å gi tilgang til alle filer. Android gir da både lese- og skrivetilgang til delt lagring. Søket leser filnavn og datoer og åpner kun filen du velger. Du kan trekke tilbake tillatelsen i Android-innstillingene etter import. Private appmapper er ikke inkludert. Velg **Velg mappe** i dialogen for et avgrenset søk uten bred tilgang. På eldre Android-versjoner åpnes mappevelgeren direkte.
