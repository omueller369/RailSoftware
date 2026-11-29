/* Regressionstests für Versionsprüfung und bestehende Installationen. */
package de.lokzeitleiste.app.portal
import org.junit.Assert.*
import org.junit.Test
class UpdatePolicyTest {
    @Test fun updateChannelUsesRailSoftware() {
        assertEquals("https://api.github.com/repos/omueller369/RailSoftware/releases?per_page=20", UpdatePolicy.RELEASES_URL)
        assertTrue(UpdatePolicy.allowedUrl(UpdatePolicy.RELEASES_URL))
    }
    @Test fun releaseCodesAreMonotonicAndBounded() {
        assertEquals(100012,UpdatePolicy.releaseVersion("android-test-12"))
        for(tag in listOf("v0.11","android-test-0","android-test--1","android-test-1-extra","android-test-99999999999999999999"))assertNull(UpdatePolicy.releaseVersion(tag))
    }
    @Test fun channelsRemainIsolatedAndNeverDowngrade() {
        for(channel in UpdatePolicy.channels){
            assertEquals("https://github.com/omueller369/RailSoftware/releases/download/updates-$channel/update.json",UpdatePolicy.channelUrl(channel))
            assertTrue(UpdatePolicy.channelCandidate(channel,channel,100103,100102))
            assertFalse(UpdatePolicy.channelCandidate(channel,channel,100102,100102))
            assertFalse(UpdatePolicy.channelCandidate(channel,channel,100101,100102))
            for(other in UpdatePolicy.channels-channel)assertFalse(UpdatePolicy.channelCandidate(channel,other,100103,100102))
        }
        assertFalse(UpdatePolicy.channelCandidate("unknown","unknown",100103,100102))
        assertTrue(UpdatePolicy.ownReleaseUrl("https://github.com/omueller369/RailSoftware/releases/download/v0.28.33/LokZeitleiste-TF-Portal.apk"))
        assertFalse(UpdatePolicy.ownReleaseUrl("https://github.com/other/repo/releases/download/tag/package.apk"))
    }
    @Test fun downloadsOnlyFromExactHttpsGithubHosts() {
        assertTrue(UpdatePolicy.allowedUrl("https://github.com/omueller369/RailSoftware/releases/download/android-test-12/update.json"))
        assertTrue(UpdatePolicy.allowedUrl("https://release-assets.githubusercontent.com/signed.apk?token=temporary"))
        for(url in listOf("http://github.com/file","https://github.com.evil.test/file","https://github.com:444/file","https://user@github.com/file","file:///tmp/file","https://elsewhere.test/file"))assertFalse(url,UpdatePolicy.allowedUrl(url))
    }
}
