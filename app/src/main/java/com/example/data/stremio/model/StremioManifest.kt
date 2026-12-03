package com.example.data.stremio.model

import com.squareup.moshi.FromJson
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.JsonClass
import com.squareup.moshi.JsonReader
import com.squareup.moshi.JsonWriter
import com.squareup.moshi.ToJson

/**
 * Represents a Stremio resource definition.
 * According to Stremio SDK specification, this can be either:
 * 1. A simple string: "stream", "meta", "catalog", "subtitles"
 * 2. An object: { "name": "stream", "types": ["movie"], "idPrefixes": ["tt"] }
 */
data class StremioResourceDefinition(
    val name: String,
    val types: List<String> = emptyList(),
    val idPrefixes: List<String> = emptyList()
)

class StremioResourceJsonAdapter : JsonAdapter<StremioResourceDefinition>() {
    @FromJson
    override fun fromJson(reader: JsonReader): StremioResourceDefinition {
        return when (reader.peek()) {
            JsonReader.Token.STRING -> {
                val str = reader.nextString()
                StremioResourceDefinition(name = str)
            }
            JsonReader.Token.BEGIN_OBJECT -> {
                reader.beginObject()
                var name = ""
                val types = mutableListOf<String>()
                val idPrefixes = mutableListOf<String>()
                while (reader.hasNext()) {
                    when (reader.nextName()) {
                        "name" -> name = reader.nextString()
                        "types" -> {
                            if (reader.peek() == JsonReader.Token.BEGIN_ARRAY) {
                                reader.beginArray()
                                while (reader.hasNext()) {
                                    types.add(reader.nextString())
                                }
                                reader.endArray()
                            } else {
                                reader.skipValue()
                            }
                        }
                        "idPrefixes" -> {
                            if (reader.peek() == JsonReader.Token.BEGIN_ARRAY) {
                                reader.beginArray()
                                while (reader.hasNext()) {
                                    idPrefixes.add(reader.nextString())
                                }
                                reader.endArray()
                            } else {
                                reader.skipValue()
                            }
                        }
                        else -> reader.skipValue()
                    }
                }
                reader.endObject()
                StremioResourceDefinition(name = name, types = types, idPrefixes = idPrefixes)
            }
            else -> {
                reader.skipValue()
                StremioResourceDefinition(name = "unknown")
            }
        }
    }

    @ToJson
    override fun toJson(writer: JsonWriter, value: StremioResourceDefinition?) {
        if (value == null) {
            writer.nullValue()
            return
        }
        if (value.types.isEmpty() && value.idPrefixes.isEmpty()) {
            writer.value(value.name)
        } else {
            writer.beginObject()
            writer.name("name").value(value.name)
            writer.name("types").beginArray()
            value.types.forEach { writer.value(it) }
            writer.endArray()
            writer.name("idPrefixes").beginArray()
            value.idPrefixes.forEach { writer.value(it) }
            writer.endArray()
            writer.endObject()
        }
    }
}

@JsonClass(generateAdapter = true)
data class StremioBehaviorHints(
    val configurable: Boolean = false,
    val configurationRequired: Boolean = false
)

@JsonClass(generateAdapter = true)
data class StremioConfigOption(
    val key: String,
    val type: String, // "text", "number", "password", "checkbox", "select"
    val title: String? = null,
    val options: List<String>? = null,
    val required: Boolean = false
)

@JsonClass(generateAdapter = true)
data class StremioCatalogDefinition(
    val type: String,
    val id: String,
    val name: String,
    val extra: List<StremioCatalogExtra>? = null
)

@JsonClass(generateAdapter = true)
data class StremioCatalogExtra(
    val name: String,
    val isRequired: Boolean = false,
    val options: List<String>? = null
)

@JsonClass(generateAdapter = true)
data class StremioManifest(
    val id: String,
    val name: String,
    val version: String,
    val description: String? = null,
    val logo: String? = null,
    val background: String? = null,
    val types: List<String> = emptyList(),
    val resources: List<StremioResourceDefinition> = emptyList(),
    val catalogs: List<StremioCatalogDefinition> = emptyList(),
    val addonCatalogs: List<StremioCatalogDefinition>? = null,
    val idPrefixes: List<String>? = null,
    val contactEmail: String? = null,
    val behaviorHints: StremioBehaviorHints? = null,
    val config: List<StremioConfigOption>? = null
) {
    /**
     * Checks if this add-on supports a specific resource for a given media type and ID.
     */
    fun supportsResource(resourceName: String, type: String? = null, id: String? = null): Boolean {
        val def = resources.firstOrNull { it.name.equals(resourceName, ignoreCase = true) }
            ?: return false

        // Check media type eligibility
        if (type != null) {
            val supportedTypes = if (def.types.isNotEmpty()) def.types else this.types
            if (supportedTypes.isNotEmpty() && supportedTypes.none { it.equals(type, ignoreCase = true) }) {
                return false
            }
        }

        // Check ID prefix eligibility
        if (id != null) {
            val prefixes = if (def.idPrefixes.isNotEmpty()) def.idPrefixes else (this.idPrefixes ?: emptyList())
            if (prefixes.isNotEmpty() && prefixes.none { id.startsWith(it, ignoreCase = true) }) {
                return false
            }
        }

        return true
    }
}
