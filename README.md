# Print Capture

Standalone Android app that acts as a Bluetooth (SPP) printer. Install it on a second Android device,
pair the handheld to it, choose it as the printer in CoPilot Rental, and every print job is saved in the app
(viewable as text, exportable/shareable as PDF).

## Get an APK (pick one)
A) Android Studio: File > Open this folder, let it sync, Build > Build APK(s). Output: app/build/outputs/apk/debug/app-debug.apk
B) No Android Studio: push this folder to a GitHub repo. The included workflow (.github/workflows/build.yml)
   builds the APK; download it from the Actions run's Artifacts.

## Use
1. Install the APK on the second device (Android 8+). Open it, grant Bluetooth/notification permissions.
2. Tap "Start capturing", then "Make discoverable".
3. If CoPilot Rental only lists known printer names, rename this device in Settings > About > Device name.
4. On the handheld: pair with this device, select it as printer, print.
5. Jobs appear in the list. Keep this device plugged in and exempt from battery optimization.
