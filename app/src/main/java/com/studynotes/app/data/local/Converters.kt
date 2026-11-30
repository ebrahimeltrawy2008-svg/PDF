package com.studynotes.app.data.local

import androidx.room.TypeConverter
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.studynotes.app.data.model.ImageData
import com.studynotes.app.data.model.StrokeData
import com.studynotes.app.data.model.TapeData
import com.studynotes.app.data.model.TextData

class Converters {
    private val gson = Gson()
    private val strokeListType = object : TypeToken<List<StrokeData>>() {}.type
    private val tapeListType = object : TypeToken<List<TapeData>>() {}.type
    private val textListType = object : TypeToken<List<TextData>>() {}.type
    private val imageListType = object : TypeToken<List<ImageData>>() {}.type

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

    @TypeConverter
    fun textsToJson(value: List<TextData>): String = gson.toJson(value, textListType)

    @TypeConverter
    fun jsonToTexts(json: String): List<TextData> = try {
        gson.fromJson<List<TextData>>(json, textListType) ?: emptyList()
    } catch (e: Exception) {
        emptyList()
    }

    @TypeConverter
    fun imagesToJson(value: List<ImageData>): String = gson.toJson(value, imageListType)

    @TypeConverter
    fun jsonToImages(json: String): List<ImageData> = try {
        gson.fromJson<List<ImageData>>(json, imageListType) ?: emptyList()
    } catch (e: Exception) {
        emptyList()
    }
}
