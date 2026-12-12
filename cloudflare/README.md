# Fish Audio bridge for Jarvis

The Android app sends speech requests to the existing Cloudflare Worker at `POST /tts`.
The Fish Audio API key must stay in a Cloudflare Worker secret; it must never be embedded in the APK or committed to Git.

## One-time Worker update

1. Open the existing `jarvis-ai` Worker in the Cloudflare dashboard.
2. Add a Worker secret named `FISH_API_KEY` containing the Fish Audio API key. Do not paste the key into this repository or into the Android app.
3. Copy the exported `handleFishAudioTts` function from `fish-audio-route.js` into the Worker source.
4. In the existing `fetch(request, env)` handler, after the existing Bearer `JARVIS_ACCESS_KEY` authentication succeeds, route `POST /tts` to:
   `return handleFishAudioTts(request, env);`
5. Keep the current root health check and chat route unchanged, then deploy the Worker.

The app posts JSON `{ "text": "..." }` to `https://jarvis-ai.raaps199.workers.dev/tts` using the existing encrypted Worker access key. The Worker calls Fish Audio and streams the MP3 response back.

## Model and cost

The route uses `s3-pro-free`, the free developer model under Fish Audio's fair-use limits. It has no latency or uptime guarantee. Do not change to a paid model without reviewing the current API pricing and obtaining the account holder's approval.

## Account and voice use

Fish Audio's Terms require parental/guardian permission for users under 18. An eligible parent/guardian should review the terms and manage the API account/key. Use a stock voice or a voice sample you have permission to use; do not clone another person's voice without their consent.
