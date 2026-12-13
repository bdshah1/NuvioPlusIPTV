package com.nuvio.tv.updater

import android.os.Build
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.updater.model.AppUpdate
import java.net.InetAddress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

internal object HomeTvUpdateFeed {
    const val HOST = "nuvio-tv-updates-apps.shahus.bid"
    private const val BASE_URL = "https://$HOST"

    val enabled get() = BuildConfig.APPLICATION_ID == "bid.shahus.nuviohome.tv"

    // TVs that use the router's DNS can reach the stable LAN VIP with normal HTTPS verification.
    fun clientFrom(client: OkHttpClient): OkHttpClient = client.newBuilder()
        .dns(object : Dns {
            override fun lookup(hostname: String): List<InetAddress> =
                if (hostname == HOST) listOf(InetAddress.getByName("192.168.2.25"))
                else client.dns.lookup(hostname)
        })
        .followRedirects(false)
        .build()

    suspend fun latest(client: OkHttpClient, channel: UpdateChannel): AppUpdate = withContext(Dispatchers.IO) {
        val request = Request.Builder().url("$BASE_URL/latest.json").build()
        client.newCall(request).execute().use { response ->
            if (response.code == 404) throw NoEligibleUpdateException(channel)
            if (!response.isSuccessful) error("Couldn't check for home TV updates (${response.code})")
            val json = JSONObject(response.body?.string() ?: error("Empty home TV update response"))
            val version = json.getString("versionName")
            val build = VersionUtils.homeBuildNumber(version)
            if (VersionUtils.parse(version) == null || build == null || build != json.getInt("versionCode")) {
                error("Home TV update has an invalid version")
            }
            val armv7 = json.optJSONObject("armv7")?.takeIf { Build.SUPPORTED_ABIS.firstOrNull() == "armeabi-v7a" }
            val asset = armv7 ?: json
            val size = asset.getLong("size").takeIf { it > 0 }
                ?: error("Home TV update has an invalid APK size")
            val sha256 = Checksum.fromDigest(asset.getString("sha256"))
                ?: error("Home TV update has no SHA-256 digest")
            val suffix = if (armv7 != null) "-armv7" else ""
            val name = "Nuvio-Home-TV-$build$suffix.apk"
            AppUpdate(
                tag = version,
                title = "Nuvio Home TV $version",
                notes = json.optString("notes"),
                releaseUrl = null,
                assetName = name,
                assetUrl = "$BASE_URL/apk/$name",
                assetSizeBytes = size,
                assetSha256 = sha256
            )
        }
    }
}
