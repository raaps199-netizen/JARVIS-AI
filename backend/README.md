# Jarvis AI Brain API

This folder is deployed as a Vercel serverless API. The Gemini API key stays on the server and is never bundled into the Android APK.

## Required Vercel environment variables

- `GEMINI_API_KEY`: Gemini API key, stored only in Vercel.
- `JARVIS_CLIENT_TOKEN`: long random token used by the private Jarvis Android client.
- `GEMINI_MODEL` (optional): defaults to `gemini-3.8-flash`.

The Android app sends text, a short in-memory conversation history, and basic device status to `POST /api/chat`. Interactions are sent with `store: false`.

The server only returns three allowlisted actions: `none`, `open_app`, and `device_overview`. The Android app validates them again before acting. Sensitive and destructive operations are out of scope for this milestone.
