# KING Remote Windows Receiver

Windows companion for the KING Remote Android app.

## Compatibility
- Windows 10 and Windows 11, 64-bit
- Python 3.10 or newer
- Android SDK Platform Tools are optional for PC-only control; install ADB only if you also want Android TV control
- Phone and PC must be on the same trusted Wi-Fi/LAN

## Install and start
1. Install Python 3.10+ on Windows and enable **Add Python to PATH**.
2. Open PowerShell in this folder.
3. Run `python -m pip install -r requirements.txt`.
4. Run `python king_remote_receiver.py`.
5. Copy the PC URL and access token shown in PowerShell.
6. In KING Remote, enter `http://PC-IP:8765` and the token, then tap **Connect**.
7. Allow Python through Windows Firewall on **Private networks only**.

For Android TV control as well, install Android Platform Tools and make sure `adb.exe` is on PATH. ADB is not required for controlling the Windows PC itself.

## PC features
- Mouse movement, left/right click and scrolling
- Send basic keyboard text and common shortcuts (Ctrl+C, Ctrl+V, Alt+Tab)
- Volume, mute and media play/pause
- Lock, sleep, restart and shutdown
- On-demand PC screenshot preview

Keyboard text injection via PyAutoGUI is intended for ordinary English/ASCII text. Screen preview is a still screenshot, not continuous low-latency video.

## Security
The receiver grants powerful control over your PC. Use it only on a trusted private LAN, keep the access token private, and never expose port 8765 to the public internet. Do not allow Python through Windows Firewall on public networks. Shutdown and restart controls act immediately when tapped.

## API
All routes require the `X-KING-Token` header.
- GET `/health` — receiver status; ADB availability is reported separately
- GET `/pc/screenshot` — current Windows desktop screenshot
- POST `/pc/mouse` — relative mouse movement
- POST `/pc/click` — left/right/middle click
- POST `/pc/scroll` — mouse wheel
- POST `/pc/type` — type text
- POST `/pc/hotkey` — supported keyboard shortcut
- POST `/pc/action` — media, lock, sleep, restart or shutdown
- Android TV ADB routes remain available when ADB is installed
