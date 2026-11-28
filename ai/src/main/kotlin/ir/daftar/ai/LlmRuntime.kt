package ir.daftar.ai

/**
 * A pluggable text-completion runtime. Model names live in configuration, never in
 * code: swapping Cactus for another on-device runtime (or a different cloud model)
 * means adding one adapter and changing a settings string.
 */
interface LlmRuntime {

    /** Stable id, e.g. "on-device:cactus" or "cloud:openai-compatible". */
    val id: String

    /** Model name from configuration. */
    val modelName: String

    suspend fun isReady(): Boolean

    /** Returns raw JSON text, or null when the runtime cannot answer. */
    suspend fun complete(prompt: String): String?
}

/** Used until the user installs and enables an on-device model. */
class NullLlmRuntime(
    override val id: String = "null",
    override val modelName: String = "",
) : LlmRuntime {
    override suspend fun isReady(): Boolean = false
    override suspend fun complete(prompt: String): String? = null
}

/**
 * Configuration for the optional extractors. Everything here comes from app
 * settings / resources so no model name or endpoint is compiled into the logic.
 */
data class AiConfig(
    val onDeviceRuntimeId: String = "",
    val onDeviceModel: String = "",
    val cloudEndpoint: String = "",
    val cloudModel: String = "",
    val cloudEnabled: Boolean = false,
) {
    val hasOnDeviceModel: Boolean get() = onDeviceModel.isNotBlank()
    val hasCloud: Boolean get() = cloudEnabled && cloudEndpoint.isNotBlank()
}
