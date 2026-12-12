# Jarvis cloud backend

The Android app talks directly to the Cloudflare Worker endpoint configured in `CloudAiEngine.kt`.

The Worker owns the Workers AI binding named `AI` and the `JARVIS_ACCESS_KEY` secret. The app prompts for that access key at runtime and stores it encrypted with Android Keystore. Never commit the access key to this repository.
