// Checks of Birga's safe internet: which pages open, the video player's address, and the links a
// parent pastes (Web.kt and Links.kt have no Android in them, so they run on any computer):
//   kotlinc app/src/main/java/uz/famillyapp/child/Web.kt app/src/main/java/uz/famillyapp/lib/Links.kt checks/WebTest.kt -d out
//   kotlin -cp out WebTestKt
import uz.famillyapp.child.*
import uz.famillyapp.lib.Links

var failed = 0
fun check(name: String, ok: Boolean) { if (!ok) { failed++; println("FAIL: $name") } else println("ok: $name") }

fun main() {
    val kitob = WebItem("site", "kitob.uz", "Kitob", "Adabiyot")
    val khan = WebItem("site", "khanacademy.org", "Khan Academy", "")
    val sites = listOf(kitob, khan)

    check("the site itself", Web.siteAllowed("kitob.uz", sites))
    check("with www", Web.siteAllowed("www.kitob.uz", sites))
    check("a subdomain", Web.siteAllowed("uz.khanacademy.org", sites))
    check("capitals and a trailing dot", Web.siteAllowed("Kitob.UZ.", sites))
    check("another site", !Web.siteAllowed("youtube.com", sites))
    check("a look-alike ending", !Web.siteAllowed("evilkitob.uz", sites))
    check("the name inside another domain", !Web.siteAllowed("kitob.uz.evil.com", sites))
    check("no host", !Web.siteAllowed(null, sites) && !Web.siteAllowed("", sites))
    check("videos are not sites", !Web.siteAllowed("youtube.com", listOf(WebItem("video", "youtube.com", "", ""))))
    check("pages are http and https", Web.isPage("https") && Web.isPage("http") && !Web.isPage("intent") && !Web.isPage("file") && !Web.isPage(null))

    val video = WebItem("video", "dQw4w9WgXcQ", "Dars 1", "Ingliz tili")
    check("video player", Web.embed(video) == "https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ?rel=0&modestbranding=1&playsinline=1&fs=1")
    check("playlist player", Web.embed(WebItem("playlist", "PLabcdefghij12", "", ""))!!.contains("videoseries?list=PLabcdefghij12"))
    check("channel = its uploads", Web.embed(WebItem("channel", "UC" + "a".repeat(22), "", ""))!!.contains("list=UU" + "a".repeat(22)))
    check("a site has no player", Web.embed(kitob) == null && Web.playerPage(kitob) == null)
    check("the player page names Birga as its origin", Web.playerPage(video)!!.contains("&origin=" + Web.PLAYER_ORIGIN))

    val now = 1_000_000L
    val allowed = Allowed(sites = sites, videos = listOf(video, WebItem("video", "aaaaaaaaaaa", "Multfilm", "")), studySubject = "ingliz tili", studyUntil = now + 1)
    check("study time: only its subject, any case", allowed.open(allowed.videos, now) == listOf(video))
    check("study time: no site of that subject", allowed.open(allowed.sites, now).isEmpty())
    check("after study time: everything", allowed.open(allowed.videos, now + 1).size == 2)
    check("study with no subject: everything that has a subject", allowed.copy(studySubject = "").open(allowed.sites, now) == listOf(kitob))

    check("watch link", Links.youtube("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=42s") == Links.YouTube("video", "dQw4w9WgXcQ"))
    check("share link", Links.youtube("https://youtu.be/dQw4w9WgXcQ?si=abc") == Links.YouTube("video", "dQw4w9WgXcQ"))
    check("phone link", Links.youtube("m.youtube.com/watch?v=dQw4w9WgXcQ") == Links.YouTube("video", "dQw4w9WgXcQ"))
    check("shorts", Links.youtube("https://youtube.com/shorts/dQw4w9WgXcQ") == Links.YouTube("video", "dQw4w9WgXcQ"))
    check("video in a playlist = the video", Links.youtube("https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=PLabcdefghij12")?.kind == "video")
    check("playlist", Links.youtube("https://www.youtube.com/playlist?list=PLabcdefghij12") == Links.YouTube("playlist", "PLabcdefghij12"))
    check("channel by id", Links.youtube("https://www.youtube.com/channel/UC" + "b".repeat(22)) == Links.YouTube("channel", "UC" + "b".repeat(22)))
    check("not YouTube", Links.youtube("https://vimeo.com/123") == null && Links.youtube("youtube.com.evil.com/watch?v=dQw4w9WgXcQ") == null)
    check("short id", Links.youtube("https://youtu.be/abc") == null)
    check("channel by @name", Links.youtubeHandle("https://www.youtube.com/@KhanAcademy/videos") == "@KhanAcademy")
    check("@name only on YouTube", Links.youtubeHandle("https://example.com/@KhanAcademy") == null)
    check("channel id in the page", Links.channelIdIn("<link rel=\"canonical\" href=\"https://www.youtube.com/channel/UC" + "c".repeat(22) + "\">") == "UC" + "c".repeat(22))
    check("channel id in the data", Links.channelIdIn("{\"externalId\":\"UC" + "d".repeat(22) + "\"}") == "UC" + "d".repeat(22))
    check("page title", Links.pageTitle("<meta property=\"og:title\" content=\"Tom &amp; Jerry\">") == "Tom & Jerry")
    check("no page title", Links.pageTitle("<title>x</title>") == null)

    check("site from a full address", Links.site("https://www.Kitob.uz/kitoblar?page=2") == "kitob.uz")
    check("site typed bare", Links.site("khanacademy.org") == "khanacademy.org")
    check("site with a port and a user part", Links.site("http://me@kitob.uz:8080/") == "kitob.uz")
    check("not a site", Links.site("kitob") == null && Links.site("hello world.uz") == null && Links.site("") == null)

    println(if (failed == 0) "ALL OK" else "FAILED: $failed")
    if (failed != 0) kotlin.system.exitProcess(1)
}
