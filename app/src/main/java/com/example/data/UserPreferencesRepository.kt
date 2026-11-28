package com.example.data

import android.content.Context
import android.content.SharedPreferences
import com.example.model.ExpenseCategory
import com.example.model.PaymentSource
import com.example.util.Formatters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AppThemeMode(val label: String) {
    SYSTEM("System Default"),
    LIGHT("Light Mode"),
    DARK("Dark Mode");

    companion object {
        fun fromRaw(raw: String?): AppThemeMode =
            entries.firstOrNull { it.name == raw } ?: SYSTEM
    }
}

data class AppPreferences(
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val autoDetectUpiNotifications: Boolean = true,
    val defaultUpiSource: PaymentSource = PaymentSource.GPAY,
    val defaultCategory: ExpenseCategory = ExpenseCategory.FOOD,
    val currencySymbol: String = "₹"
)

class UserPreferencesRepository private constructor(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _preferencesFlow = MutableStateFlow(readPreferences())
    val preferencesFlow: StateFlow<AppPreferences> = _preferencesFlow.asStateFlow()

    init {
        Formatters.setCurrencySymbol(_preferencesFlow.value.currencySymbol)
    }

    private fun readPreferences(): AppPreferences {
        val theme = AppThemeMode.fromRaw(prefs.getString(KEY_THEME_MODE, AppThemeMode.SYSTEM.name))
        val autoDetect = prefs.getBoolean(KEY_AUTO_DETECT_UPI, true)
        val rawUpiSource = PaymentSource.fromRaw(
            prefs.getString(KEY_DEFAULT_UPI_SOURCE, PaymentSource.GPAY.name)
        )
        val defaultUpi = if (rawUpiSource.supportsUpiChannel()) rawUpiSource else PaymentSource.GPAY
        val defaultCat = ExpenseCategory.fromRaw(
            prefs.getString(KEY_DEFAULT_CATEGORY, ExpenseCategory.FOOD.name)
        )
        val currency = prefs.getString(KEY_CURRENCY_SYMBOL, "₹")?.takeIf { it.isNotBlank() } ?: "₹"

        return AppPreferences(
            themeMode = theme,
            autoDetectUpiNotifications = autoDetect,
            defaultUpiSource = defaultUpi,
            defaultCategory = defaultCat,
            currencySymbol = currency
        )
    }

    fun setThemeMode(mode: AppThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
        _preferencesFlow.value = _preferencesFlow.value.copy(themeMode = mode)
    }

    fun setAutoDetectUpiNotifications(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_DETECT_UPI, enabled).apply()
        _preferencesFlow.value = _preferencesFlow.value.copy(autoDetectUpiNotifications = enabled)
    }

    fun setDefaultUpiSource(source: PaymentSource) {
        val safeSource = if (source.supportsUpiChannel()) source else PaymentSource.GPAY
        prefs.edit().putString(KEY_DEFAULT_UPI_SOURCE, safeSource.name).apply()
        _preferencesFlow.value = _preferencesFlow.value.copy(defaultUpiSource = safeSource)
    }

    fun setDefaultCategory(category: ExpenseCategory) {
        prefs.edit().putString(KEY_DEFAULT_CATEGORY, category.name).apply()
        _preferencesFlow.value = _preferencesFlow.value.copy(defaultCategory = category)
    }

    fun setCurrencySymbol(symbol: String) {
        val clean = symbol.trim().ifBlank { "₹" }
        prefs.edit().putString(KEY_CURRENCY_SYMBOL, clean).apply()
        Formatters.setCurrencySymbol(clean)
        _preferencesFlow.value = _preferencesFlow.value.copy(currencySymbol = clean)
    }

    companion object {
        private const val PREFS_NAME = "mintledger_user_preferences"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_AUTO_DETECT_UPI = "auto_detect_upi_notifications"
        private const val KEY_DEFAULT_UPI_SOURCE = "default_upi_source"
        private const val KEY_DEFAULT_CATEGORY = "default_category"
        private const val KEY_CURRENCY_SYMBOL = "currency_symbol"

        val SUPPORTED_CURRENCIES = listOf("₹", "$", "€", "£")

        @Volatile
        private var INSTANCE: UserPreferencesRepository? = null

        fun getInstance(context: Context): UserPreferencesRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: UserPreferencesRepository(context.applicationContext).also {
                    INSTANCE = it
                }
            }
        }
    }
}
