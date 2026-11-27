# JARVIS-LLM Web + Android PWA

This is one responsive Progressive Web App. It is served as a website through GitHub Pages and can be installed on Android from Chrome as an app-like shortcut. It is **not a native APK**; native Accessibility/screen-control features are not included.

## GitHub Pages deployment

1. In the repository, open **Settings → Pages**.
2. Under **Build and deployment**, select **GitHub Actions** as the source.
3. Push to `main` (or manually run the **Deploy JARVIS Pages** workflow in Actions).
4. Wait for the workflow to finish successfully.
5. Open: https://gokulmaniraj2008-collab.github.io/JARVIS-LLM/

## Control Center

The separate device-management dashboard is published with the same GitHub Pages site at:

https://gokulmaniraj2008-collab.github.io/JARVIS-LLM/control.html

The JARVIS web workspace and Control Center are static frontend pages hosted by GitHub Pages; Vercel hosts the FastAPI backend only.

## Install on Android

1. Open the Pages URL in Chrome on Android.
2. Open Chrome's ⋮ menu.
3. Choose **Install app** or **Add to Home screen**.
4. Launch JARVIS from the new home-screen icon.

## Connect the assistant API

Open Settings in the app and enter the HTTPS URL of a deployed JARVIS FastAPI backend. The backend must allow CORS from `https://gokulmaniraj2008-collab.github.io`.

Security warning: do not put provider API keys or administrator secrets in this static frontend. A browser-held bearer token can be inspected by the device owner and is not a secure production secret. For public use, put authentication and provider secrets behind a server-side proxy.

## Current limitations

- The UI and PWA shell work without the backend; chat requires a configured API and a trained checkpoint.
- Browser speech recognition depends on browser/device support and permission; speech synthesis uses the browser's available voices.
- Local notes are stored in that browser's localStorage, not synced to the backend.
- The current tiny byte-level model is experimental and does not yet provide dependable instruction following.
- No native Android screen observation, Accessibility actions, background listening, or autonomous phone control is implemented.
