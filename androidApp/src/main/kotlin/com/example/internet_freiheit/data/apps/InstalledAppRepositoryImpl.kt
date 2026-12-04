package com.example.internet_freiheit.data.apps

import com.example.internet_freiheit.domain.engine.DefaultRules
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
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
import android.util.LruCache
import com.example.internet_freiheit.di.IoDispatcher
import com.example.internet_freiheit.domain.model.AppCategory
import com.example.internet_freiheit.domain.model.InstalledApp
import com.example.internet_freiheit.domain.repository.InstalledAppRepository
import com.example.internet_freiheit.domain.time.ClockSource
import com.example.internet_freiheit.service.InternetBlockerVpnService
import com.example.internet_freiheit.ui.components.AppIconCache
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class InstalledAppRepositoryImpl @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val clock: ClockSource,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : InstalledAppRepository {

    private val packageManager: PackageManager = context.packageManager
    private val mutex = Mutex()
    private val invalidationVersion = AtomicLong(0L)

    @Volatile
    private var snapshot: Snapshot? = null
    private val singleAppCache = LruCache<String, CachedApp>(SINGLE_APP_CACHE_MAX_SIZE)

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            invalidationVersion.incrementAndGet()
            snapshot = null
            singleAppCache.evictAll()
            AppIconCache.clear()
            InternetBlockerVpnService.reconcile(context)
        }
    }

    init {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(context, packageReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    private class Snapshot(
        val createdAt: Long,
        val version: Long,
        val roles: DeviceRoles,
        val launchablePackages: Set<String>,
        val apps: List<InstalledApp>,
        val appsByPackage: Map<String, InstalledApp>,
    )

    private class CachedApp(val app: InstalledApp?, val createdAt: Long)

    private data class DeviceRoles(
        val essential: Set<String>,
        /** Phone, SMS, contacts and clock apps. */
        val defaultWhitelist: Set<String>,
        /** Preinstalled camera apps. */
        val cameras: Set<String>,
        val communication: Set<String>,
        val browsers: Set<String>,
    )

    override suspend fun getLaunchableApps(forceRefresh: Boolean): List<InstalledApp> =
        currentSnapshot(forceRefresh).apps

    override suspend fun getApp(packageName: String): InstalledApp? {
        val now = clock.elapsedRealtime()
        singleAppCache.get(packageName)?.takeIf { now - it.createdAt < CACHE_TTL_MILLIS }?.let { return it.app }
        val version = invalidationVersion.get()
        val snap = currentSnapshot(forceRefresh = false)
        val app = snap.appsByPackage[packageName]
            ?: withContext(ioDispatcher) { loadSingle(packageName, snap) }
        if (invalidationVersion.get() == version) {
            singleAppCache.put(packageName, CachedApp(app, now))
        }
        return app
    }

    private suspend fun currentSnapshot(forceRefresh: Boolean): Snapshot = mutex.withLock {
        val now = clock.elapsedRealtime()
        val version = invalidationVersion.get()
        val cached = snapshot
        if (!forceRefresh && cached != null && cached.version == version && now - cached.createdAt < CACHE_TTL_MILLIS) {
            return cached
        }
        withContext(ioDispatcher) { loadSnapshot(now, version) }.also {
            if (invalidationVersion.get() == version) {
                snapshot = it
                singleAppCache.evictAll()
            }
        }
    }

    private fun loadSnapshot(now: Long, version: Long): Snapshot {
        val roles = loadRoles()
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val infoByPackage = LinkedHashMap<String, ApplicationInfo>()
        for (resolved in queryActivities(launcherIntent)) {
            val activityInfo = resolved.activityInfo ?: continue
            val pkg = activityInfo.packageName ?: continue
            if (pkg == context.packageName || pkg in infoByPackage) continue
            val appInfo = activityInfo.applicationInfo ?: applicationInfo(pkg) ?: continue
            infoByPackage[pkg] = appInfo
        }
        val apps = infoByPackage.values
            .map { toInstalledApp(it, roles) }
            .sortedBy { it.label.lowercase() }
        val appsByPackage = apps.associateBy { it.packageName }
        return Snapshot(now, version, roles, infoByPackage.keys, apps, appsByPackage)
    }

    private fun loadSingle(packageName: String, snap: Snapshot): InstalledApp? {
        val info = applicationInfo(packageName) ?: return null
        val launcherIntent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setPackage(packageName)
        val hasLauncherEntry = queryActivities(launcherIntent).isNotEmpty()
        if (hasLauncherEntry && packageName !in snap.launchablePackages) {
            // A launchable package appeared after the snapshot was taken; drop the stale snapshot.
            snapshot = null
        }
        val browserIntent = Intent(Intent.ACTION_VIEW, "http://www.example.com".toUri())
            .addCategory(Intent.CATEGORY_BROWSABLE)
            .setPackage(packageName)
        val isBrowser = packageName != context.packageName && queryActivities(browserIntent).isNotEmpty()
        val roles = if (isBrowser && packageName !in snap.roles.browsers) {
            snap.roles.copy(browsers = snap.roles.browsers + packageName)
        } else {
            snap.roles
        }
        return toInstalledApp(info, roles)
    }

    private fun toInstalledApp(info: ApplicationInfo, roles: DeviceRoles): InstalledApp {
        val pkg = info.packageName
        val isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
            (info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
        val preinstalled = isPreinstalled(info)
        val category = inferCategory(info, roles, isSystem)
        return InstalledApp(
            packageName = pkg,
            label = info.loadLabel(packageManager).toString(),
            isSystemApp = isSystem,
            inferredCategory = category,
            isEssential = pkg in roles.essential,
            isDefaultWhitelisted = DefaultRules.suggestsAlwaysAllowed(
                category = category,
                isToolApp = pkg in roles.defaultWhitelist,
                isPreinstalledCamera = pkg in roles.cameras && preinstalled,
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
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val defaultLauncher = resolveDefaultActivity(homeIntent)
        val essentialLaunchers = packagesFor(homeIntent)
            .filterTo(mutableSetOf(), ::isPreinstalled)
            .apply { defaultLauncher?.let(::add) }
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
            .filterTo(mutableSetOf(), ::isPreinstalled)
        val clocks = packagesFor(Intent(AlarmClock.ACTION_SHOW_ALARMS))
        val browsers = packagesFor(
            Intent(Intent.ACTION_VIEW, "http://www.example.com".toUri()).addCategory(Intent.CATEGORY_BROWSABLE),
        ) - context.packageName

        val essential = buildSet {
            add(context.packageName)
            addAll(SYSTEM_ESSENTIALS)
            addAll(essentialLaunchers)
            addAll(keyboards)
            dialer?.let(::add)
        }
        val defaultWhitelist = buildSet {
            addAll(dialers.filter(::isPreinstalled))
            dialer?.let(::add)
            addAll(smsApps.filter(::isPreinstalled))
            sms?.let(::add)
            addAll(contacts.filter(::isPreinstalled))
            addAll(clocks.filter(::isPreinstalled))
        }
        return DeviceRoles(
            essential = essential,
            defaultWhitelist = defaultWhitelist,
            cameras = cameras,
            communication = (dialers + smsApps + contacts).toSet(),
            browsers = browsers,
        )
    }

    private fun isPreinstalled(info: ApplicationInfo): Boolean =
        (info.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0

    private fun isPreinstalled(packageName: String): Boolean =
        applicationInfo(packageName)?.let(::isPreinstalled) == true

    private fun resolveDefaultActivity(intent: Intent): String? {
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.resolveActivity(
                intent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()),
            )
        } else {
            @Suppress("DEPRECATION")
            packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        }
        return resolved?.activityInfo?.packageName?.takeUnless { it == "android" }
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
        const val SINGLE_APP_CACHE_MAX_SIZE = 128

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
