package com.example.internet_freiheit.data.apps

import com.example.internet_freiheit.domain.engine.DefaultRules
import androidx.core.net.toUri
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Build
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Telephony
import android.telecom.TelecomManager
import android.view.inputmethod.InputMethodManager
import com.example.internet_freiheit.domain.model.AppCategory
import com.example.internet_freiheit.domain.model.InstalledApp
import com.example.internet_freiheit.domain.repository.InstalledAppRepository
import com.example.internet_freiheit.domain.time.ClockSource
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class InstalledAppRepositoryImpl @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val clock: ClockSource,
) : InstalledAppRepository {

    private val packageManager: PackageManager = context.packageManager
    private val mutex = Mutex()

    @Volatile
    private var snapshot: Snapshot? = null
    private val singleAppCache = ConcurrentHashMap<String, CachedApp>()

    private class Snapshot(
        val createdAt: Long,
        val roles: DeviceRoles,
        val launchablePackages: Set<String>,
        val apps: List<InstalledApp>,
    )

    private class CachedApp(val app: InstalledApp?, val createdAt: Long)

    private data class DeviceRoles(
        val essential: Set<String>,
        /** Phone, SMS, contacts and clock apps. */
        val defaultWhitelist: Set<String>,
        /** Every app that can take a photo, including third-party ones such as Snapchat. */
        val cameras: Set<String>,
        val communication: Set<String>,
        val browsers: Set<String>,
    )

    override suspend fun getLaunchableApps(forceRefresh: Boolean): List<InstalledApp> =
        currentSnapshot(forceRefresh).apps

    override suspend fun getApp(packageName: String): InstalledApp? {
        val now = clock.elapsedRealtime()
        singleAppCache[packageName]?.takeIf { now - it.createdAt < CACHE_TTL_MILLIS }?.let { return it.app }
        val snap = currentSnapshot(forceRefresh = false)
        val app = snap.apps.firstOrNull { it.packageName == packageName }
            ?: withContext(Dispatchers.IO) { loadSingle(packageName, snap) }
        singleAppCache[packageName] = CachedApp(app, now)
        return app
    }

    private suspend fun currentSnapshot(forceRefresh: Boolean): Snapshot = mutex.withLock {
        val now = clock.elapsedRealtime()
        val cached = snapshot
        if (!forceRefresh && cached != null && now - cached.createdAt < CACHE_TTL_MILLIS) return cached
        withContext(Dispatchers.IO) { loadSnapshot(now) }.also {
            snapshot = it
            singleAppCache.clear()
        }
    }

    private fun loadSnapshot(now: Long): Snapshot {
        val roles = loadRoles()
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val launchable = queryActivities(launcherIntent)
            .mapTo(mutableSetOf()) { it.activityInfo.packageName }
            .apply { remove(context.packageName) }
        val apps = launchable.mapNotNull { pkg ->
            applicationInfo(pkg)?.let { toInstalledApp(it, roles, hasLauncherEntry = true) }
        }.sortedBy { it.label.lowercase() }
        return Snapshot(now, roles, launchable, apps)
    }

    private fun loadSingle(packageName: String, snap: Snapshot): InstalledApp? {
        val info = applicationInfo(packageName) ?: return null
        return toInstalledApp(info, snap.roles, hasLauncherEntry = packageName in snap.launchablePackages)
    }

    private fun toInstalledApp(info: ApplicationInfo, roles: DeviceRoles, hasLauncherEntry: Boolean): InstalledApp {
        val pkg = info.packageName
        val isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
            (info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
        val isPreinstalled = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        val category = inferCategory(info, roles, isSystem)
        return InstalledApp(
            packageName = pkg,
            label = info.loadLabel(packageManager).toString(),
            isSystemApp = isSystem,
            inferredCategory = category,
            // Packages without launcher entry can only be reached through other apps (dialogs, pickers).
            isEssential = pkg in roles.essential || !hasLauncherEntry,
            isDefaultWhitelisted = DefaultRules.suggestsAlwaysAllowed(
                category = category,
                isToolApp = pkg in roles.defaultWhitelist,
                isPreinstalledCamera = pkg in roles.cameras && isPreinstalled,
            ),
        )
    }

    private fun inferCategory(info: ApplicationInfo, roles: DeviceRoles, isSystem: Boolean): AppCategory {
        val pkg = info.packageName
        KNOWN_CATEGORIES[pkg]?.let { return it }
        return when {
            pkg in roles.browsers -> AppCategory.BROWSER
            pkg in roles.communication -> AppCategory.COMMUNICATION
            pkg in roles.defaultWhitelist -> AppCategory.UTILITY
            info.category == ApplicationInfo.CATEGORY_GAME -> AppCategory.GAME
            info.category == ApplicationInfo.CATEGORY_SOCIAL -> AppCategory.SOCIAL_MEDIA
            info.category == ApplicationInfo.CATEGORY_VIDEO ||
                info.category == ApplicationInfo.CATEGORY_AUDIO ||
                info.category == ApplicationInfo.CATEGORY_NEWS -> AppCategory.ENTERTAINMENT
            info.category == ApplicationInfo.CATEGORY_PRODUCTIVITY ||
                info.category == ApplicationInfo.CATEGORY_MAPS ||
                info.category == ApplicationInfo.CATEGORY_ACCESSIBILITY -> AppCategory.UTILITY
            info.category == ApplicationInfo.CATEGORY_IMAGE -> AppCategory.UTILITY
            isSystem -> AppCategory.SYSTEM
            else -> AppCategory.OTHER
        }
    }

    private fun loadRoles(): DeviceRoles {
        val launchers = packagesFor(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
        val dialer = context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage
        val sms = Telephony.Sms.getDefaultSmsPackage(context)
        val keyboards = context.getSystemService(InputMethodManager::class.java)
            ?.enabledInputMethodList
            ?.mapTo(mutableSetOf()) { it.packageName }
            .orEmpty()
        val dialers = packagesFor(Intent(Intent.ACTION_DIAL)) + listOfNotNull(dialer)
        val smsApps = packagesFor(Intent(Intent.ACTION_SENDTO, "smsto:".toUri())) + listOfNotNull(sms)
        val contacts = packagesFor(Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI))
        val cameras = packagesFor(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
        val clocks = packagesFor(Intent(AlarmClock.ACTION_SHOW_ALARMS))
        val browsers = packagesFor(
            Intent(Intent.ACTION_VIEW, "http://www.example.com".toUri()).addCategory(Intent.CATEGORY_BROWSABLE),
        ) - context.packageName

        val essential = buildSet {
            add(context.packageName)
            addAll(SYSTEM_ESSENTIALS)
            addAll(launchers)
            addAll(keyboards)
            dialer?.let(::add)
        }
        return DeviceRoles(
            essential = essential,
            defaultWhitelist = (dialers + smsApps + contacts + clocks).toSet(),
            cameras = cameras,
            communication = (dialers + smsApps + contacts).toSet(),
            browsers = browsers,
        )
    }

    private fun packagesFor(intent: Intent): Set<String> =
        queryActivities(intent).mapTo(mutableSetOf()) { it.activityInfo.packageName }

    private fun queryActivities(intent: Intent): List<ResolveInfo> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.queryIntentActivities(
                intent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()),
            )
        } else {
            @Suppress("DEPRECATION")
            packageManager.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        }

    private fun applicationInfo(packageName: String): ApplicationInfo? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            packageManager.getApplicationInfo(packageName, 0)
        }
    } catch (e: PackageManager.NameNotFoundException) {
        null
    }

    private companion object {
        const val CACHE_TTL_MILLIS = 5 * 60 * 1_000L

        val SYSTEM_ESSENTIALS = setOf(
            "android",
            "com.android.systemui",
            "com.android.settings",
            "com.android.phone",
            "com.android.server.telecom",
            "com.android.emergency",
            "com.google.android.apps.safetyhub",
            "com.android.vpndialogs",
            "com.android.permissioncontroller",
            "com.google.android.permissioncontroller",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
        )

        /** Well-known apps whose Play category metadata is missing or too coarse. */
        val KNOWN_CATEGORIES: Map<String, AppCategory> = mapOf(
            "com.google.android.youtube" to AppCategory.ENTERTAINMENT,
            "com.google.android.apps.youtube.kids" to AppCategory.ENTERTAINMENT,
            "com.netflix.mediaclient" to AppCategory.ENTERTAINMENT,
            "com.disney.disneyplus" to AppCategory.ENTERTAINMENT,
            "com.amazon.avod.thirdpartyclient" to AppCategory.ENTERTAINMENT,
            "com.spotify.music" to AppCategory.ENTERTAINMENT,
            "tv.twitch.android.app" to AppCategory.ENTERTAINMENT,
            "com.zhiliaoapp.musically" to AppCategory.SOCIAL_MEDIA,
            "com.ss.android.ugc.trill" to AppCategory.SOCIAL_MEDIA,
            "com.instagram.android" to AppCategory.SOCIAL_MEDIA,
            "com.snapchat.android" to AppCategory.SOCIAL_MEDIA,
            "com.facebook.katana" to AppCategory.SOCIAL_MEDIA,
            "com.twitter.android" to AppCategory.SOCIAL_MEDIA,
            "com.reddit.frontpage" to AppCategory.SOCIAL_MEDIA,
            "com.discord" to AppCategory.SOCIAL_MEDIA,
            "com.pinterest" to AppCategory.SOCIAL_MEDIA,
            "com.whatsapp" to AppCategory.COMMUNICATION,
            "org.telegram.messenger" to AppCategory.COMMUNICATION,
            "org.thoughtcrime.securesms" to AppCategory.COMMUNICATION,
            "com.google.android.apps.messaging" to AppCategory.COMMUNICATION,
            "com.duolingo" to AppCategory.LEARNING,
            "com.google.android.apps.classroom" to AppCategory.LEARNING,
            "org.khanacademy.android" to AppCategory.LEARNING,
            "com.anton" to AppCategory.LEARNING,
            "de.langenscheidt.dictionary" to AppCategory.LEARNING,
            "com.google.android.calculator" to AppCategory.LEARNING,
            "com.sec.android.app.popupcalculator" to AppCategory.LEARNING,
            "com.google.android.apps.translate" to AppCategory.LEARNING,
        )
    }
}
