package com.senhaji.jsennova

data class JsenChannel(
    val id: String,
    val name: String,
    val group: String,
    val logo: String,
    val flag: String,
    val tier: String,
    val sdServers: List<String>,
    val hdServers: List<String>
)

data class CountryGroup(
    val id: String,
    val name: String,
    val flag: String,
    val count: Int
)

data class KeyCheckResult(
    val valid: Boolean,
    val message: String,
    val daysLeft: Int = 0
)
