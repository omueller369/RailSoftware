/* Gemeinsame Verarbeitung für Versionsprüfung und bestehende Installationen. */
package de.lokzeitleiste.app.portal

import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.PackageInfo
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import de.lokzeitleiste.app.BuildConfig
import de.lokzeitleiste.app.LanguageRuntime
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Der Updatekanal verwendet getrennte öffentliche GitHub-Kanäle. Android bestätigt die Installation abschließend. */
class PortalUpdater(private val activity:ComponentActivity, private val autoOffer:Boolean=true) {
    companion object { private val downloadLock=Mutex() }
    private val prefs=activity.getSharedPreferences("portal_updates",0)
    private val directory=File(activity.cacheDir,"updates").apply { mkdirs() }
    var checking by mutableStateOf(false)
        private set
    var updateAvailable by mutableStateOf(false)
        private set
    private var failed=false
    private val nativeMessages=mutableMapOf<String,JSONObject>()
    private fun text(key:String):String {
        val code=LanguageRuntime.code.takeIf { it in LanguageRuntime.codes }?:"de"
        return nativeMessages.getOrPut(code) { JSONObject(activity.assets.open("tf-portal/native-updates/$code.json").bufferedReader().use { it.readText() }) }.getString(key)
    }
    private val channel:String get()=prefs.getString("channel","stable").takeIf { it in UpdatePolicy.channels }?:"stable"
    fun selectChannel(value:String) {
        require(value in UpdatePolicy.channels && !checking && GpsRecordingService.currentKey==null)
        if(value==channel)return
        // Ein vorgemerkter Download darf nicht in einen anderen Kanal gelangen.
        directory.listFiles()?.forEach { it.delete() }
        prefs.edit().putString("channel",value).remove("pending").remove("pending_channel").remove("checked").remove("published_version").apply()
        pending=null;offered=false;awaitingSettings=false;updateAvailable=false;failed=false
    }
    fun status():JSONObject=JSONObject().put("version",BuildConfig.VERSION_NAME).put("channel",channel).put("published_version",prefs.getString("published_version",null)).put("stable_history",JSONArray(prefs.getString("stable_history","[]"))).put("available",updateAvailable).put("checking",checking).put("failed",failed).put("gps_running",GpsRecordingService.currentKey!=null)
    private var offered=false
    private var awaitingSettings=false
    private var pending:File?=null
    private fun t(value:String)=LanguageRuntime.translate(value,LanguageRuntime.code)
    private fun message(value:String) { Toast.makeText(activity,t(value),Toast.LENGTH_LONG).show() }
    fun resume() {
        if(GpsRecordingService.currentKey!=null)return
        if(awaitingSettings) { awaitingSettings=false;if(activity.packageManager.canRequestPackageInstalls())pending?.let { install(it) };return }
        check(false)
    }
    fun check(manual:Boolean,force:Boolean=false) {
        if(GpsRecordingService.currentKey!=null) { if(manual)message("Bitte zuerst die GPS-Aufzeichnung beenden.");return }
        if(checking)return
        val filename=prefs.getString("pending",null)
        if(prefs.getString("pending_channel",null)==channel && filename!=null && filename.matches(Regex("update-[0-9]+\\.apk"))) {
            val file=File(directory,filename)
            if(file.exists() && runCatching { verified(file) }.getOrDefault(false)) { updateAvailable=true;if(manual||(autoOffer&&!offered))offer(file);return }
            updateAvailable=false;file.delete();prefs.edit().remove("pending").apply()
        }
        if(!manual && !force && System.currentTimeMillis()-prefs.getLong("checked",0)<6*3600000L)return
        prefs.edit().putLong("checked",System.currentTimeMillis()).apply();checking=true;failed=false
        val selected=channel
        activity.lifecycleScope.launch {
            try {
                val apk=withContext(Dispatchers.IO) { downloadLock.withLock { findAndDownload(selected) } }
                if(selected!=channel){apk?.delete();return@launch}
                if(apk==null) { updateAvailable=false;if(manual)message("Keine neuere Version im gewählten Kanal verfügbar.") }
                else { updateAvailable=true;prefs.edit().putString("pending",apk.name).putString("pending_channel",channel).apply();if((manual||autoOffer)&&GpsRecordingService.currentKey==null)offer(apk) }
            } catch(error:Exception) { failed=true;if(manual)message("Update-Prüfung fehlgeschlagen: "+(error.message?:"Keine Verbindung")) }
            finally { checking=false }
        }
    }
    private fun connect(value:String):HttpURLConnection {
        var next=value
        repeat(6) {
            require(UpdatePolicy.allowedUrl(next)) { "Ungültige Update-Adresse" }
            val connection=URL(next).openConnection() as HttpURLConnection
            connection.useCaches=false;connection.setRequestProperty("Cache-Control","no-cache");connection.instanceFollowRedirects=false;connection.connectTimeout=15000;connection.readTimeout=60000
            connection.setRequestProperty("User-Agent","LokZeitleiste-Android/${BuildConfig.VERSION_NAME}")
            if(connection.responseCode in listOf(301,302,303,307,308)) {
                val location=connection.getHeaderField("Location")?:error("Update-Weiterleitung fehlt")
                next=URL(URL(next),location).toString();connection.disconnect()
            } else { val code=connection.responseCode;if(code!=200){connection.disconnect();error("GitHub HTTP $code")};return connection }
        }
        error("Zu viele Update-Weiterleitungen")
    }
    private fun json(url:String):String {
        val connection=connect(url)
        return try { connection.inputStream.use { input->
            val output=java.io.ByteArrayOutputStream();val buffer=ByteArray(8192)
            while(true){val count=input.read(buffer);if(count<0)break;require(output.size()+count<=2*1024*1024);output.write(buffer,0,count)}
            String(output.toByteArray(),Charsets.UTF_8)
        } } finally { connection.disconnect() }
    }
    private fun channelMetadata(selected:String):JSONObject? {
        return try { JSONObject(json(UpdatePolicy.channelUrl(selected))) }
        catch(error:Exception) { if(error.message=="GitHub HTTP 404")null else throw error }
    }
    private fun findAndDownload(selected:String):File? {
        val metadata=channelMetadata(selected)
        // Die stabile Historie wird getrennt vom installierten Teststand geführt und lokal aufbewahrt.
        val stable=if(selected=="stable")metadata else runCatching { channelMetadata("stable") }.getOrNull()
        if(stable!=null && stable.optString("channel")=="stable")prefs.edit().putString("stable_history",stable.optJSONArray("history")?.toString()?:"[]").apply()
        prefs.edit().putString("published_version",metadata?.optString("version_name")).apply()
        if(metadata==null)return null
        require(metadata.optString("channel")==selected && metadata.optString("application_id")==BuildConfig.APPLICATION_ID)
        val latest=metadata.getInt("version_code")
        if(!UpdatePolicy.channelCandidate(selected,metadata.getString("channel"),latest,BuildConfig.VERSION_CODE))return null
        require(metadata.getString("sha256").matches(Regex("[a-f0-9]{64}")))
        val apkUrl=metadata.getString("apk_url")
        require(UpdatePolicy.ownReleaseUrl(apkUrl))
        val file=File(directory,"update-$latest.apk");val temporary=File(directory,"update.part")
        val connection=connect(apkUrl)
        try {
            val digest=MessageDigest.getInstance("SHA-256");var size=0L
            connection.inputStream.use { input->temporary.outputStream().use { output->val buffer=ByteArray(65536);while(true){val count=input.read(buffer);if(count<0)break;size+=count;require(size<=150*1024*1024) { "APK zu groß" };digest.update(buffer,0,count);output.write(buffer,0,count)} } }
            val hash=digest.digest().joinToString("") { "%02x".format(it) };require(hash==metadata.getString("sha256")) { "APK-Prüfsumme stimmt nicht" }
            require(verified(temporary,latest)) { "Paketname, Signatur oder Versionsnummer passt nicht zur installierten App" }
            if(file.exists())file.delete();require(temporary.renameTo(file));return file
        } finally { connection.disconnect();temporary.delete() }
    }
    @Suppress("DEPRECATION")
    private fun certificates(info:PackageInfo):Set<String> {
        val signatures=if(Build.VERSION.SDK_INT>=28)info.signingInfo?.apkContentsSigners else info.signatures
        return signatures.orEmpty().map { signature->MessageDigest.getInstance("SHA-256").digest(signature.toByteArray()).joinToString(""){"%02x".format(it)} }.toSet()
    }
    @Suppress("DEPRECATION")
    private fun verified(file:File,expected:Int?=null):Boolean {
        val flags=if(Build.VERSION.SDK_INT>=28)PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val installed=activity.packageManager.getPackageInfo(activity.packageName,flags)
        val apk=activity.packageManager.getPackageArchiveInfo(file.absolutePath,flags) ?: return false
        val code=if(Build.VERSION.SDK_INT>=28)apk.longVersionCode else apk.versionCode.toLong()
        return apk.packageName==activity.packageName && code>BuildConfig.VERSION_CODE && (expected==null||code==expected.toLong()) && certificates(apk).isNotEmpty() && certificates(apk)==certificates(installed)
    }
    private fun offer(file:File) {
        if(activity.isFinishing||activity.isDestroyed)return
        pending=file;offered=true
        AlertDialog.Builder(activity).setTitle(text("text_d9cba63e46f5")).setMessage(text("text_9c1af06ddfad"))
            .setPositiveButton(t("Update installieren")) { _,_->install(file) }.setNegativeButton(t("Später"),null).show()
    }
    private fun install(file:File) {
        if(GpsRecordingService.currentKey!=null){message("Bitte zuerst die GPS-Aufzeichnung beenden.");return}
        if(prefs.getString("pending_channel",null)!=channel){message("Update ist nicht für diese Installation geeignet.");return}
        if(!verified(file)){message("Update ist nicht für diese Installation geeignet.");return}
        if(!activity.packageManager.canRequestPackageInstalls()) {
            awaitingSettings=true;pending=file
            AlertDialog.Builder(activity).setTitle(t("App-Updates erlauben")).setMessage(text("text_3849edffade3"))
                .setPositiveButton(t("Einstellungen")) { _,_->activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+activity.packageName))) }.setNegativeButton(t("Abbrechen")) { _,_->awaitingSettings=false }.show();return
        }
        val uri=FileProvider.getUriForFile(activity,activity.packageName+".updates",file)
        runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }.onFailure { message("Android-Paketinstallation konnte nicht geöffnet werden.") }
    }
}
