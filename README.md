# Ogar

Ogar Launcher is an Android launcher with folders in the app drawer, widgets and a Claude assistant. The name is Polish for a scent hound.

It is at an early stage: the app drawer works, home screens hold widgets and icons, and the assistant sorts apps and takes commands.

## What works now

The app drawer with folders. It opens from its own icon and runs next to your current launcher. The first matching point decides where an app goes:

1. your manual setting, which automation never touches,
2. a folder rule, meaning words from the app name or its package name,
3. a suggestion you accepted,
4. the list outside folders.

Ogar can suggest folders for apps that have no place yet. You see the whole plan first, can correct it, and can undo it. Suggestions are made on the phone from a built-in list of topics and well-known app names. An app without clear clues stays outside folders. Folders can also be imported from a Nova Launcher backup.

You can also ask Claude to sort the apps, with your own API key. Before every sorting Ogar shows what will be sent, lets you hold back any app, and gives the highest cost. A monthly limit stops requests that could go over it, and a log keeps the exact text of the last 20. The key is encrypted with the Android Keystore.

Claude also takes commands typed in the app search, such as "wake me up at 6:30", "open the app for parcels" or "move these games to a folder". It can open apps, set alarms and timers, show places on the map, search the web, suggest how much of the wallpaper shows through, and prepare calendar events, messages and folder changes for you to confirm. It can also answer questions about your calendar, if you turn on chosen calendars in the Claude settings. The first command asks for consent to what is sent with every command.

The layout and launch counts stay on the phone. Ogar uses the internet only for the requests to Claude that you start.

In the settings you can change the grid, labels, place of the search bar, folder order and the most used row, choose a light or dark look, and let the wallpaper show through the drawer. Folders, icons on the home screens and settings can be saved to a file and restored. Widgets have to be added again on a new phone.

You can also pick the icon shape, icons in system colors (Android 13 or newer) or an installed icon pack in the format used by Nova and most other launchers.

Home screens are being tried out: three pages for widgets, apps and folders, and a dock below them. The search bar above the dock opens Google, or the app search of Ogar with Claude, or can be hidden. Hold a finger to arrange them. Swipe up to open the drawer and down to open the notifications or the search. Icons can show notification dots, if you allow it in the system settings. Test versions from Releases come without the dots, because Play Protect blocks apps from the internet that can listen to notifications. You can choose Ogar as the home app in the settings, or first open the home screens from the drawer menu.

The interface is in English and Polish. English is the default for all other languages. You can pick the language in the system settings for the app (Android 13 or newer).

## Trying it

Test versions are in [Releases](https://github.com/krzysztofgw-pl/ogar-launcher/releases). They need Android 12 or newer, and each one installs as an update of the previous one.

## Building

You need JDK 21 and the Android SDK (platform 37).

```
./gradlew testDebugUnitTest assembleDebug lintDebug
```

The APK is written to `app/build/outputs/apk/debug/`. GitHub Actions runs the same command on every pull request.

## Versions

- The test version uses the ID `com.kgwlabs.ogar.dev`. Builds meant for a phone come from `./gradlew assemblePreview`, which shrinks the app with R8. They are signed with a fixed key taken from `OGAR_DEV_KEYSTORE` and `OGAR_DEV_KEYSTORE_PASSWORD`, and `OGAR_BUILD_NUMBER` sets the growing version number. This way each new build installs as an update.
- The Play Store version uses the ID `com.kgwlabs.ogar` and a separate key.
- No keys are kept in this repository.

## Dependencies

Dependabot checks Gradle libraries and GitHub Actions every Monday. Minor and patch updates come in one pull request. Only stable releases are used. Minor and patch updates merge on their own after the build passes, major ones wait for a review.
