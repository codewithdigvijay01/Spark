package com.example.data.navigation

/** Stable storage IDs. Only this catalog can bind a remote definition to executable Android code. */
enum class SparkPlace(val id: String, val label: String, val detail: String) {
    CHAT("chat", "Spark Chat", "Conversations and voice"),
    AERA("aera", "Aera", "Personal assistant & live voice"),
    PROJECTS("projects", "Projects", "Chats, context and files"),
    CODE("code", "Spark Code", "Edit, review and build"),
    HUB("hub", "Spark Hub", "Tools and shortcuts"),
    SETTINGS("settings", "Settings", "Account and preferences"),
    SCHEDULE("schedule", "Schedule", "Tasks and reminders"),
    PLUGINS("plugins", "Connections", "Link services and tools"),
    CUSTOMIZE("customize", "Personalise", "Make Spark yours"),
    IMAGES("images", "Image Studio", "Create and edit images"),
    RESEARCH("research", "Research", "Explore sources"),
    SHARE("share", "Share card", "Style an image on device");

    companion object {
        val safe = listOf(CHAT, HUB, SETTINGS)
        val builtIns = listOf(CHAT, AERA, PROJECTS, CODE, HUB)
        private val byId = entries.associateBy(SparkPlace::id)
        fun parse(value: Any?): SparkPlace? = (value as? String)?.let(byId::get)
        fun parseList(raw: Any?, max: Int = entries.size): List<SparkPlace>? {
            val values = raw as? List<*> ?: return null
            if (values.size > max) return null
            val result = values.map { parse(it) ?: return null }
            return result.takeIf { result.distinct().size == result.size }
        }
        fun pins(values: Any?) = parseList(values, 5)?.takeIf { it.isNotEmpty() }
    }
}

private val cohortPattern = Regex("[a-z0-9_-]{1,40}")
private fun Any?.versionInt(): Long? = when (this) {
    is Int -> toLong()
    is Long -> this
    else -> null
}

data class SparkMembership(val cohort: String = "public", val denied: Set<SparkPlace> = emptySet()) {
    companion object {
        fun parse(fields: Map<*, *>): SparkMembership? {
            if (fields["schema"].versionInt() != 1L) return null
            val cohort = fields["cohort"] as? String ?: return null
            val denied = SparkPlace.parseList(fields["denied"]) ?: return null
            if (!cohortPattern.matches(cohort) || denied.any { it in SparkPlace.safe }) return null
            return SparkMembership(cohort, denied.toSet())
        }
    }
}

data class SparkOwnerPolicy(
    val revision: Long = 0,
    val available: List<SparkPlace> = SparkPlace.entries,
    val defaults: List<SparkPlace> = SparkPlace.builtIns,
    val audiences: Map<SparkPlace, Set<String>> = emptyMap()
) {
    fun resolve(membership: SparkMembership): SparkAccess {
        val eligible = available.filter { place ->
            place !in membership.denied && audiences[place]?.contains(membership.cohort) != false
        }
        return SparkAccess(eligible, defaults.filter { it in eligible }, revision)
    }
    companion object {
        fun parse(fields: Map<*, *>): SparkOwnerPolicy? {
            if (fields["schema"].versionInt() != 1L) return null
            val revision = fields["revision"].versionInt()?.takeIf { it in 0..9007199254740991L } ?: return null
            val available = SparkPlace.parseList(fields["available"]) ?: return null
            val defaults = SparkPlace.pins(fields["defaults"]) ?: return null
            if (!available.containsAll(SparkPlace.safe) || !available.containsAll(defaults)) return null
            val audiences = fields["audiences"] as? Map<*, *> ?: return null
            val groups = mutableMapOf<SparkPlace, Set<String>>()
            for ((id, value) in audiences) {
                val place = SparkPlace.parse(id) ?: return null
                if (place in SparkPlace.safe || value !is List<*> || value.size > 32) return null
                val names = value.map { it as? String ?: return null }
                if (names.any { !cohortPattern.matches(it) } || names.distinct().size != names.size) return null
                groups[place] = names.toSet()
            }
            return SparkOwnerPolicy(revision, available, defaults, groups)
        }
    }
}

/** Keep a user's choices intact when a tool temporarily loses eligibility. */
data class SparkAccess(
    val available: List<SparkPlace> = SparkPlace.entries,
    val defaults: List<SparkPlace> = SparkPlace.builtIns,
    val revision: Long = 0
) {
    fun visible(order: List<SparkPlace>?): List<SparkPlace> =
        (order ?: defaults).distinct().filter { it in available }.take(5).ifEmpty { listOf(SparkPlace.CHAT) }

    fun withRestrictions(blocked: Set<SparkPlace>) = copy(available = available.filterNot { it in blocked && it !in SparkPlace.safe })
    fun allows(place: SparkPlace) = place in available

    companion object {
        val Essential = SparkAccess(SparkPlace.safe, listOf(SparkPlace.CHAT))
    }
}

object PinnedTabs {
    fun add(order: List<SparkPlace>, place: SparkPlace) = (order + place).distinct().take(5)
    fun remove(order: List<SparkPlace>, place: SparkPlace) = order.filterNot { it == place }.ifEmpty { order }
    fun move(order: List<SparkPlace>, index: Int, offset: Int): List<SparkPlace> {
        if (index !in order.indices || index + offset !in order.indices) return order
        return order.toMutableList().apply { add(index + offset, removeAt(index)) }
    }
}
