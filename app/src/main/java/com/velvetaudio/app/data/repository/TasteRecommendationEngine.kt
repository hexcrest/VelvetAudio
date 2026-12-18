package com.velvetaudio.app.data.repository

import com.velvetaudio.app.data.remote.innertube.YouTubeLibraryBundle
import com.velvetaudio.app.data.remote.innertube.YouTubeMusicRepository
import com.velvetaudio.app.data.remote.innertube.YouTubeMusicRepository.SearchFilter
import com.velvetaudio.app.domain.model.AudioSourceType
import com.velvetaudio.app.domain.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

data class TasteRecommendationsState(
    val tracks: List<Track> = emptyList(),
    val topArtists: List<String> = emptyList(),
    val tasteSummary: String = "Play or like a few songs to train your Velvet Taste profile",
    val isLoading: Boolean = false
)

/**
 * On-device Music Taste Engine that studies the user's listening history, liked tracks,
 * offline library, and YouTube Music activity to recommend matching songs & artists.
 */
@Singleton
class TasteRecommendationEngine @Inject constructor(
    private val ytRepository: YouTubeMusicRepository
) {
    suspend fun generateRecommendations(
        likedTracks: List<Track>,
        recentlyPlayed: List<Track>,
        downloadedTracks: List<Track>,
        localTracks: List<Track>,
        ytLibrary: YouTubeLibraryBundle
    ): TasteRecommendationsState = withContext(Dispatchers.IO) {
        val weightedPool = mutableListOf<Pair<Track, Double>>()
        ytLibrary.likedSongs.take(40).forEach { weightedPool += it to 3.4 }
        likedTracks.take(40).forEach { weightedPool += it to 3.2 }
        recentlyPlayed.take(30).forEachIndexed { idx, track ->
            val recencyBonus = ((30 - idx) / 30.0) * 1.4
            weightedPool += track to (1.8 + recencyBonus)
        }
        ytLibrary.ytHistory.take(25).forEach { weightedPool += it to 1.8 }
        downloadedTracks.take(20).forEach { weightedPool += it to 1.6 }
        localTracks.take(15).forEach { weightedPool += it to 1.1 }

        if (weightedPool.isEmpty()) {
            return@withContext TasteRecommendationsState(
                tracks = emptyList(),
                topArtists = emptyList(),
                tasteSummary = "Play or like a few songs to train your Velvet Taste profile",
                isLoading = false
            )
        }

        // Compute weighted artist affinity
        val artistAffinity = mutableMapOf<String, Double>()
        val artistDisplay = mutableMapOf<String, String>()
        weightedPool.forEach { (track, weight) ->
            val rawArtist = normalizePrimaryArtist(track.artist)
            if (isUsefulArtist(rawArtist)) {
                val key = rawArtist.lowercase()
                artistAffinity[key] = (artistAffinity[key] ?: 0.0) + weight
                artistDisplay.putIfAbsent(key, rawArtist)
            }
        }

        val topArtistKeys = artistAffinity.entries
            .sortedByDescending { it.value }
            .take(5)
            .map { it.key }
        val topArtists = topArtistKeys.mapNotNull { artistDisplay[it] }

        // Select up to 3 distinct YT Music seed tracks representing diverse top artists
        val ytSeedCandidates = weightedPool
            .filter { it.first.sourceType == AudioSourceType.YOUTUBE_MUSIC && it.first.id.isNotBlank() }
            .groupBy { it.first.id }
            .map { (_, group) -> group.first().first to group.sumOf { it.second } }
            .sortedByDescending { it.second }

        val seeds = mutableListOf<Track>()
        val usedArtists = mutableSetOf<String>()
        for ((track, _) in ytSeedCandidates) {
            val artKey = normalizePrimaryArtist(track.artist).lowercase()
            if (artKey !in usedArtists || seeds.size < 2) {
                seeds.add(track)
                if (artKey.isNotBlank()) usedArtists.add(artKey)
            }
            if (seeds.size >= 3) break
        }

        // Fetch personalized radios + top artist similarity searches in parallel
        val candidateScores = mutableMapOf<String, Double>()
        val candidateTracks = mutableMapOf<String, Track>()

        coroutineScope {
            val radioJobs = seeds.map { seed ->
                async {
                    runCatching { ytRepository.getPersonalizedRadio(seed) }.getOrDefault(emptyList())
                }
            }
            val artistJobs = topArtists.take(2).map { artist ->
                async {
                    runCatching {
                        ytRepository.searchAll("$artist top songs", SearchFilter.SONGS).songs.take(8)
                    }.getOrDefault(emptyList())
                }
            }

            val radioResults = radioJobs.awaitAll()
            val artistSearchResults = artistJobs.awaitAll()

            // Score tracks by co-occurrence across radio seeds and artist affinity
            radioResults.forEach { list ->
                list.forEachIndexed { rank, track ->
                    if (track.id.isNotBlank()) {
                        candidateTracks.putIfAbsent(track.id, track)
                        val posBonus = (30 - rank).coerceAtLeast(1) * 0.12
                        val artKey = normalizePrimaryArtist(track.artist).lowercase()
                        val artBonus = (artistAffinity[artKey] ?: 0.0) * 0.45
                        candidateScores[track.id] = (candidateScores[track.id] ?: 0.0) + 2.0 + posBonus + artBonus
                    }
                }
            }

            artistSearchResults.forEach { list ->
                list.forEachIndexed { rank, track ->
                    if (track.id.isNotBlank()) {
                        candidateTracks.putIfAbsent(track.id, track)
                        val rankBonus = (10 - rank).coerceAtLeast(1) * 0.2
                        candidateScores[track.id] = (candidateScores[track.id] ?: 0.0) + 1.5 + rankBonus
                    }
                }
            }
        }

        val veryRecentIds = recentlyPlayed.take(4).map { it.id }.toSet()
        val seedIds = seeds.map { it.id }.toSet()
        val recommended = candidateScores.entries
            .asSequence()
            .filter { it.key !in seedIds && it.key !in veryRecentIds }
            .sortedByDescending { it.value }
            .mapNotNull { candidateTracks[it.key] }
            .take(20)
            .toList()
            .ifEmpty {
                candidateTracks.values.filter { it.id !in seedIds }.take(16).toList()
            }

        val summary = when {
            topArtists.size >= 3 -> "Because you listen to ${topArtists[0]}, ${topArtists[1]} & ${topArtists[2]}"
            topArtists.isNotEmpty() -> "Tuned to your taste for ${topArtists.joinToString(" & ")}"
            else -> "Curated from your recent listening history"
        }

        TasteRecommendationsState(
            tracks = recommended,
            topArtists = topArtists,
            tasteSummary = summary,
            isLoading = false
        )
    }

    private fun normalizePrimaryArtist(raw: String): String {
        return raw
            .replace(Regex("""\s*-\s*Topic$""", RegexOption.IGNORE_CASE), "")
            .split(Regex("""\s*(?:,|&|feat\.?|ft\.?|•)\s*""", RegexOption.IGNORE_CASE))
            .firstOrNull()
            ?.trim()
            .orEmpty()
    }

    private fun isUsefulArtist(artist: String): Boolean {
        val norm = artist.lowercase()
        return artist.isNotBlank() &&
            norm != "youtube music" &&
            norm != "unknown" &&
            norm != "unknown artist" &&
            norm != "various artists"
    }
}
