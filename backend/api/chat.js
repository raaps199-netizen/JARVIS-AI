export default function handler(req, res) {
  res.setHeader("Allow", "GET");
  return res.status(410).json({
    error: "Gemini API endpoint is disabled. Jarvis currently uses its local on-device command engine."
  });
}
