# TV release checklist

Automated source checks:
- Receiver package ID is `ru.screenmirror.receiver`; sender is `ru.screenmirror.sender`.
- Receiver launcher uses the Leanback category and the cosmic TV banner resource.
- Main TV menu has visible D-pad focus feedback and selects the first action on launch.
- Snowfall is non-clickable, non-focusable, inaccessible to accessibility focus, and limited to ten dots at 12 fps.
- During mirroring, the video surface remains in the central viewport and snowfall remains in the side bands.
- Notification panel retains delete and clear-all actions.

Manual device acceptance still required:
- Install only `Dmitry-Translation-TV.apk` on Android TV and `Dmitry-Translation-Phone.apk` on the phone.
- Navigate QR, Settings and About with the TV remote; confirm the selected button is visibly highlighted.
- Open and close each dialog repeatedly; confirm no activity exits unexpectedly.
- Confirm QR is displayed on TV and scanned from the phone.
- Start mirroring; confirm video remains unobstructed, side panels work, and notifications remain available.
- Confirm snowfall does not cause perceptible frame drops on the target TV.
- Compare the launcher tile and all screens against `assets/menu_reference.png`.

A successful build does not claim these manual checks have passed.
