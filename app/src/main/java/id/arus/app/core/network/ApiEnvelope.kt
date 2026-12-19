package id.arus.app.core.network

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

typealias FieldErrors = Map<String, List<String>>

/**
 * Fields every backend response may carry.
 *
 * The backend is not uniform: `error_code` may be a string ("200"), a number (200), a business
 * code ("20A") or missing, and `error_message` may be a string or a field → messages map.
 * Every response body implements this so [unwrap] can read it.
 */
interface ApiEnvelope {
    val errorCode: String?
    val errorMessage: JsonElement?
    val message: String?
    val errors: JsonElement?
}

@Serializable
data class BasicApiBody(
    @SerialName("error_code")
    @Serializable(with = CodeAsStringSerializer::class)
    override val errorCode: String? = null,
    @SerialName("error_message") override val errorMessage: JsonElement? = null,
    override val message: String? = null,
    override val errors: JsonElement? = null,
) : ApiEnvelope

val ApiEnvelope.errorMessageText: String?
    get() = (errorMessage as? JsonPrimitive)
        ?.takeIf { it.isString }
        ?.content
        ?.takeIf { it.isNotBlank() }

/**
 * A flag read the way the web's JavaScript reads it: true/false, 1/0 and "true"/"false" all
 * count; anything else (or missing) is null, so the caller can fall back to another source.
 */
fun JsonElement?.truthyOrNull(): Boolean? {
    val value = this as? JsonPrimitive ?: return null
    if (value.isString) {
        return when (value.content.lowercase()) {
            "true", "1" -> true
            "false", "0", "" -> false
            else -> null
        }
    }
    return value.content.toBooleanStrictOrNull() ?: value.content.toDoubleOrNull()?.let { it != 0.0 }
}

fun JsonElement?.toFieldErrors(): FieldErrors? {
    val fields = this as? JsonObject ?: return null
    return fields.mapValues { (_, value) ->
        val messages = value as? JsonArray ?: return null
        messages.map { item -> (item as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null }
    }
}

/** Reads `error_code` whether it arrives as a string or a number. */
object CodeAsStringSerializer : KSerializer<String> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("id.arus.app.core.network.ErrorCode", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): String {
        val jsonDecoder = decoder as? JsonDecoder ?: return decoder.decodeString()
        val element = jsonDecoder.decodeJsonElement()
        return if (element is JsonPrimitive) element.content else element.toString()
    }

    override fun serialize(encoder: Encoder, value: String) {
        encoder.encodeString(value)
    }
}
