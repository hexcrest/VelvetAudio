package com.velvetaudio.app.data.remote.innertube

import com.velvetaudio.app.domain.model.AudioSourceType
import com.velvetaudio.app.domain.model.AudioSpec
import com.velvetaudio.app.domain.model.CollectionDetail
import com.velvetaudio.app.domain.model.CollectionType
import com.velvetaudio.app.domain.model.HomeCardItem
import com.velvetaudio.app.domain.model.HomeSection
import com.velvetaudio.app.domain.model.MusicCollection
import com.velvetaudio.app.domain.model.SearchResults
import com.velvetaudio.app.domain.model.Track
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

object InnerTubeParser {

    fun extractContinuationToken(root: JsonObject): String? {
        val nextCont = findObjectsByKey(root, "nextContinuationData").firstOrNull()
        nextCont?.get("continuation")?.jsonPrimitive?.contentOrNull?.let { return it }

        val contCmd = findObjectsByKey(root, "continuationCommand").firstOrNull()
        return contCmd?.get("token")?.jsonPrimitive?.contentOrNull
    }

    fun extractAccountName(accountMenuRoot: JsonObject): String? {
        val header = findObjectsByKey(accountMenuRoot, "activeAccountHeaderRenderer").firstOrNull()
            ?: return null
        val name = header["accountName"]?.let(::extractRunsText)?.takeIf { it.isNotBlank() }
        val handle = header["channelHandle"]?.let(::extractRunsText)?.takeIf { it.isNotBlank() }
        return when {
            name != null && handle != null -> "$name ($handle)"
            name != null -> name
            else -> handle
        }
    }

    fun parseHomeSections(root: JsonObject): List<HomeSection> {
        val sections = mutableListOf<HomeSection>()

        val sectionLists = findObjectsByKey(root, "sectionListRenderer")
        for (sectionList in sectionLists) {
            val contents = sectionList["contents"]?.jsonArray ?: continue
            parseContentsArray(contents, sections)
        }

        // Also handle sectionListContinuation responses
        val continuationContents = findObjectsByKey(root, "sectionListContinuation")
        for (cont in continuationContents) {
            val contents = cont["contents"]?.jsonArray ?: continue
            parseContentsArray(contents, sections)
        }

        // Direct gridRenderer (e.g. FEmusic_liked_playlists / albums)
        if (sections.isEmpty()) {
            val grids = findObjectsByKey(root, "gridRenderer")
            for (grid in grids) {
                parseGridRenderer(grid)?.let { sections.add(it) }
            }
        }
        return sections
    }

    private fun parseContentsArray(contents: JsonArray, out: MutableList<HomeSection>) {
        for (entry in contents) {
            val obj = entry as? JsonObject ?: continue
            obj["musicCarouselShelfRenderer"]?.jsonObject?.let { shelf ->
                parseCarouselShelf(shelf)?.let { out.add(it) }
            }
            obj["musicShelfRenderer"]?.jsonObject?.let { shelf ->
                parseMusicShelf(shelf)?.let { out.add(it) }
            }
            obj["gridRenderer"]?.jsonObject?.let { grid ->
                parseGridRenderer(grid)?.let { out.add(it) }
            }
        }
    }

    fun parseMoodsAndGenres(root: JsonObject): List<HomeSection> {
        val sections = mutableListOf<HomeSection>()
        val grids = findObjectsByKey(root, "gridRenderer")
        for (grid in grids) {
            val title = grid["header"]?.jsonObject
                ?.get("gridHeaderRenderer")?.jsonObject
                ?.get("title")?.let(::extractRunsText)
                ?.takeIf { it.isNotBlank() } ?: "Moods & Genres"
            val items = grid["items"]?.jsonArray?.mapNotNull { item ->
                val btn = (item as? JsonObject)?.get("musicNavigationButtonRenderer")?.jsonObject
                    ?: return@mapNotNull null
                val label = btn["buttonText"]?.let(::extractRunsText) ?: return@mapNotNull null
                val browseEndpoint = btn["clickCommand"]?.jsonObject?.get("browseEndpoint")?.jsonObject
                    ?: return@mapNotNull null
                val browseId = browseEndpoint["browseId"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val params = browseEndpoint["params"]?.jsonPrimitive?.contentOrNull
                HomeCardItem.CollectionItem(
                    MusicCollection(
                        id = browseId,
                        title = label,
                        subtitle = "Mood / Genre",
                        type = CollectionType.MOOD_GENRE,
                        browseParams = params
                    )
                )
            }.orEmpty()
            if (items.isNotEmpty()) {
                sections.add(HomeSection(title = title, items = items))
            }
        }
        return sections.ifEmpty { parseHomeSections(root) }
    }

    fun parseSearchResults(root: JsonObject): SearchResults {
        val songs = linkedMapOf<String, Track>()
        val albums = linkedMapOf<String, MusicCollection>()
        val artists = linkedMapOf<String, MusicCollection>()
        val playlists = linkedMapOf<String, MusicCollection>()

        fun collectParsedItem(parsed: HomeCardItem, shelfHint: String = "") {
            when (parsed) {
                is HomeCardItem.SongItem -> songs.putIfAbsent(parsed.track.id, parsed.track)
                is HomeCardItem.CollectionItem -> {
                    val col = parsed.collection
                    when (col.type) {
                        CollectionType.ALBUM -> albums.putIfAbsent(col.id, col)
                        CollectionType.ARTIST -> artists.putIfAbsent(col.id, col)
                        else -> when {
                            shelfHint.contains("album") -> albums.putIfAbsent(col.id, col.copy(type = CollectionType.ALBUM))
                            shelfHint.contains("artist") -> artists.putIfAbsent(col.id, col.copy(type = CollectionType.ARTIST))
                            else -> playlists.putIfAbsent(col.id, col)
                        }
                    }
                }
            }
        }

        // 1. Top Result hero card (present in ALL search)
        val cardShelves = findObjectsByKey(root, "musicCardShelfRenderer")
        for (card in cardShelves) {
            parseMusicCardShelfTopItem(card)?.let { collectParsedItem(it) }
            val nested = card["contents"]?.jsonArray.orEmpty()
            for (el in nested) {
                val item = (el as? JsonObject)?.get("musicResponsiveListItemRenderer")?.jsonObject ?: continue
                parseResponsiveListItem(item)?.let { collectParsedItem(it) }
            }
        }

        // 2. Filtered search shelves (Songs / Albums / Artists / Playlists)
        val shelves = findObjectsByKey(root, "musicShelfRenderer")
        for (shelf in shelves) {
            val shelfTitle = shelf["title"]?.let(::extractRunsText)?.lowercase().orEmpty()
            val contents = shelf["contents"]?.jsonArray ?: continue
            for (el in contents) {
                val item = (el as? JsonObject)?.get("musicResponsiveListItemRenderer")?.jsonObject ?: continue
                parseResponsiveListItem(item)?.let { collectParsedItem(it, shelfTitle) }
            }
        }

        // 3. Modern WEB_REMIX "ALL" search itemSectionRenderer lists
        val itemSections = findObjectsByKey(root, "itemSectionRenderer")
        for (section in itemSections) {
            val contents = section["contents"]?.jsonArray ?: continue
            for (el in contents) {
                val obj = el as? JsonObject ?: continue
                obj["musicResponsiveListItemRenderer"]?.jsonObject?.let { item ->
                    parseResponsiveListItem(item)?.let { collectParsedItem(it) }
                }
                obj["musicTwoRowItemRenderer"]?.jsonObject?.let { twoRow ->
                    parseTwoRowItem(twoRow)?.let { collectParsedItem(it) }
                }
            }
        }

        // 4. Fallback sweep in case InnerTube nests responsive list items under another container
        if (songs.isEmpty() && albums.isEmpty() && artists.isEmpty() && playlists.isEmpty()) {
            for (item in findObjectsByKey(root, "musicResponsiveListItemRenderer")) {
                parseResponsiveListItem(item)?.let { collectParsedItem(it) }
            }
        }

        return SearchResults(
            songs = songs.values.toList(),
            albums = albums.values.toList(),
            artists = artists.values.toList(),
            playlists = playlists.values.toList()
        )
    }

    private fun parseMusicCardShelfTopItem(card: JsonObject): HomeCardItem? {
        val title = card["title"]?.let(::extractRunsText)?.takeIf { it.isNotBlank() } ?: return null
        val subtitle = card["subtitle"]?.let(::extractRunsText).orEmpty()
        val artwork = extractThumbnailUrl(card)
        val onTap = card["onTap"]?.jsonObject
            ?: card["title"]?.jsonObject?.get("runs")?.jsonArray?.firstOrNull()?.jsonObject
                ?.get("navigationEndpoint")?.jsonObject

        val watchEndpoint = onTap?.get("watchEndpoint")?.jsonObject
        val videoId = watchEndpoint?.get("videoId")?.jsonPrimitive?.contentOrNull
        if (!videoId.isNullOrBlank()) {
            val parts = subtitle.split(" • ").map { it.trim() }.filter { it.isNotBlank() }
            val filtered = parts.filterNot {
                it.equals("Song", ignoreCase = true) ||
                    it.equals("Video", ignoreCase = true) ||
                    it.contains("views", ignoreCase = true) ||
                    it.contains("plays", ignoreCase = true)
            }
            val durationPart = filtered.lastOrNull { it.matches(Regex("\\d+:\\d{2}(:\\d{2})?")) }
            val meta = if (durationPart != null) filtered.dropLast(1) else filtered
            return HomeCardItem.SongItem(
                Track(
                    id = videoId,
                    title = title,
                    artist = meta.firstOrNull() ?: "YouTube Music",
                    album = meta.getOrNull(1) ?: "",
                    durationMs = parseDurationMs(durationPart),
                    artworkUrl = artwork,
                    sourceType = AudioSourceType.YOUTUBE_MUSIC
                )
            )
        }

        val browseEndpoint = onTap?.get("browseEndpoint")?.jsonObject
        val browseId = browseEndpoint?.get("browseId")?.jsonPrimitive?.contentOrNull
        if (!browseId.isNullOrBlank()) {
            val pageType = browseEndpoint["browseEndpointContextSupportedConfigs"]?.jsonObject
                ?.get("browseEndpointContextMusicConfig")?.jsonObject
                ?.get("pageType")?.jsonPrimitive?.contentOrNull.orEmpty()
            val type = when {
                pageType.contains("ALBUM") || browseId.startsWith("MPREb_") -> CollectionType.ALBUM
                pageType.contains("ARTIST") || browseId.startsWith("UC") -> CollectionType.ARTIST
                else -> CollectionType.PLAYLIST
            }
            return HomeCardItem.CollectionItem(
                MusicCollection(
                    id = browseId,
                    title = title,
                    subtitle = subtitle,
                    artworkUrl = artwork,
                    type = type,
                    browseParams = browseEndpoint["params"]?.jsonPrimitive?.contentOrNull
                )
            )
        }
        return null
    }

    fun parseCollectionDetail(root: JsonObject, fallback: MusicCollection): CollectionDetail {
        val headerObj = findObjectsByKey(root, "musicResponsiveHeaderRenderer").firstOrNull()
            ?: findObjectsByKey(root, "musicDetailHeaderRenderer").firstOrNull()
            ?: findObjectsByKey(root, "musicImmersiveHeaderRenderer").firstOrNull()
            ?: findObjectsByKey(root, "musicVisualHeaderRenderer").firstOrNull()

        val title = headerObj?.get("title")?.let(::extractRunsText)?.takeIf { it.isNotBlank() } ?: fallback.title
        val subtitle = headerObj?.get("subtitle")?.let(::extractRunsText)
            ?: headerObj?.get("straplineTextOne")?.let(::extractRunsText)
            ?: fallback.subtitle
        val description = headerObj?.get("description")?.let(::extractRunsText).orEmpty()
        val artwork = headerObj?.let(::extractThumbnailUrl) ?: fallback.artworkUrl

        val tracks = mutableListOf<Track>()
        val items = findObjectsByKey(root, "musicResponsiveListItemRenderer")
        for (item in items) {
            val parsed = parseResponsiveListItem(
                obj = item,
                fallbackAlbum = if (fallback.type == CollectionType.ALBUM) title else "",
                fallbackArtwork = artwork
            )
            if (parsed is HomeCardItem.SongItem) {
                tracks.add(parsed.track)
            }
        }

        // Also include any two-row song/playlist items if artist/mood page uses carousels
        val relatedCollections = mutableListOf<MusicCollection>()
        if (tracks.isEmpty()) {
            val carousels = findObjectsByKey(root, "musicCarouselShelfRenderer")
            for (carousel in carousels) {
                parseCarouselShelf(carousel)?.items?.forEach { item ->
                    when (item) {
                        is HomeCardItem.SongItem -> tracks.add(item.track)
                        is HomeCardItem.CollectionItem -> relatedCollections.add(item.collection)
                    }
                }
            }
        }

        return CollectionDetail(
            collection = fallback.copy(title = title, subtitle = subtitle, artworkUrl = artwork),
            description = description,
            tracks = tracks,
            subCollections = relatedCollections
        )
    }

    fun parsePlaylistContinuationTracks(root: JsonObject, fallbackArtwork: String? = null): List<Track> {
        val tracks = mutableListOf<Track>()
        val items = findObjectsByKey(root, "musicResponsiveListItemRenderer")
        for (item in items) {
            val parsed = parseResponsiveListItem(item, fallbackArtwork = fallbackArtwork)
            if (parsed is HomeCardItem.SongItem) {
                tracks.add(parsed.track)
            }
        }
        return tracks
    }

    fun parseUpNextTracks(root: JsonObject): List<Track> {
        val tracks = mutableListOf<Track>()
        val panels = findObjectsByKey(root, "playlistPanelVideoRenderer")
        for (panel in panels) {
            val videoId = panel["videoId"]?.jsonPrimitive?.contentOrNull ?: continue
            val title = panel["title"]?.let(::extractRunsText) ?: continue
            val longByline = panel["longBylineText"] ?: panel["shortBylineText"]
            val runs = longByline?.jsonObject?.get("runs")?.jsonArray
            val artist = runs?.firstOrNull()?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull ?: "Unknown Artist"
            val album = runs?.getOrNull(2)?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull ?: ""
            val durationText = panel["lengthText"]?.let(::extractRunsText)
            val artwork = extractThumbnailUrl(panel)
            tracks.add(
                Track(
                    id = videoId,
                    title = title,
                    artist = artist,
                    album = album,
                    durationMs = parseDurationMs(durationText),
                    artworkUrl = artwork,
                    sourceType = AudioSourceType.YOUTUBE_MUSIC,
                    audioSpec = AudioSpec(
                        codec = "Opus",
                        bitrateKbps = 160,
                        sampleRateHz = 48000,
                        sourceType = AudioSourceType.YOUTUBE_MUSIC
                    )
                )
            )
        }
        return tracks
    }

    fun extractLyricsBrowseId(nextRoot: JsonObject): String? {
        val tabs = findObjectsByKey(nextRoot, "tabRenderer")
        for (tab in tabs) {
            val title = tab["title"]?.jsonPrimitive?.contentOrNull ?: continue
            if (title.equals("Lyrics", ignoreCase = true)) {
                return tab["endpoint"]?.jsonObject
                    ?.get("browseEndpoint")?.jsonObject
                    ?.get("browseId")?.jsonPrimitive?.contentOrNull
            }
        }
        return null
    }

    fun extractLyricsText(browseRoot: JsonObject): String? {
        val timedLyrics = findObjectsByKey(browseRoot, "timedLyricsRenderer").firstOrNull()
        val timedData = timedLyrics?.get("timedLyricsData")?.jsonArray
        if (timedData != null && timedData.isNotEmpty()) {
            val lrcLines = timedData.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val text = obj["lyricLine"]?.jsonPrimitive?.contentOrNull?.trim()
                if (text.isNullOrBlank()) return@mapNotNull null
                val startMs = obj["cueRange"]?.jsonObject
                    ?.get("startTimeMilliseconds")?.jsonPrimitive?.contentOrNull?.toLongOrNull()
                if (startMs != null) {
                    val mm = (startMs / 60000L).toString().padStart(2, '0')
                    val ss = ((startMs % 60000L) / 1000L).toString().padStart(2, '0')
                    val cs = ((startMs % 1000L) / 10L).toString().padStart(2, '0')
                    "[$mm:$ss.$cs]$text"
                } else {
                    text
                }
            }
            if (lrcLines.isNotEmpty()) return lrcLines.joinToString("\n")
        }

        val shelf = findObjectsByKey(browseRoot, "musicDescriptionShelfRenderer").firstOrNull()
        val description = shelf?.get("description")?.let(::extractRunsText)
        return description?.takeIf { it.isNotBlank() }
    }

    private fun parseCarouselShelf(shelf: JsonObject): HomeSection? {
        val title = shelf["header"]?.jsonObject
            ?.get("musicCarouselShelfBasicHeaderRenderer")?.jsonObject
            ?.get("title")?.let(::extractRunsText) ?: return null
        val contents = shelf["contents"]?.jsonArray ?: return null
        val items = contents.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            obj["musicTwoRowItemRenderer"]?.jsonObject?.let(::parseTwoRowItem)
                ?: obj["musicResponsiveListItemRenderer"]?.jsonObject?.let(::parseResponsiveListItem)
        }
        return if (items.isNotEmpty()) HomeSection(title = title, items = items) else null
    }

    private fun parseMusicShelf(shelf: JsonObject): HomeSection? {
        val title = shelf["title"]?.let(::extractRunsText)?.takeIf { it.isNotBlank() } ?: "Quick Picks"
        val contents = shelf["contents"]?.jsonArray ?: return null
        val items = contents.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            obj["musicResponsiveListItemRenderer"]?.jsonObject?.let(::parseResponsiveListItem)
        }
        return if (items.isNotEmpty()) HomeSection(title = title, items = items) else null
    }

    private fun parseGridRenderer(grid: JsonObject): HomeSection? {
        val title = grid["header"]?.jsonObject
            ?.get("gridHeaderRenderer")?.jsonObject
            ?.get("title")?.let(::extractRunsText) ?: "Collection"
        val items = grid["items"]?.jsonArray?.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            obj["musicTwoRowItemRenderer"]?.jsonObject?.let(::parseTwoRowItem)
        }.orEmpty()
        return if (items.isNotEmpty()) HomeSection(title = title, items = items) else null
    }

    private fun parseTwoRowItem(obj: JsonObject): HomeCardItem? {
        val title = obj["title"]?.let(::extractRunsText) ?: return null
        val subtitle = obj["subtitle"]?.let(::extractRunsText).orEmpty()
        val artwork = extractThumbnailUrl(obj)
        val nav = obj["navigationEndpoint"]?.jsonObject ?: return null

        val watchEndpoint = nav["watchEndpoint"]?.jsonObject
        val watchPlaylistEndpoint = nav["watchPlaylistEndpoint"]?.jsonObject
        val browseEndpoint = nav["browseEndpoint"]?.jsonObject

        if (watchEndpoint != null) {
            val videoId = watchEndpoint["videoId"]?.jsonPrimitive?.contentOrNull
            if (!videoId.isNullOrBlank()) {
                val parts = subtitle.split(" • ").map { it.trim() }.filter { it.isNotBlank() }
                val cleanParts = parts.filterNot {
                    it.equals("Song", ignoreCase = true) ||
                        it.equals("Video", ignoreCase = true) ||
                        it.equals("Single", ignoreCase = true) ||
                        it.equals("EP", ignoreCase = true) ||
                        it.equals("Album", ignoreCase = true) ||
                        it.contains("views", ignoreCase = true) ||
                        it.contains("plays", ignoreCase = true)
                }
                val artist = cleanParts.firstOrNull()?.takeIf { it.isNotBlank() } ?: "YouTube Music"
                return HomeCardItem.SongItem(
                    Track(
                        id = videoId,
                        title = title,
                        artist = artist,
                        artworkUrl = artwork,
                        sourceType = AudioSourceType.YOUTUBE_MUSIC
                    )
                )
            }
        }

        if (watchPlaylistEndpoint != null) {
            val playlistId = watchPlaylistEndpoint["playlistId"]?.jsonPrimitive?.contentOrNull
            if (!playlistId.isNullOrBlank()) {
                return HomeCardItem.CollectionItem(
                    MusicCollection(
                        id = if (playlistId.startsWith("VL")) playlistId else "VL$playlistId",
                        title = title,
                        subtitle = subtitle,
                        artworkUrl = artwork,
                        type = CollectionType.RADIO
                    )
                )
            }
        }

        if (browseEndpoint != null) {
            val browseId = browseEndpoint["browseId"]?.jsonPrimitive?.contentOrNull ?: return null
            val pageType = browseEndpoint["browseEndpointContextSupportedConfigs"]?.jsonObject
                ?.get("browseEndpointContextMusicConfig")?.jsonObject
                ?.get("pageType")?.jsonPrimitive?.contentOrNull.orEmpty()
            val type = when {
                pageType.contains("ALBUM") || browseId.startsWith("MPREb_") -> CollectionType.ALBUM
                pageType.contains("ARTIST") || browseId.startsWith("UC") -> CollectionType.ARTIST
                else -> CollectionType.PLAYLIST
            }
            return HomeCardItem.CollectionItem(
                MusicCollection(
                    id = browseId,
                    title = title,
                    subtitle = subtitle,
                    artworkUrl = artwork,
                    type = type,
                    browseParams = browseEndpoint["params"]?.jsonPrimitive?.contentOrNull
                )
            )
        }
        return null
    }

    private fun parseResponsiveListItem(
        obj: JsonObject,
        fallbackAlbum: String = "",
        fallbackArtwork: String? = null
    ): HomeCardItem? {
        val flexColumns = obj["flexColumns"]?.jsonArray ?: return null
        val title = flexColumns.getOrNull(0)?.jsonObject
            ?.get("musicResponsiveListItemFlexColumnRenderer")?.jsonObject
            ?.get("text")?.let(::extractRunsText)
            ?: return null

        val subtitleRuns = flexColumns.getOrNull(1)?.jsonObject
            ?.get("musicResponsiveListItemFlexColumnRenderer")?.jsonObject
            ?.get("text")?.jsonObject?.get("runs")?.jsonArray

        val subtitleText = flexColumns.getOrNull(1)?.jsonObject
            ?.get("musicResponsiveListItemFlexColumnRenderer")?.jsonObject
            ?.get("text")?.let(::extractRunsText).orEmpty()

        val artwork = extractThumbnailUrl(obj) ?: fallbackArtwork

        val videoId = obj["playlistItemData"]?.jsonObject?.get("videoId")?.jsonPrimitive?.contentOrNull
            ?: obj["overlay"]?.jsonObject
                ?.get("musicItemThumbnailOverlayRenderer")?.jsonObject
                ?.get("content")?.jsonObject
                ?.get("musicPlayButtonRenderer")?.jsonObject
                ?.get("playNavigationEndpoint")?.jsonObject
                ?.get("watchEndpoint")?.jsonObject
                ?.get("videoId")?.jsonPrimitive?.contentOrNull
            ?: flexColumns.getOrNull(0)?.jsonObject
                ?.get("musicResponsiveListItemFlexColumnRenderer")?.jsonObject
                ?.get("text")?.jsonObject?.get("runs")?.jsonArray
                ?.firstOrNull()?.jsonObject?.get("navigationEndpoint")?.jsonObject
                ?.get("watchEndpoint")?.jsonObject?.get("videoId")?.jsonPrimitive?.contentOrNull

        if (!videoId.isNullOrBlank()) {
            val parts = subtitleText.split(" • ").map { it.trim() }.filter { it.isNotBlank() }
            val filteredParts = parts.filterNot {
                it.equals("Song", ignoreCase = true) ||
                    it.equals("Video", ignoreCase = true) ||
                    it.contains("plays", ignoreCase = true) ||
                    it.contains("views", ignoreCase = true)
            }
            val durationPart = filteredParts.lastOrNull { it.matches(Regex("\\d+:\\d{2}(:\\d{2})?")) }
            val metaParts = if (durationPart != null) filteredParts.dropLast(1) else filteredParts
            val artist = metaParts.firstOrNull()
                ?: subtitleRuns?.firstOrNull()?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull
                ?: "YouTube Music"
            val album = metaParts.getOrNull(1) ?: fallbackAlbum

            return HomeCardItem.SongItem(
                Track(
                    id = videoId,
                    title = title,
                    artist = artist,
                    album = album,
                    durationMs = parseDurationMs(durationPart),
                    artworkUrl = artwork,
                    sourceType = AudioSourceType.YOUTUBE_MUSIC
                )
            )
        }

        val browseEndpoint = obj["navigationEndpoint"]?.jsonObject?.get("browseEndpoint")?.jsonObject
        val browseId = browseEndpoint?.get("browseId")?.jsonPrimitive?.contentOrNull
        if (!browseId.isNullOrBlank()) {
            val pageType = browseEndpoint["browseEndpointContextSupportedConfigs"]?.jsonObject
                ?.get("browseEndpointContextMusicConfig")?.jsonObject
                ?.get("pageType")?.jsonPrimitive?.contentOrNull.orEmpty()
            val type = when {
                pageType.contains("ALBUM") || browseId.startsWith("MPREb_") -> CollectionType.ALBUM
                pageType.contains("ARTIST") || browseId.startsWith("UC") -> CollectionType.ARTIST
                else -> CollectionType.PLAYLIST
            }
            return HomeCardItem.CollectionItem(
                MusicCollection(
                    id = browseId,
                    title = title,
                    subtitle = subtitleText,
                    artworkUrl = artwork,
                    type = type,
                    browseParams = browseEndpoint["params"]?.jsonPrimitive?.contentOrNull
                )
            )
        }
        return null
    }

    private fun extractRunsText(element: JsonElement): String {
        val obj = element as? JsonObject ?: return ""
        obj["simpleText"]?.jsonPrimitive?.contentOrNull?.let { return it }
        val runs = obj["runs"]?.jsonArray ?: return ""
        return runs.mapNotNull { (it as? JsonObject)?.get("text")?.jsonPrimitive?.contentOrNull }
            .joinToString("")
    }

    private fun extractThumbnailUrl(obj: JsonObject): String? {
        val directThumbArray = (obj["thumbnail"]?.jsonObject
            ?.get("musicThumbnailRenderer")?.jsonObject
            ?.get("thumbnail")?.jsonObject
            ?.get("thumbnails")?.jsonArray)
            ?: (obj["thumbnailRenderer"]?.jsonObject
                ?.get("musicThumbnailRenderer")?.jsonObject
                ?.get("thumbnail")?.jsonObject
                ?.get("thumbnails")?.jsonArray)
            ?: (obj["thumbnail"]?.jsonObject?.get("thumbnails")?.jsonArray)
            ?: (obj["foregroundThumbnail"]?.jsonObject
                ?.get("musicThumbnailRenderer")?.jsonObject
                ?.get("thumbnail")?.jsonObject
                ?.get("thumbnails")?.jsonArray)

        val arr = directThumbArray ?: findObjectsByKey(obj, "thumbnails").firstOrNull()?.get("thumbnails")?.jsonArray
        val url = arr?.lastOrNull()?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
        return url?.let { upgradeArtworkUrl(it) }
    }

    private fun upgradeArtworkUrl(url: String): String {
        val normalized = if (url.startsWith("//")) "https:$url" else url
        return if (normalized.contains("lh3.googleusercontent.com") || normalized.contains("yt3.ggpht.com")) {
            normalized.replace(Regex("=w\\d+-h\\d+[^\\s]*"), "=w1080-h1080-l90-rj")
                .replace(Regex("=s\\d+[^\\s]*"), "=s1080")
        } else {
            normalized
        }
    }

    private fun parseDurationMs(text: String?): Long {
        if (text.isNullOrBlank()) return 0L
        val parts = text.trim().split(":").mapNotNull { it.toLongOrNull() }
        return when (parts.size) {
            2 -> (parts[0] * 60 + parts[1]) * 1000L
            3 -> (parts[0] * 3600 + parts[1] * 60 + parts[2]) * 1000L
            else -> 0L
        }
    }

    private fun findObjectsByKey(element: JsonElement, targetKey: String): List<JsonObject> {
        val results = mutableListOf<JsonObject>()
        fun walk(el: JsonElement) {
            when (el) {
                is JsonObject -> {
                    el[targetKey]?.let { child ->
                        if (child is JsonObject) results.add(child)
                    }
                    for ((_, v) in el) walk(v)
                }
                is JsonArray -> {
                    for (item in el) walk(item)
                }
                else -> Unit
            }
        }
        walk(element)
        return results
    }
}
