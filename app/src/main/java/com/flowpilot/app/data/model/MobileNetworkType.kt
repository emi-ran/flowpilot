package com.flowpilot.app.data.model

import kotlinx.serialization.Serializable

/** ANY and FIVE_G are picker filters, not observed radio states. */
@Serializable
enum class MobileNetworkType {
    ANY, TWO_G, THREE_G, FOUR_G, FIVE_G, FIVE_G_NSA, FIVE_G_SA;

    fun matches(observed: MobileNetworkType): Boolean =
        observed in observedTypes && (this == ANY || this == observed ||
            (this == FIVE_G && observed in setOf(FIVE_G_NSA, FIVE_G_SA)))

    companion object {
        val observedTypes = setOf(TWO_G, THREE_G, FOUR_G, FIVE_G_NSA, FIVE_G_SA)
    }
}

fun validMobileNetworkTransition(from: MobileNetworkType, to: MobileNetworkType): Boolean =
    mobileNetworkTransitionsOverlap(from, to, from, to)

fun mobileNetworkTransitionsOverlap(
    fromA: MobileNetworkType, toA: MobileNetworkType, fromB: MobileNetworkType, toB: MobileNetworkType,
): Boolean = MobileNetworkType.observedTypes.any { from ->
    fromA.matches(from) && fromB.matches(from) && MobileNetworkType.observedTypes.any { to ->
        to != from && toA.matches(to) && toB.matches(to)
    }
}
