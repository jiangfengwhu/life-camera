package com.lifecamera.app.data

/**
 * 根据展品手记与地点关键词匹配场景徽章图鉴（绝不暴露图鉴总数）。
 */
object MomentMatcher {

    fun match(
        note: String,
        location: String,
        catalog: List<MomentDefinition>,
        alreadyUnlockedIds: Set<String>,
        seed: Long = System.currentTimeMillis(),
    ): MomentDefinition? {
        if (catalog.isEmpty()) return null

        val query = "${note.trim()} ${location.trim()}".lowercase()
        if (query.isNotBlank()) {
            var bestScore = 0.0
            var bestMatch: MomentDefinition? = null

            for (moment in catalog) {
                var score = 0.0
                for (kw in moment.keywords) {
                    val needle = kw.trim().lowercase()
                    if (needle.isNotEmpty() && query.contains(needle)) {
                        score += 2.0 + (needle.length * 0.25)
                    }
                }
                if (moment.title.isNotEmpty() && query.contains(moment.title.lowercase())) {
                    score += 3.5
                }
                if (score > 0.0) {
                    // Prefer uncollected medallions on ties
                    if (moment.id !in alreadyUnlockedIds) {
                        score += 0.6
                    }
                    score *= moment.weight.coerceAtLeast(0.5)
                    if (score > bestScore) {
                        bestScore = score
                        bestMatch = moment
                    }
                }
            }

            if (bestMatch != null) return bestMatch
        }

        // Deterministic fallback: pick an uncollected medallion first
        val uncollected = catalog.filter { it.id !in alreadyUnlockedIds }
        val pool = if (uncollected.isNotEmpty()) uncollected else catalog
        val index = ((seed and 0x7FFFFFFFL) % pool.size).toInt()
        return pool[index]
    }
}
