# KING Remote

Android phone remote for Android TV using a Windows PC as an ADB bridge. No permanent receiver APK is installed on the TV.

## Implemented in the current bridge
- Authenticated phone-to-PC connection using a private access token
- ADB Wireless Debugging pairing endpoint (`/pair`) using the TV pairing IP, port and numeric code
- ADB mDNS discovery endpoint (`/discover`) for Wireless Debugging pairing/connect services
- ADB network connection endpoint (`/connect`) and connected-device list (`/devices`)
- Remote key events and screenshot capture
- Python syntax validation and Android debug APK CI build

## Setup
1. Install Android SDK Platform Tools on a Windows 10/11 PC and ensure `adb` is on PATH.
2. Put the PC and Android TV on the same private Wi-Fi/LAN.
3. On TV open Developer options → Wireless debugging. Keep this screen open to read the pairing port and code.
4. Run `python windows_receiver/king_remote_receiver.py` from PowerShell.
5. Enter the PC LAN URL and token in KING Remote. The PC receiver must remain running.
6. Use TV Wireless debugging's pairing dialog values with the app/bridge. After pairing, connect using the separate connect port shown by the TV.
7. Confirm `adb devices` reports the TV as `device`.

## API
All endpoints require `X-KING-Token`.
- GET `/health` or `/devices` — ADB status and connected devices
- GET `/discover` — ADB mDNS pairing/connect service discovery
- POST `/pair` JSON `{"host":"TV-IP","port":12345,"code":"123456"}`
- POST `/connect` JSON `{"host":"TV-IP","port":5555}`
- POST `/key` JSON `{"key":"UP"}`
- POST `/text` JSON `{"text":"hello"}`
- GET `/screenshot` — PNG screenshot from the currently selected ADB device

## Compatibility and limits
- Android TV / Google TV with ADB Wireless Debugging; Android 13+ is the normal supported Wireless Debugging target. Older TVs may expose legacy TCP/IP ADB only.
- Samsung Tizen and LG webOS are not supported.
- This build's preview is periodic screenshots, not low-latency scrcpy video streaming. Full scrcpy video transport/decoder and real-TV end-to-end validation remain separate work; do not treat screenshot refresh as true live mirroring.
- Power, volume and other key events depend on the TV firmware and ADB permissions.

## Security
Pair only with TVs you own or are authorized to administer. Keep Wireless Debugging disabled when not in use. Allow Python through Windows Firewall on Private networks only; never expose port 8765 to the public internet. The access token is a LAN secret.

## Build
GitHub Actions builds a debug APK on pushes to `main` or `develop`, and on manual workflow dispatch. Download it from the workflow run's **Artifacts** section.
