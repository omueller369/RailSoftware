/* Gemeinsame Verarbeitung für Versionsprüfung und bestehende Installationen. */
package de.lokzeitleiste.app.portal
import java.net.URI
object UpdatePolicy {
    const val RELEASES_URL = "https://api.github.com/repos/omueller369/RailSoftware/releases?per_page=20"
    val channels = setOf("stable", "prerelease", "test")
    fun channelUrl(channel:String):String {
        require(channel in channels)
        return "https://github.com/omueller369/RailSoftware/releases/download/updates-$channel/update.json"
    }
    fun channelCandidate(selected:String, declared:String, code:Int, installed:Int):Boolean =
        selected in channels && selected == declared && code > installed
    fun ownReleaseUrl(value:String):Boolean = runCatching {
        val uri=URI(value)
        allowedUrl(value) && uri.host=="github.com" && uri.path.startsWith("/omueller369/RailSoftware/releases/download/") && uri.query==null && uri.fragment==null
    }.getOrDefault(false)
    fun releaseVersion(tag:String):Int? {
        val match=Regex("android-test-([1-9][0-9]*)").matchEntire(tag)?:return null
        val number=match.groupValues[1].toLongOrNull()?:return null
        return if(number<=2099900000L)(100000L+number).toInt() else null
    }
    fun allowedUrl(value:String):Boolean=runCatching {
        val uri=URI(value)
        uri.scheme=="https" && uri.rawUserInfo==null && uri.port in listOf(-1,443) && uri.host in listOf("api.github.com","github.com","release-assets.githubusercontent.com","objects.githubusercontent.com")
    }.getOrDefault(false)
}
