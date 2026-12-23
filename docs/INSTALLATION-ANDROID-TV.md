# Installing Dmitry Translation on Android TV

The repository builds two separate applications. They are not interchangeable:

- **Dmitry-Translation-TV.apk** — package ID `ru.screenmirror.receiver`. Install this on the television. Its home screen contains QR connection, Settings, and About.
- **Dmitry-Translation-Phone.apk** — package ID `ru.screenmirror.sender`. Install this on the phone. It contains the TV IP field, automatic TV discovery, QR scanning, and Start mirroring controls.

If the TV shows an IP address field, automatic discovery, camera QR scanning, or a Start mirroring button, that is the phone sender app, not the TV receiver. Uninstall that sender package from the TV and install the TV APK instead.

The build artifact contains both APKs with these explicit filenames and a SHA256SUMS.txt file. Never choose an APK based only on the shared launcher title; use the filename and package identity above.
