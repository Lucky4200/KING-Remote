# KING Remote Windows Receiver

First control path: Android phone → Windows PC receiver → ADB → Android TV.

## Requirements
- Windows 10/11, Python 3.10+, Android SDK Platform Tools (adb.exe on PATH)
- TV and PC on the same LAN; TV must be authorized in ADB

## Start
1. Enable ADB debugging on the Android TV and accept the authorization prompt.
2. In PowerShell run `adb devices`; TV must show status `device`, not `unauthorized`.
3. Run `python king_remote_receiver.py` from this folder.
4. Copy the PC LAN IPv4 address and access token printed in the terminal.
5. In KING Remote Android app enter `http://PC-IP:8765` and token, then Connect.

Allow Python through Windows Firewall on Private networks only. Do not expose port 8765 to the public internet. The token is a LAN access secret.

## API
- GET /health — authenticated ADB status
- POST /key with JSON {"key":"UP"} — supported Android key event
- GET /screenshot — authenticated PNG screenshot

No permanent APK is installed on the TV. Screen preview currently uses repeated screenshots; low-latency scrcpy streaming is a later milestone.
