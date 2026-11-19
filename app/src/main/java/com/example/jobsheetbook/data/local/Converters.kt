package com.example.jobsheetbook.data.local

import androidx.room.TypeConverter
import com.example.jobsheetbook.domain.models.LineItem
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

class Converters {
    private val gson = Gson()

    @TypeConverter
    fun fromStringList(value: String?): List<String> {
        if (value.isNullOrBlank()) return emptyList()
        return try {
            val listType = object : TypeToken<List<String>>() {}.type
            gson.fromJson(value, listType) ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    @TypeConverter
    fun toStringList(list: List<String>?): String {
        return gson.toJson(list ?: emptyList<String>())
    }

    @TypeConverter
    fun fromMap(value: String?): Map<String, Boolean> {
        if (value.isNullOrBlank()) return emptyMap()
        return try {
            val mapType = object : TypeToken<Map<String, Boolean>>() {}.type
            gson.fromJson(value, mapType) ?: emptyMap()
        } catch (e: Exception) {
            emptyMap()
        }
    }

    @TypeConverter
    fun toMap(map: Map<String, Boolean>?): String {
        return gson.toJson(map ?: emptyMap<String, Boolean>())
    }

    @TypeConverter
    fun fromLineItemList(value: String?): List<LineItem> {
        if (value.isNullOrBlank()) return emptyList()
        return try {
            val listType = object : TypeToken<List<LineItem>>() {}.type
            gson.fromJson(value, listType) ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    @TypeConverter
    fun toLineItemList(list: List<LineItem>?): String {
        return gson.toJson(list ?: emptyList<LineItem>())
    }
}

