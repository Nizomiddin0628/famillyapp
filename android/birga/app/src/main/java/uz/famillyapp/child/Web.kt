package uz.famillyapp.child

/**
 * Birga's own safe internet: the sites and YouTube videos the parent allows. No Android in this
 * file, so the checks run on any computer (checks/WebTest.kt).
 */
data class WebItem(val kind: String, val ref: String, val title: String, val subject: String) {
    val isSite: Boolean get() = kind == "site"
}

data class Allowed(
    val sites: List<WebItem> = emptyList(),
    val videos: List<WebItem> = emptyList(),
    val webFilter: Boolean = false,
    val youtubeFilter: Boolean = false,
    val studySubject: String = "",
    val studyUntil: Long? = null,
) {
    fun studying(now: Long): Boolean = studyUntil != null && studyUntil > now

    /** During study time only the items of its subject (all items that have a subject when none is set). */
    fun open(items: List<WebItem>, now: Long): List<WebItem> {
        if (!studying(now)) return items
        return items.filter { item ->
            if (studySubject.isBlank()) item.subject.isNotBlank() else item.subject.equals(studySubject, ignoreCase = true)
        }
    }
}

object Web {
    /** Whether a page on [host] may open: the allowed site itself or one of its subdomains (m.kitob.uz). */
    fun siteAllowed(host: String?, sites: List<WebItem>): Boolean {
        val name = host?.lowercase()?.trimEnd('.')?.removePrefix("www.") ?: return false
        if (name.isEmpty()) return false
        return sites.any { it.isSite && (name == it.ref || name.endsWith("." + it.ref)) }
    }

    /** Hosts a page of an allowed site loads its pictures and scripts from; they are not pages of their own. */
    fun isPage(scheme: String?): Boolean = scheme == "http" || scheme == "https"

    /** YouTube's player for one video, a playlist or a channel's uploads, without other videos at the end. */
    fun embed(item: WebItem): String? = when (item.kind) {
        "video" -> "https://www.youtube-nocookie.com/embed/${item.ref}?rel=0&modestbranding=1&playsinline=1&fs=1"
        "playlist" -> "https://www.youtube-nocookie.com/embed/videoseries?list=${item.ref}&rel=0&modestbranding=1&playsinline=1"
        // A channel's uploads are the playlist with the same id after "UU" instead of "UC".
        "channel" -> if (item.ref.startsWith("UC")) {
            "https://www.youtube-nocookie.com/embed/videoseries?list=UU${item.ref.substring(2)}&rel=0&modestbranding=1&playsinline=1"
        } else {
            null
        }
        else -> null
    }

    /** The page the player stands on: YouTube asks an app to name itself this way (https:// and its id). */
    const val PLAYER_ORIGIN = "https://uz.famillyapp.app"

    /** The player page with the video in it. */
    fun playerPage(item: WebItem): String? {
        val src = embed(item) ?: return null
        return "<!doctype html><html><head><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
            "<style>html,body{margin:0;height:100%;background:#000}iframe{border:0;width:100%;height:100%}</style></head>" +
            "<body><iframe src=\"$src&origin=$PLAYER_ORIGIN\" allow=\"autoplay; encrypted-media; fullscreen\" " +
            "allowfullscreen referrerpolicy=\"strict-origin-when-cross-origin\"></iframe></body></html>"
    }
}
