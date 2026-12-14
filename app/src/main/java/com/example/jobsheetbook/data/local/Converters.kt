package com.example.jobsheetbook.data.local

import android.util.Log
import androidx.room.TypeConverter
import com.example.jobsheetbook.domain.models.LineItem
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.lang.reflect.Type

class Converters {
    private val gson = Gson()

    @TypeConverter
    fun fromStringList(value: String?): List<String> =
        parseJsonOrDefault("stringList", value, STRING_LIST_TYPE, emptyList())

    @TypeConverter
    fun toStringList(list: List<String>?): String =
        gson.toJson(list ?: emptyList<String>())

    @TypeConverter
    fun fromMap(value: String?): Map<String, Boolean> =
        parseJsonOrDefault("booleanMap", value, BOOLEAN_MAP_TYPE, emptyMap())

    @TypeConverter
    fun toMap(map: Map<String, Boolean>?): String =
        gson.toJson(map ?: emptyMap<String, Boolean>())

    @TypeConverter
    fun fromLineItemList(value: String?): List<LineItem> =
        parseJsonOrDefault("lineItems", value, LINE_ITEM_LIST_TYPE, emptyList())

    @TypeConverter
    fun toLineItemList(list: List<LineItem>?): String =
        gson.toJson(list ?: emptyList<LineItem>())

    private fun <T> parseJsonOrDefault(
        fieldName: String,
        value: String?,
        type: Type,
        fallback: T
    ): T {
        if (value.isNullOrBlank()) return fallback
        return try {
            gson.fromJson<T>(value, type) ?: fallback
        } catch (e: Exception) {
            reportConversionError(fieldName, value.length, e)
            fallback
        }
    }

    private fun reportConversionError(fieldName: String, rawLength: Int, error: Exception) {
        errorListener?.invoke(fieldName, error)
        try {
            Log.e(TAG, "Failed to deserialize $fieldName (length=$rawLength)", error)
        } catch (_: RuntimeException) {
            // android.util.Log is not mocked in plain JVM unit tests.
        }
    }

    companion object {
        private const val TAG = "Converters"
        private val STRING_LIST_TYPE: Type = object : TypeToken<List<String>>() {}.type
        private val BOOLEAN_MAP_TYPE: Type = object : TypeToken<Map<String, Boolean>>() {}.type
        private val LINE_ITEM_LIST_TYPE: Type = object : TypeToken<List<LineItem>>() {}.type

        internal var errorListener: ((fieldName: String, error: Exception) -> Unit)? = null
    }
}

