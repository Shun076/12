# Print Capture

Standalone Android app that acts as a Bluetooth (SPP) printer. Install it on a second Android device,
pair the handheld to it, choose it as the printer in CoPilot Rental, and every print job is saved in the app
(viewable as text, exportable/shareable as PDF).

## Get an APK
Open this folder in Android Studio and choose Build > Build APK(s), or use the GitHub Actions workflow.
The workflow builds a debug APK on pushes to `main`; download `app-debug.apk` from the run's
`print-capture-debug-apk` artifact.

## Use
1. Install the APK on the second device (Android 8+). Open it and grant Bluetooth/notification permissions.
2. Tap "Start capturing", then "Make discoverable".
3. If CoPilot Rental only lists known printer names, rename this device in Settings > About > Device name.
4. On the handheld: pair with this device, select it as printer, print.
5. Jobs appear in the list. Open a job to view its text or share it as a PDF. Keep this device plugged in
   and exempt from battery optimization.
