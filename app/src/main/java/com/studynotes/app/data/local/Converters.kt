package com.studynotes.app.data.local

import androidx.room.TypeConverter
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.studynotes.app.data.model.StrokeData
import com.studynotes.app.data.model.TapeData

class Converters {
    private val gson = Gson()
    private val strokeListType = object : TypeToken<List<StrokeData>>() {}.type
    private val tapeListType = object : TypeToken<List<TapeData>>() {}.type

    @TypeConverter
    fun strokesToJson(value: List<StrokeData>): String = gson.toJson(value, strokeListType)

    @TypeConverter
    fun jsonToStrokes(json: String): List<StrokeData> = try {
        gson.fromJson<List<StrokeData>>(json, strokeListType) ?: emptyList()
    } catch (e: Exception) {
        emptyList()
    }

    @TypeConverter
    fun tapesToJson(value: List<TapeData>): String = gson.toJson(value, tapeListType)

    @TypeConverter
    fun jsonToTapes(json: String): List<TapeData> = try {
        gson.fromJson<List<TapeData>>(json, tapeListType) ?: emptyList()
    } catch (e: Exception) {
        emptyList()
    }
}
