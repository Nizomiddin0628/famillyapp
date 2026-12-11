package uz.famillyapp.lib

/**
 * What a parent pastes when adding a site or a YouTube video: any link the phone's share button
 * gives. No Android in this file (checks/WebTest.kt runs on any computer).
 */
object Links {
    /** kind ("video", "playlist", "channel") and YouTube's id. */
    data class YouTube(val kind: String, val ref: String)

    private val VIDEO_ID = Regex("^[A-Za-z0-9_-]{11}$")
    private val PLAYLIST_ID = Regex("^(?:PL|UU|OL|FL)[A-Za-z0-9_-]{10,64}$")
    private val CHANNEL_ID = Regex("^UC[A-Za-z0-9_-]{22}$")
    private val DOMAIN = Regex("^(?=.{4,120}$)([a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+(?:[a-z]{2,63}|xn--[a-z0-9-]{2,59})$")

    private fun parts(text: String): Triple<String, String, Map<String, String>>? {
        var value = text.trim()
        if (value.isEmpty() || value.any { it.isWhitespace() }) return null
        value = value.replace(Regex("^[A-Za-z][A-Za-z0-9+.-]*://"), "")
        val cut = value.indexOfFirst { it == '/' || it == '?' || it == '#' }
        val host = (if (cut < 0) value else value.substring(0, cut)).substringAfterLast('@').substringBefore(':').lowercase().trimEnd('.')
        val rest = if (cut < 0) "" else value.substring(cut)
        val path = rest.substringBefore('?').substringBefore('#')
        val query = rest.substringAfter('?', "").substringBefore('#')
        val params = query.split('&').filter { it.contains('=') }.associate { it.substringBefore('=') to it.substringAfter('=') }
        return Triple(host.removePrefix("www.").removePrefix("m."), path, params)
    }

    /**
     * youtube.com/watch?v=…, youtu.be/…, /shorts/…, /live/…, /embed/…, /playlist?list=…,
     * /channel/UC…. A channel's @name needs a look at YouTube (see [channelIdIn]); null here.
     */
    fun youtube(text: String): YouTube? {
        val (host, path, params) = parts(text) ?: return null
        val segments = path.split('/').filter { it.isNotEmpty() }
        if (host == "youtu.be") {
            val id = segments.firstOrNull() ?: return null
            return if (VIDEO_ID.matches(id)) YouTube("video", id) else null
        }
        if (host != "youtube.com" && host != "music.youtube.com" && host != "youtube-nocookie.com") return null
        val video = params["v"]
        if (video != null && VIDEO_ID.matches(video)) return YouTube("video", video)
        if (segments.size >= 2 && segments[0] in setOf("shorts", "live", "embed", "v") && VIDEO_ID.matches(segments[1])) {
            return YouTube("video", segments[1])
        }
        val list = params["list"]
        if (list != null && PLAYLIST_ID.matches(list)) return YouTube("playlist", list)
        if (segments.size >= 2 && segments[0] == "channel" && CHANNEL_ID.matches(segments[1])) return YouTube("channel", segments[1])
        return null
    }

    /** A YouTube channel page by its @name, which only YouTube can turn into the channel's id. */
    fun youtubeHandle(text: String): String? {
        val (host, path, _) = parts(text) ?: return null
        if (host != "youtube.com") return null
        val first = path.split('/').firstOrNull { it.isNotEmpty() } ?: return null
        return if (first.startsWith("@") && first.length in 2..101) first else null
    }

    /** The channel's id in the page YouTube gives for its @name (its address in the page's head). */
    fun channelIdIn(page: String): String? =
        Regex("youtube\\.com/channel/(UC[A-Za-z0-9_-]{22})").find(page)?.groupValues?.get(1)
            ?: Regex("\"(?:externalId|channelId)\":\"(UC[A-Za-z0-9_-]{22})\"").find(page)?.groupValues?.get(1)

    /** The name a page gives itself for sharing (og:title), as plain text; null when it has none. */
    fun pageTitle(page: String): String? {
        val raw = Regex("<meta[^>]+property=\"og:title\"[^>]+content=\"([^\"]{1,300})\"").find(page)?.groupValues?.get(1)
            ?: return null
        val text = raw.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">").trim()
        return text.take(120).ifEmpty { null }
    }

    /** "https://www.Kitob.uz/kitoblar?page=2" -> "kitob.uz"; null when it is not a site's address. */
    fun site(text: String): String? {
        val (host, _, _) = parts(text) ?: return null
        val name = host.removePrefix("www.")
        return if (DOMAIN.matches(name)) name else null
    }
}
