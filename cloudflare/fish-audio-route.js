// Add this route inside the existing Cloudflare Worker fetch handler.
// Keep the Fish Audio API key in the Worker secret FISH_API_KEY, never in the APK.

export async function handleFishAudioTts(request, env) {
  if (!env.FISH_API_KEY) {
    return Response.json({ error: "Fish Audio belum dikonfigurasi pada Worker." }, { status: 503 });
  }

  let body;
  try {
    body = await request.json();
  } catch {
    return Response.json({ error: "JSON request tidak valid." }, { status: 400 });
  }

  const text = typeof body.text === "string" ? body.text.trim() : "";
  if (!text) {
    return Response.json({ error: "Teks untuk dibacakan kosong." }, { status: 400 });
  }
  if (text.length > 3000) {
    return Response.json({ error: "Teks terlalu panjang. Maksimal 3.000 karakter." }, { status: 413 });
  }

  const upstream = await fetch("https://api.fish.audio/v1/tts", {
    method: "POST",
    headers: {
      "Authorization": `Bearer ${env.FISH_API_KEY}`,
      "Content-Type": "application/json",
      "model": "s3-pro-free"
    },
    body: JSON.stringify({
      text,
      format: "mp3",
      normalize: true,
      language: "id",
      reference_id: env.FISH_VOICE_ID
    })
  });

  if (!upstream.ok) {
    const detail = await upstream.text();
    console.error("Fish Audio TTS error:", upstream.status, detail.slice(0, 500));
    return Response.json(
      { error: `Fish Audio menolak request (HTTP ${upstream.status}).` },
      { status: upstream.status >= 500 ? 502 : upstream.status }
    );
  }

  return new Response(upstream.body, {
    status: 200,
    headers: {
      "Content-Type": "audio/mpeg",
      "Cache-Control": "no-store",
      "Access-Control-Allow-Origin": "*"
    }
  });
}
