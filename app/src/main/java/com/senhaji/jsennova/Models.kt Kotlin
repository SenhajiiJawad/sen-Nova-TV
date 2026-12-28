package com.senhaji.jsennova

data class GroupItem(
    val id: String = "",
    val name: String = "",
    val icon: String = "",
    val tier: String = "free"
)

data class ChannelItem(
    val id: String = "",
    val name: String = "",
    val group: String = "عام",
    val logo: String = "",
    val flag: String = "",
    val sdServers: MutableList<String> = mutableListOf(),
    val hdServers: MutableList<String> = mutableListOf()
) {
    fun serversFor(preferHd: Boolean): List<String> =
        if (preferHd) hdServers.ifEmpty { sdServers } else sdServers.ifEmpty { hdServers }
}
