# Jarvis Android

Native Android assistant with Shizuku diagnostics, app launching, Indonesian voice input/output, and Cloudflare Workers AI chat.

## Cloud AI setup

1. Deploy the Cloudflare Worker configured with the `AI` binding and a `JARVIS_ACCESS_KEY` secret.
2. Install the APK and enter the same Worker access key in the Cloud AI section.
3. The app stores the access key encrypted with an Android Keystore AES-GCM key. It is not committed to this repository.
4. Chat requests are sent over HTTPS to the Worker endpoint.

The Worker should accept POST JSON shaped as `{ "message": "...", "history": [{ "role": "user|assistant", "content": "..." }] }` and return `{ "success": true, "reply": "..." }`.

## Build

GitHub Actions builds the Android debug APK. The project no longer compiles a local llama.cpp runtime or downloads local Qwen model files.
