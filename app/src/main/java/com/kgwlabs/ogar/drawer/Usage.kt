package com.kgwlabs.ogar.drawer

import kotlin.math.pow
import kotlinx.serialization.Serializable

private const val HALF_LIFE_MS = 7.0 * 24 * 60 * 60 * 1000

/** Counts launches from this drawer. Every launch loses half of its weight after a week. */
@Serializable
data class UsageScore(val score: Double, val updatedAt: Long) {
    fun at(now: Long): Double = score * 0.5.pow((now - updatedAt).coerceAtLeast(0) / HALF_LIFE_MS)
}

@Serializable
data class Usage(val apps: Map<String, UsageScore> = emptyMap()) {
    fun withLaunch(appId: String, now: Long): Usage =
        copy(apps = apps + (appId to UsageScore((apps[appId]?.at(now) ?: 0.0) + 1.0, now)))

    fun scores(now: Long): Map<String, Double> = apps.mapValues { it.value.at(now) }
}

fun mostUsed(apps: List<AppEntry>, scores: Map<String, Double>, count: Int): List<AppEntry> =
    apps.filter { (scores[it.id] ?: 0.0) > 0.05 }
        .sortedByDescending { scores.getValue(it.id) }
        .take(count)
