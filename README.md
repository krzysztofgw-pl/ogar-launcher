# Ogar

Ogar Launcher: launcher na Androida z folderami na liście aplikacji, widgetami i asystentem Claude.

## Budowanie

Potrzebne są JDK 21 i Android SDK (platforma 37).

```
./gradlew assembleDebug lintDebug
```

Plik APK powstaje w `app/build/outputs/apk/debug/`. GitHub sprawdza po każdej zmianie, czy aplikacja się buduje.

## Wersje

- Wersja testowa ma identyfikator `com.kgwlabs.ogar.dev`. Wersje do instalowania na telefonie podpisuje stały klucz ze zmiennych `OGAR_DEV_KEYSTORE` i `OGAR_DEV_KEYSTORE_PASSWORD`, a rosnący numer podaje `OGAR_BUILD_NUMBER`. Dzięki temu każda kolejna instaluje się jako aktualizacja.
- Wersja do Sklepu Play ma identyfikator `com.kgwlabs.ogar` i osobny klucz.
- Żaden klucz nie leży w repozytorium.
