package io.github.beacon.app.feature.messages

import io.github.beacon.app.domain.model.DataStatus
import io.github.beacon.app.domain.policy.MessageMarkdown
import org.json.JSONObject

internal data class TopicListPreview(val summary: String, val progress: Float? = null, val metricValue: String? = null, val metricLabel: String = "")

/** Show a real numeric block when present; missing/invalid data must never become zero. */
internal fun topicListPreview(row: JSONObject, status: DataStatus): TopicListPreview {
    if (status in setOf(DataStatus.MISSING, DataStatus.WAITING, DataStatus.CLEARED)) return TopicListPreview("")
    val blocks = row.optJSONArray("blocks")
    val block = (0 until (blocks?.length() ?: 0)).mapNotNull { blocks?.optJSONObject(it) }
        .firstOrNull { it.optString("kind") in listOf("metric", "progress") && !it.optBoolean("indeterminate") && it.optDouble("value").isFinite() }
    if (block != null) {
        val value = block.optDouble("value")
        val number = java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()
        val min = block.optDouble("min", 0.0)
        val max = block.optDouble("max")
        val progress = if (min.isFinite() && max.isFinite() && max > min)
            ((value - min) / (max - min)).toFloat().coerceIn(0f, 1f) else null
        val label = block.optString("label")
        val displayValue = number + block.optString("unit")
        return TopicListPreview(listOf(label, displayValue).filter { it.isNotBlank() }.joinToString(" · "),
            progress, displayValue, label)
    }
    if (blocks != null) for (i in 0 until blocks.length()) {
        val item = blocks.optJSONObject(i) ?: continue
        when (item.optString("kind")) {
            "countdown" -> item.optLong("target_at_ms").takeIf { it > 0 }?.let {
                return TopicListPreview("倒计时 · " + io.github.beacon.app.domain.policy.DisplayTime.compact(it))
            }
            "sparkline" -> {
                val points = item.optJSONArray("points") ?: continue
                val numbers = (0 until points.length()).mapNotNull { points.optJSONObject(it)?.optDouble("value")?.takeIf { v -> v.isFinite() } }
                if (numbers.size > 1) {
                    val low = numbers.min()
                    val range = (numbers.max() - low).takeIf { it > 0 } ?: 1.0
                    val chart = numbers.takeLast(20).joinToString("") { "▁▂▃▄▅▆▇█"[(((it - low) / range) * 7).toInt().coerceIn(0,7)].toString() }
                    return TopicListPreview("$chart  ${numbers.last()}")
                }
            }
        }
    }
    return TopicListPreview(MessageMarkdown.summary(row.optString("body")))
}
