# APK deployment and measured status

Signed APK: `app/build/outputs/apk/release/app-release.apk` (223,411 bytes). SHA-256: `5ED872CC825EE9D39268C459DF7B79B65F7BF2F04CD3ED618C16B5C583C29A7E`. The release keystore stays in `private/`.

The API 19 emulator was created at 1024×600 and 1 GiB RAM and is left visible. The app reached authenticated READY REMOTE over Cloudflare and READY LOCAL through verified TLS 1.2. Remote text chat, virtual-microphone push-to-talk, WAV playback, simulated hardware acknowledgement and all seven screens were exercised. App total PSS was approximately 10 MiB in the earlier debug run. Detailed final measurements and screenshots are in the final report.

The physical tablet is not connected. Android 4.4 normally cannot enable ADB over Wi-Fi without an initial USB authorization or root access. A private Wi-Fi APK transfer requires the tablet to be on the same trusted LAN and a way to open a temporary local address on it. Do not publish the APK through the Cloudflare gateway; it embeds the private credential. After installation, delete the temporary transfer copy and stop the transfer service. Obtain the tablet's connection details and installation path before starting the transfer.
