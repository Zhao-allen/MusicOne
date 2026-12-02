package org.musicone.migu

import androidx.compose.runtime.Composable
import com.musicone.source.sdk.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.net.URL

/**
 * 独立咪咕补充音源：搜索由咪咕公开检索接口提供，播放地址按 copyrightId 二次解析。
 * 仅做在线点播，不包含下载、账号登录或批量抓取。
 */
class MiguSupplementalSource : SourceEntry {
    override val descriptor = SourceDescriptor(
        id = "org.musicone.supplemental.migu",
        name = "咪咕音乐（补充）",
        kind = SourceKind.SUPPLEMENTAL,
        versionCode = 1,
        versionName = "1.0.0",
        capabilities = setOf(SourceCapability.SEARCH, SourceCapability.PLAYBACK),
        useCustomPages = false,
    )

    override val implementedCapabilities = descriptor.capabilities

    override val search: SourceSearch = object : SourceSearch {
        override val kinds = setOf(SourceSearchKind.TRACK)

        override suspend fun search(
            query: String,
            kind: SourceSearchKind,
            request: SourceCursorRequest,
        ): SourceSearchResult {
            require(kind == SourceSearchKind.TRACK) { "咪咕补充音源目前只支持歌曲搜索" }
            val keyword = query.trim()
            require(keyword.isNotEmpty()) { "请输入歌曲名或歌手名" }
            val page = request.cursor?.toIntOrNull()?.coerceAtLeast(1) ?: 1
            val json = getJson(
                "https://m.music.migu.cn/migu/remoting/scr_search_tag" +
                    "?keyword=${encode(keyword)}&type=2&pgc=$page&rows=${request.limit.coerceIn(1, 30)}",
                mapOf(
                    "Referer" to "https://m.music.migu.cn/v3/search?keyword=${encode(keyword)}",
                    "X-Requested-With" to "XMLHttpRequest",
                )
            )
            val musics = json.optJSONArray("musics") ?: return SourceSearchResult()
            val tracks = buildList {
                for (i in 0 until musics.length()) {
                    val item = musics.optJSONObject(i) ?: continue
                    val id = item.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val title = item.optString("songName").ifBlank { "未知歌曲" }
                    val artistText = item.optString("artist")
                    val artists = artistText.split(",", "、", "/").map { it.trim() }.filter { it.isNotEmpty() }
                    val cpid = item.optString("copyrightId").takeIf { it.isNotBlank() } ?: id
                    val artwork = item.optString("cover").takeIf { it.startsWith("http") }
                    val track = SourceTrack(
                        identity = TrackIdentity(descriptor.id, null, id),
                        title = title,
                        artists = artists,
                        artworkUrl = artwork,
                        opaqueData = mapOf("copyrightId" to cpid),
                    )
                    add(
                        SourceTrackDetails(
                            track = track,
                            stableId = "migu:$id",
                            album = item.optString("albumName"),
                            artwork = SourceArtwork(url = artwork),
                            artistsText = artistText,
                            payload = SourcePayload("musicone.migu", 1, cpid),
                            qualities = listOf(SourceAudioQuality("STANDARD", "标准音质")),
                        )
                    )
                }
            }
            val pageNo = json.optInt("pageNo", page)
            val total = json.optInt("pgt", 0)
            val next = if (total > 0 && pageNo * request.limit < total) (page + 1).toString() else null
            return SourceSearchResult(tracks = tracks, nextCursor = next)
        }
    }

    override val mediaPlayback: SourceMediaPlayback = object : SourceMediaPlayback {
        override val defaultQualityId = "STANDARD"

        override suspend fun qualities(track: SourceTrackDetails) =
            listOf(SourceAudioQuality("STANDARD", "标准音质"))

        override suspend fun resolve(request: SourcePlaybackRequest): SourcePlaybackResource {
            val cpid = request.track.payload.encoded.ifBlank {
                request.track.track.opaqueData["copyrightId"].orEmpty()
            }
            require(cpid.isNotBlank()) { "缺少咪咕版权歌曲 ID，无法解析播放地址" }
            val detail = getJson(
                "https://m.music.migu.cn/migu/remoting/cms_detail_tag?cpid=${encode(cpid)}",
                mapOf(
                    "Referer" to "https://m.music.migu.cn/migu/l/?s=149&p=163&c=5200&j=l&id=${encode(cpid)}",
                    "X-Requested-With" to "XMLHttpRequest",
                )
            ).optJSONObject("data") ?: throw IllegalStateException("咪咕未返回歌曲播放信息")
            val audioUrl = sequenceOf("listenUrl", "listenQq", "lisCr")
                .map { detail.optString(it) }
                .firstOrNull { it.startsWith("https://") || it.startsWith("http://") }
                ?: throw IllegalStateException("该歌曲当前没有可用的标准音质播放地址")
            return SourcePlaybackResource(
                address = PlaybackAddress(
                    url = audioUrl,
                    cacheIdentity = request.track.stableId,
                ),
                qualityId = "STANDARD",
                format = "",
            )
        }

        override suspend fun recover(
            request: SourcePlaybackRequest,
            previous: SourcePlaybackResource,
        ) = resolve(request)

        override suspend fun availability(tracks: List<SourceTrackDetails>) =
            tracks.map { TrackAccessInfo() }
    }

    override fun initialize(environment: SourceEnvironment) = Unit
    override fun close() = Unit
    @Composable override fun Content(route: SourceRoute) = Unit

    private suspend fun getJson(url: String, headers: Map<String, String> = emptyMap()): JSONObject =
        withContext(Dispatchers.IO) {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 12_000
                readTimeout = 15_000
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json, text/javascript, */*; q=0.01")
                headers.forEach { (key, value) -> setRequestProperty(key, value) }
            }
            try {
                val status = connection.responseCode
                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                if (status !in 200..299) throw IllegalStateException("咪咕接口 HTTP $status")
                JSONObject(body)
            } finally {
                connection.disconnect()
            }
        }

    private fun encode(value: String) = URLEncoder.encode(value, "UTF-8")

    private companion object {
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"
    }
}
