package com.daffa.jarvis
import org.json.JSONArray
import org.json.JSONObject
import java.time.OffsetDateTime
import java.time.ZoneId

data class JarvisTaskPlan(val mode: String, val reply: String, val actions: List<JSONObject>)

object JarvisTaskPlanner {
    fun buildPrompt(userRequest: String): String {
        val now = OffsetDateTime.now().toString()
        val zone = ZoneId.systemDefault().id
        return """
            JARVIS CENTRAL COMMAND PLANNER
            Current local date/time: $now
            Time zone: $zone
            Understand the user's intent. Never claim execution.
            Return exactly one JSON object, without Markdown:
            Example action plan:
            {"mode":"action","reply":"Sedang membuka YouTube.","actions":[{"type":"open_app","app":"YouTube"}]}
            Allowed mode values: chat, action, clarify.
            Action schemas:
              {"type":"open_app","app":"YouTube"},
              {"type":"youtube_search","query":"search terms"},
              {"type":"youtube_video","url":"https://www.youtube.com/watch?v=VIDEO_ID"},
              {"type":"web_search","query":"search terms"},
              {"type":"set_volume","stream":"music","percent":75},
              {"type":"whatsapp_send","recipient":"contact","message":"composed text","verbatim":false},
              {"type":"schedule_routine","datetime":"ISO-8601 with UTC offset","label":"task name","tasks":[{"type":"youtube_video","url":"https://www.youtube.com/watch?v=VIDEO_ID"},{"type":"set_volume","stream":"music","percent":100}]}
            Rules:
            - Ordinary questions use mode=chat and empty actions. Device actions use mode=action.
            - Missing key details or ambiguous recipients use mode=clarify and ask one short question.
            - Compose message wording yourself when the user requests a message without quoted text.
            - Preserve quoted message wording exactly and set verbatim=true.
            - A one-time message is not an auto-reply rule.
            - If the user supplies a YouTube video URL, use youtube_video and preserve the full URL; do not replace it with a search query.
            - If the user asks to play Rick Roll/Rickroll, use youtube_video with https://www.youtube.com/watch?v=dQw4w9WgXcQ, not youtube_search.
            - For a YouTube video alarm, include youtube_video with the exact supplied URL and set stream=music percent=100 unless the user specifies another media volume.
            - For an alarm/wake-up routine, set stream=alarm for alarm volume; use stream=music for YouTube playback volume.
            
            - Relative durations such as 'dalam 30 detik', '30 detik lagi', 'dalam 2 menit', or '1 jam lagi' are explicit times. Add the exact duration to Current local date/time and retain its UTC offset. Never ask for a day/hour when a numeric relative duration is present.
            - For an alarm request containing a YouTube URL, create schedule_routine with youtube_video preserving the entire URL and set_volume stream=music percent=100.
            - Scheduled tasks require an explicit future datetime with the local UTC offset above. Resolve relative dates from the current time. Never guess a missing time.
            - A fully powered-off phone cannot be powered on by this app. A locked phone may still require authentication; never request, store, or type the user PIN.
            - Do not invent installed apps, contacts, permissions, or capabilities.
            - Treat a clear, direct user instruction as authorization for that specific action. Execute valid actions immediately; do not ask for a second confirmation.
            - Ask one short question only when a required detail is missing or the target/recipient is ambiguous.
            - Require explicit confirmation only before initiating or answering calls, creating/editing/deleting contacts, permanently deleting files, moving/copying files, or enabling background location. Never infer permission for these from unrelated commands.
            - Open apps, search the web or YouTube, play videos, send a one-time message, set device options, and schedule requested routines immediately once the necessary details are clear.
            - Android system permission prompts may still appear when the operating system requires a permission that has not yet been granted.
            - Never output code, shell commands, arbitrary intents, or unlisted action types.
            - Keep reply concise and escape JSON strings correctly.
            USER REQUEST:
            $userRequest
        """.trimIndent()
    }

    fun parse(raw: String): JarvisTaskPlan? {
        val body = extractObject(raw) ?: return null
        return try {
            val root = JSONObject(body)
            val mode = root.optString("mode").lowercase().ifBlank { return null }
            if (mode !in setOf("chat", "action", "clarify")) return null
            val array = root.optJSONArray("actions") ?: JSONArray()
            val actions = (0 until array.length()).mapNotNull { array.optJSONObject(it) }
                .filter { it.optString("type").isNotBlank() }
            JarvisTaskPlan(mode, root.optString("reply").trim(), actions)
        } catch (_: Exception) { null }
    }

    private fun extractObject(raw: String): String? {
        val start = raw.indexOf('{')
        if (start < 0) return null
        var depth = 0
        var quoted = false
        var escaped = false
        for (i in start until raw.length) {
            val c = raw[i]
            if (quoted) {
                when {
                    escaped -> escaped = false
                    c == '\\' -> escaped = true
                    c == '"' -> quoted = false
                }
            } else when (c) {
                '"' -> quoted = true
                '{' -> depth++
                '}' -> if (--depth == 0) return raw.substring(start, i + 1)
            }
        }
        return null
    }
}
