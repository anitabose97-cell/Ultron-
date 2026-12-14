# OpenUltron + OpenJarvis Android Assistant (Oppo A16e Edition)

A lightweight, native Kotlin + Jetpack Compose screen & voice assistant built specifically for the **Oppo A16e (4 GB RAM)** and compatible Android 10+ devices.

## Key Features
- **Neural-Orb HUD + Heavy Background Canvas**: Pre-allocated 60 FPS particle field, harmonic wave ribbons, and state-reactive neural orb (`IDLE`, `LISTENING`, `THINKING`, `SPEAKING`) with zero per-frame allocations.
- **Press-and-Hold Home Screen Assistant**: Implements Android `VoiceInteractionService` & `VoiceInteractionSession` (`onHandleAssist` + `onHandleScreenshot`) so you can replace Gemini as the default digital assistant app.
- **Online-Only Vision Routing**: Compresses screen captures (`65%` scale / JPEG) and routes vision queries directly to online vision models so 4 GB RAM stays free for background apps.
- **OpenUltron + OpenJarvis Hybrid Chain**: Routes through optional OpenJarvis server URL -> NVIDIA NIM -> OpenRouter `:free` models with cellular-aware token limits and offline fallbacks.
- **Circular Audio Ring Buffer & Hands-Free Wake**: Fixed 16 kHz mono PCM ring buffer (`< 64 KB` RAM) inside a foreground microphone service.

## Fastest Way to Build & Install (No PC Required)
1. Upload the contents of this ZIP directly to a new GitHub repository (`Add file -> Upload files`).
2. Open the **Actions** tab on GitHub, select **Build Ultron A16e APK**, and wait ~2–3 minutes for the green checkmark.
3. Download **`ultron-oppo-a16e-debug-apk`**, extract `app-debug.apk`, and install it on your Oppo A16e.
4. Go to **Settings -> Apps -> Default apps -> Digital assistant app** and choose **Ultron**.
