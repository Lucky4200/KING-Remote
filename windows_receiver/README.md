# KING Remote — Easy Setup

## PC control (simple)
1. Extract this folder.
2. Double-click **START KING REMOTE.bat**.
3. Keep the black window open. It shows the PC URL and private access token.
4. On your phone, connect to the same Wi-Fi, enter the URL and token in KING Remote, then tap Connect.
5. If Windows asks, allow Python on **Private networks only**.

The launcher finds Python, installs the small required packages, and starts the receiver. No PowerShell commands are needed.

## Android TV
- The TV and PC must be on the same Wi-Fi.
- Android TV must support **Developer options → Wireless debugging**.
- First-time Android TV pairing still requires the pairing code shown by the TV. This is an Android security requirement, not an app setting we can silently bypass.
- The easy-start launcher downloads Google's official Android Platform Tools (ADB) automatically when they are missing.
- On the TV, open **Settings → Developer options → Wireless debugging** and turn it ON. Keep the TV and PC on the same Wi-Fi.
- In the app, tap **Scan for TVs automatically**. Tap **Pair** beside the pairing service and enter the code shown by the TV. Then tap **Connect** beside the connect service.
- Manual fallback: enter the exact **IP address and port** shown on the TV's Wireless debugging screen (for example `192.168.1.25:37123`). IP only uses legacy port 5555 and works only if the TV has legacy ADB TCP enabled.

## Android phone control
Controlling one Android phone from another needs a receiver service on the target phone and the target user must explicitly enable Android Accessibility permission. This is not yet implemented in this build.

## Safety
Use only on your trusted home Wi-Fi. Keep the access token private. Never expose port 8765 to the public internet.
