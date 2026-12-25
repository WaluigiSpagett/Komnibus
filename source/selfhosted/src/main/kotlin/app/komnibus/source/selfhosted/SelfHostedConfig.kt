package app.komnibus.source.selfhosted

import kotlinx.serialization.Serializable

@Serializable
enum class SelfHostedKind {
    KOMGA,
    OPDS,
}

@Serializable
data class SelfHostedServerConfig(
    val id: String,
    val name: String,
    val kind: SelfHostedKind,
    val baseUrl: String,
    val username: String? = null,
    val passwordOrApiKey: String? = null,
)
