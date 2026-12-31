package com.blik.blmedia

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

@Immutable
@Serializable
data class VodService(
    val id: String,
    val name: String,
    val baseUrl: String,
    val langTag: String = "RU",
    val enabled: Boolean = true,
    val pinnedOnHome: Boolean = false,
    val sortOrder: Int = 0,
    val description: String = ""
)

@Immutable
data class VodCategory(
    val id: String,
    val title: String,
    val url: String,
    val colorHex: Long
)

@Immutable
data class VodItem(
    val serviceId: String,
    val id: String,
    val title: String,
    val origTitle: String = "",
    val posterUrl: String = "",
    val year: String = "",
    val country: String = "",
    val genre: String = "",
    val quality: String = "HD",
    val mediaType: String = "Фильм",
    val pageUrl: String = "",
    val rating: String = ""
)

@Immutable
data class VodEpisode(
    val id: String,
    val title: String,
    val season: Int = 1,
    val episode: Int = 1,
    val streamUrl: String = "",
    val embedUrl: String = "",
    val quality: String = "HD",
    val qualities: Map<String, String> = emptyMap()
)

@Immutable
data class VodTranslation(val name: String, val episodes: List<VodEpisode>)

@Immutable
data class VodDetails(
    val item: VodItem,
    val description: String = "",
    val translations: List<VodTranslation> = emptyList()
)

@Immutable
data class IptvPlaylist(
    val id: Long,
    val name: String,
    val url: String = "",
    val isBuiltIn: Boolean = false,
    val isServerSource: Boolean = false,
    val lastUpdated: Long = 0L,
    val autoUpdate: Boolean = true
)

enum class ChannelStatus { UNKNOWN, CHECKING, ONLINE, OFFLINE }

@Immutable
data class IptvChannel(
    val id: Long = 0L,
    val playlistId: Long = 1L,
    val name: String,
    val groupTitle: String = "Общие",
    val logoUrl: String = "",
    val streamUrl: String,
    val tvgId: String = "",
    val isFavorite: Boolean = false,
    val status: ChannelStatus = ChannelStatus.UNKNOWN,
    val epgTitle: String = "",
    val epgProgress: Float = 0f
)

@Immutable
data class WatchHistoryItem(
    val mediaKey: String,
    val title: String,
    val subtitle: String = "",
    val serviceId: String = "",
    val itemId: String = "",
    val streamUrl: String = "",
    val posterUrl: String = "",
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val season: Int = 1,
    val episode: Int = 1,
    val translation: String = "",
    val updatedAt: Long = 0L
)

enum class OrientationMode(val label: String) {
    LANDSCAPE("Альбомная"),
    PORTRAIT("Портретная"),
    AUTO("Автоповорот")
}

@Immutable
data class PlayQueueItem(
    val mediaKey: String,
    val title: String,
    val subtitle: String = "",
    val streamUrl: String,
    val embedUrl: String = "",
    val season: Int = 1,
    val episode: Int = 1,
    val qualities: Map<String, String> = emptyMap()
)

@Immutable
data class PlayerPlayRequest(
    val mediaKey: String,
    val title: String,
    val subtitle: String = "",
    val streamUrl: String,
    val embedUrl: String = "",
    val posterUrl: String = "",
    val headers: Map<String, String> = emptyMap(),
    val queue: List<PlayQueueItem> = emptyList(),
    val currentIndex: Int = 0,
    val serviceId: String = "",
    val itemId: String = "",
    val translation: String = "",
    val qualities: Map<String, String> = emptyMap()
)
