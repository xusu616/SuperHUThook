package dev.xvsu.hutwatch

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Process
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileNotFoundException

/** Target apps can read feature switches and publish their own hook diagnostics. */
class ModuleStateProvider : ContentProvider() {
    private val lock = Any()

    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val context = requireNotNull(context)
        val caller = Binder.getCallingUid()
        val packages = context.packageManager.getPackagesForUid(caller).orEmpty()
        require(caller == Process.myUid() || packages.any { it == HUT || it == SUPER_HUT })
        val prefs = context.modulePreferences()
        if (method == "settings") {
            return Bundle().apply {
                for (feature in Feature.entries) putBoolean(feature.key, prefs.getBoolean(feature.key, feature.defaultEnabled))
                putString(LOG_LEVEL, prefs.getString(LOG_LEVEL, ModuleLogLevel.INFO.name))
                if (caller == Process.myUid() || HUT in packages) {
                    putString(WALLPAPER, prefs.getString(WALLPAPER, null))
                    putInt(WALLPAPER_OPACITY, prefs.getInt(WALLPAPER_OPACITY, DEFAULT_OPACITY))
                    putInt(WALLPAPER_NIGHT_SCRIM, prefs.getInt(WALLPAPER_NIGHT_SCRIM, DEFAULT_NIGHT_SCRIM))
                }
            }
        }
        if (method == "device_code" || method == "save_device_code") {
            require(caller == Process.myUid() || HUT in packages) { "设备码配置仅供智慧工大使用" }
            if (method == "device_code") return Bundle().apply {
                putString(DEVICE_CODE, prefs.getString(DEVICE_CODE, ""))
            }
            val value = requireNotNull(extras?.getString(DEVICE_CODE))
            require(isValidDeviceCode(value)) { "设备码必须为空或六位数字" }
            val saved = synchronized(lock) { prefs.edit().putString(DEVICE_CODE, value).commit() }
            if (saved) context.contentResolver.notifyChange(deviceCodeUri, null)
            return Bundle().apply { putBoolean("saved", saved) }
        }
        if (method == "card_layout" || method == "save_card_layout") {
            require(caller == Process.myUid() || HUT in packages) { "余额卡片布局仅供智慧工大使用" }
            if (method == "card_layout") {
                val defaults = BalanceCardLayout()
                val legacyScale = prefs.getFloat(CARD_PREFIX + "scale", 1f)
                return BalanceCardLayout(
                    prefs.getFloat(CARD_PREFIX + "x", defaults.x),
                    prefs.getFloat(CARD_PREFIX + "y", defaults.y),
                    prefs.getFloat(CARD_PREFIX + "width_dp", defaults.widthDp) * legacyScale,
                    prefs.getFloat(CARD_PREFIX + "height_dp", defaults.heightDp) * legacyScale,
                    prefs.getBoolean(CARD_PREFIX + "collapsed", defaults.collapsed)
                ).toBundle()
            }
            val layout = requireNotNull(extras).cardLayout()
            require(layout.isValid()) { "无效的余额卡片布局" }
            val saved = synchronized(lock) {
                prefs.edit().putFloat(CARD_PREFIX + "x", layout.x).putFloat(CARD_PREFIX + "y", layout.y)
                    .putFloat(CARD_PREFIX + "width_dp", layout.widthDp)
                    .putFloat(CARD_PREFIX + "height_dp", layout.heightDp)
                    .remove(CARD_PREFIX + "scale")
                    .putBoolean(CARD_PREFIX + "collapsed", layout.collapsed).commit()
            }
            return Bundle().apply { putBoolean("saved", saved) }
        }
        require(method == "report")
        val point = requireNotNull(HookPoint.entries.find { it.id == arg })
        require(point.host in packages) { "只能报告本应用的 Hook 状态" }
        val values = requireNotNull(extras)
        val stage = values.getString("stage")
        require(stage in listOf("installed", "hit", "error"))
        val now = System.currentTimeMillis()
        synchronized(lock) {
            val editor = prefs.edit()
            when (stage) {
                "installed" -> editor.putLong("${point.id}.installed", now).remove("${point.id}.error")
                "hit" -> editor.putLong("${point.id}.hits", prefs.getLong("${point.id}.hits", 0) + 1)
                    .putLong("${point.id}.lastHit", now)
                "error" -> editor.putString("${point.id}.error", values.getString("error")?.take(120))
            }
            editor.apply()
        }
        context.contentResolver.notifyChange(stateUri.buildUpon().appendPath("hooks").build(), null)
        return Bundle.EMPTY
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val app = requireNotNull(context)
        val caller = Binder.getCallingUid()
        if (caller != Process.myUid() && HUT !in app.packageManager.getPackagesForUid(caller).orEmpty())
            throw SecurityException("背景图片仅供智慧工大使用")
        val name = app.modulePreferences().getString(WALLPAPER, null)
        if (mode != "r" || name == null || uri != wallpaperUri(name)) throw FileNotFoundException()
        return ParcelFileDescriptor.open(File(app.wallpaperDirectory(), name), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
        selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()
}
