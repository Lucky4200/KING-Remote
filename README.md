# KING Remote

Android phone remote app for controlling Windows PCs over a trusted local Wi-Fi network, with optional Android TV control through ADB.

## Windows PC control
- Windows 10/11 64-bit receiver
- Mouse movement, left/right click and scrolling
- Keyboard text and common shortcuts
- Volume, mute and media play/pause
- Lock, sleep, restart and shutdown
- On-demand desktop screenshot preview

Install Python 3.10+ on Windows, open PowerShell in `windows_receiver`, run `python -m pip install -r requirements.txt`, then run `python king_remote_receiver.py`. Enter the PC LAN URL and access token in the Android app. Keep phone and PC on the same private Wi-Fi.

## Optional Android TV control
Install Android SDK Platform Tools and ensure `adb.exe` is on PATH. Enable Wireless Debugging on an Android TV / Google TV and pair it through the app. Android TV ADB control is optional; it is not needed for PC control. Samsung Tizen and LG webOS are not supported by the ADB feature.

## Compatibility
- Android companion app: Android 6.0+ (API 23+)
- PC receiver: Windows 10/11 64-bit, Python 3.10+
- Mac, Linux, ChromeOS and Windows ARM/32-bit are not currently supported by the receiver package
- PC screen preview is a still screenshot on demand, not continuous low-latency video
- Text typing via PyAutoGUI is intended for basic English/ASCII characters

## Security
The receiver can control the PC, including shutdown and restart. Use it only on a trusted private LAN, keep the access token private, and allow Python through Windows Firewall on Private networks only. Never expose port 8765 to the public internet.

## Build
GitHub Actions builds a signed release APK on pushes to `main` or `develop`. Download it from the workflow run's **Artifacts** section.


Android TV setup uses the Windows launcher's automatic ADB installation and the TV Wireless Debugging IP:PORT for manual connection. The pull request CI validates receiver Python syntax and builds/verifies the signed Android APK.
