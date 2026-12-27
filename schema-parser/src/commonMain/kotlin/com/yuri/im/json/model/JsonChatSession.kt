package com.yuri.im.json.model

import com.yuri.im.schema.*
import kotlinx.serialization.Serializable

@Serializable
internal data class JsonChatSession(
    val sessionID: String,
    val alias: String,
    val messages: List<JsonChatMessage>,
    val backgroundParticle: JsonBackgroundParticle,
    val formatVersion: Int,
    val images: List<JsonImageAsset> = emptyList(),
) {
    fun toModel(resources: Map<String, ByteArray>): ChatSession {
        require(formatVersion == 1) { "Unsupported session format: $formatVersion" }
        require(images.map { it.id }.distinct().size == images.size) { "Duplicate image IDs" }
        require(images.all { it.mimeType in listOf("image/png", "image/jpeg") }) { "Unsupported image type" }
        val assets = images.associate { it.id to it.toModel(requireNotNull(resources[it.path]) { "Missing image resource: ${it.id}" }) }
        require(resources.keys == images.map { it.path }.toSet()) { "Unexpected resource entries" }
        val content = messages.map { it.toModel() }
        require(content.all { it !is ImageMessage || it.imageId in assets }) { "Missing image reference" }
        return ChatSession(sessionID, alias, content, backgroundParticle.toModel(), assets)
    }
}
internal fun ChatSession.toDto(): JsonChatSession {
    val referenced = linkedSetOf<String>()
    val content = messages.map { message ->
        if (message is ImageMessage) referenced.add(message.imageId)
        message.toDto()
    }
    val assets = referenced.map { id ->
        val image = requireNotNull(images[id]) { "Missing image reference" }
        require(image.id == id) { "Mismatched image ID" }
        image.validate().toDto()
    }
    return JsonChatSession(sessionID, alias, content, backgroundParticle.toDto(), formatVersion = 1, images = assets)
}
