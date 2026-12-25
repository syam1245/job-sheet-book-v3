package com.example.jobsheetbook.data.local

import android.content.Context
import androidx.core.content.edit
import com.example.jobsheetbook.util.TechMechContact
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

enum class ThemeMode {
    SYSTEM, LIGHT, DARK
}

data class DashboardScrollState(
    val firstVisibleItemIndex: Int = 0,
    val firstVisibleItemScrollOffset: Int = 0,
    val jobsLimit: Int = 20
)

@Singleton
class AppPreferences @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)

    private val _themeMode = MutableStateFlow(
        ThemeMode.entries.getOrNull(prefs.getInt("theme_mode", ThemeMode.SYSTEM.ordinal))
            ?: ThemeMode.SYSTEM
    )
    val themeMode: StateFlow<ThemeMode> = _themeMode

    private val _techMechPhone = MutableStateFlow(
        prefs.getString(KEY_TECHMECH_PHONE, null)?.takeIf { it.isNotBlank() }
            ?: TechMechContact.ENQUIRY_PHONE
    )
    val techMechPhone: StateFlow<String> = _techMechPhone

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit { putInt("theme_mode", mode.ordinal) }
        _themeMode.value = mode
    }

    fun setTechMechPhone(phone: String) {
        val cleaned = phone.trim().ifBlank { TechMechContact.ENQUIRY_PHONE }
        prefs.edit { putString(KEY_TECHMECH_PHONE, cleaned) }
        _techMechPhone.value = cleaned
    }

    fun getDashboardScrollState(): DashboardScrollState {
        return DashboardScrollState(
            firstVisibleItemIndex = prefs.getInt(KEY_DASHBOARD_SCROLL_INDEX, 0).coerceAtLeast(0),
            firstVisibleItemScrollOffset = prefs.getInt(KEY_DASHBOARD_SCROLL_OFFSET, 0).coerceAtLeast(0),
            jobsLimit = prefs.getInt(KEY_DASHBOARD_JOBS_LIMIT, 20).coerceAtLeast(20)
        )
    }

    fun setDashboardScrollState(index: Int, offset: Int, jobsLimit: Int) {
        prefs.edit {
            putInt(KEY_DASHBOARD_SCROLL_INDEX, index.coerceAtLeast(0))
            putInt(KEY_DASHBOARD_SCROLL_OFFSET, offset.coerceAtLeast(0))
            putInt(KEY_DASHBOARD_JOBS_LIMIT, jobsLimit.coerceAtLeast(20))
        }
    }

    fun clearDashboardScrollState() {
        prefs.edit {
            remove(KEY_DASHBOARD_SCROLL_INDEX)
            remove(KEY_DASHBOARD_SCROLL_OFFSET)
            remove(KEY_DASHBOARD_JOBS_LIMIT)
        }
    }

    companion object {
        private const val KEY_DASHBOARD_SCROLL_INDEX = "dashboard_scroll_index"
        private const val KEY_DASHBOARD_SCROLL_OFFSET = "dashboard_scroll_offset"
        private const val KEY_DASHBOARD_JOBS_LIMIT = "dashboard_jobs_limit"
        private const val KEY_TECHMECH_PHONE = "techmech_enquiry_phone"
    }
}
