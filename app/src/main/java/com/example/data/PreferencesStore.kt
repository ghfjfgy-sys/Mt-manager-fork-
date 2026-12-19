package com.example.data

import android.content.Context
import android.content.SharedPreferences
import com.example.model.BookmarkItem
import com.example.model.FileCategory
import com.example.model.RecentFileItem
import com.example.model.SortField
import com.example.ui.theme.ThemeMode
import com.example.ui.theme.ThemeStyle
import org.json.JSONArray
import org.json.JSONObject

data class SavedSafMount(
    val treeUriString: String,
    val label: String
)

class PreferencesStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("dualdex_prefs", Context.MODE_PRIVATE)

    fun loadThemeMode(): ThemeMode {
        val raw = prefs.getString("theme_mode", ThemeMode.DARK.name)
        return runCatching { ThemeMode.valueOf(raw ?: ThemeMode.DARK.name) }
            .getOrDefault(ThemeMode.DARK)
    }

    fun saveThemeMode(mode: ThemeMode) {
        prefs.edit().putString("theme_mode", mode.name).apply()
    }

    fun loadThemeStyle(): ThemeStyle {
        val raw = prefs.getString("theme_style", ThemeStyle.DUALDEX.name)
        return runCatching { ThemeStyle.valueOf(raw ?: ThemeStyle.DUALDEX.name) }
            .getOrDefault(ThemeStyle.DUALDEX)
    }

    fun saveThemeStyle(style: ThemeStyle) {
        prefs.edit().putString("theme_style", style.name).apply()
    }

    fun loadShowHidden(): Boolean = prefs.getBoolean("show_hidden", true)

    fun saveShowHidden(show: Boolean) {
        prefs.edit().putBoolean("show_hidden", show).apply()
    }

    fun loadRootMode(): Boolean = prefs.getBoolean("root_mode", true)

    fun saveRootMode(enabled: Boolean) {
        prefs.edit().putBoolean("root_mode", enabled).apply()
    }

    fun loadShizukuMode(): Boolean = prefs.getBoolean("shizuku_mode", true)

    fun saveShizukuMode(enabled: Boolean) {
        prefs.edit().putBoolean("shizuku_mode", enabled).apply()
    }

    fun loadEditorFontSize(): Float = prefs.getFloat("editor_font_size", 13f)

    fun saveEditorFontSize(sizeSp: Float) {
        prefs.edit().putFloat("editor_font_size", sizeSp.coerceIn(9f, 24f)).apply()
    }

    fun hasAskedNotificationPerm(): Boolean = prefs.getBoolean("asked_notif_perm", false)

    fun setAskedNotificationPerm(asked: Boolean) {
        prefs.edit().putBoolean("asked_notif_perm", asked).apply()
    }

    fun loadAiReasoningLevel(): String = prefs.getString("ai_reasoning_level", "SMART") ?: "SMART"

    fun saveAiReasoningLevel(level: String) {
        prefs.edit().putString("ai_reasoning_level", level).apply()
    }

    fun loadAiAutoContinue(): Boolean = prefs.getBoolean("ai_auto_continue", true)

    fun saveAiAutoContinue(enabled: Boolean) {
        prefs.edit().putBoolean("ai_auto_continue", enabled).apply()
    }

    fun loadAiAutoApplyAndContinue(): Boolean = prefs.getBoolean("ai_auto_apply_continue", false)

    fun saveAiAutoApplyAndContinue(enabled: Boolean) {
        prefs.edit().putBoolean("ai_auto_apply_continue", enabled).apply()
    }

    fun loadDefaultKeystore(): String? = prefs.getString("default_keystore", null)

    fun saveDefaultKeystore(fileName: String?) {
        prefs.edit().apply {
            if (fileName.isNullOrBlank()) remove("default_keystore") else putString("default_keystore", fileName)
        }.apply()
    }

    fun loadSortField(): SortField {
        val raw = prefs.getString("sort_field", SortField.NAME.name)
        return runCatching { SortField.valueOf(raw ?: SortField.NAME.name) }
            .getOrDefault(SortField.NAME)
    }

    fun saveSortField(field: SortField) {
        prefs.edit().putString("sort_field", field.name).apply()
    }

    fun loadBookmarks(): List<BookmarkItem> {
        val json = prefs.getString("bookmarks", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            List(arr.length()) { idx ->
                val obj = arr.getJSONObject(idx)
                BookmarkItem(
                    label = obj.getString("label"),
                    path = obj.getString("path"),
                    addedAt = obj.optLong("addedAt", 0L)
                )
            }
        }.getOrDefault(emptyList())
    }

    fun saveBookmarks(items: List<BookmarkItem>) {
        val arr = JSONArray()
        items.forEach {
            arr.put(JSONObject().apply {
                put("label", it.label)
                put("path", it.path)
                put("addedAt", it.addedAt)
            })
        }
        prefs.edit().putString("bookmarks", arr.toString()).apply()
    }

    fun loadRecentFiles(): List<RecentFileItem> {
        val json = prefs.getString("recent_files", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            List(arr.length()) { idx ->
                val obj = arr.getJSONObject(idx)
                RecentFileItem(
                    name = obj.getString("name"),
                    path = obj.getString("path"),
                    category = runCatching {
                        FileCategory.valueOf(obj.getString("category"))
                    }.getOrDefault(FileCategory.OTHER),
                    openedAt = obj.optLong("openedAt", 0L)
                )
            }
        }.getOrDefault(emptyList())
    }

    fun saveRecentFiles(items: List<RecentFileItem>) {
        val arr = JSONArray()
        items.take(25).forEach {
            arr.put(JSONObject().apply {
                put("name", it.name)
                put("path", it.path)
                put("category", it.category.name)
                put("openedAt", it.openedAt)
            })
        }
        prefs.edit().putString("recent_files", arr.toString()).apply()
    }

    fun loadSafMounts(): List<SavedSafMount> {
        val json = prefs.getString("saf_mounts", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            List(arr.length()) { idx ->
                val obj = arr.getJSONObject(idx)
                SavedSafMount(
                    treeUriString = obj.getString("treeUri"),
                    label = obj.getString("label")
                )
            }
        }.getOrDefault(emptyList())
    }

    fun saveSafMounts(mounts: List<SavedSafMount>) {
        val arr = JSONArray()
        mounts.forEach {
            arr.put(JSONObject().apply {
                put("treeUri", it.treeUriString)
                put("label", it.label)
            })
        }
        prefs.edit().putString("saf_mounts", arr.toString()).apply()
    }

    fun loadSearchHistory(): List<String> {
        val json = prefs.getString("search_history", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            List(arr.length()) { idx -> arr.optString(idx) }
                .filter { it.isNotBlank() }
        }.getOrDefault(emptyList())
    }

    fun saveSearchHistory(queries: List<String>) {
        val arr = JSONArray()
        queries.distinct().take(10).forEach { arr.put(it) }
        prefs.edit().putString("search_history", arr.toString()).apply()
    }
}
