package io.github.miyako.fourd.core

/** A versioned description of a 4D REST capability. */
data class RestCapability(
    val name: String,
    val minimumServerVersion: String? = null,
    val supported: Boolean = true,
    val verified: Boolean = false,
    val notes: String? = null,
)

/** Registry of protocol features, directives and extension capabilities. */
class FourDCapabilityRegistry(
    initial: List<RestCapability> = emptyList(),
) {
    private val capabilities = LinkedHashMap<String, RestCapability>()

    init {
        initial.forEach { register(it) }
    }

    fun register(capability: RestCapability) {
        capabilities[capability.name] = capability
    }

    fun get(name: String): RestCapability? = capabilities[name]

    fun all(): List<RestCapability> = capabilities.values.toList()

    fun isSupported(name: String): Boolean = capabilities[name]?.supported == true

    fun require(name: String) {
        val capability = capabilities[name]
            ?: throw FourDException(FourDError.Unsupported("Unknown 4D capability: $name"))
        if (!capability.supported) {
            throw FourDException(FourDError.Unsupported("4D capability is not supported: $name"))
        }
    }

    fun merge(other: FourDCapabilityRegistry) {
        other.capabilities.values.forEach { register(it) }
    }
}

/** A capability-based extension point. The core never needs to know extension internals. */
interface FourDExtension {
    val id: String
    fun install(registry: FourDCapabilityRegistry)
}
