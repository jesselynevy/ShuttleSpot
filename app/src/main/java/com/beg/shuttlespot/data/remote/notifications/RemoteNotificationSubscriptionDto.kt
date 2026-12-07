package com.beg.shuttlespot.data.remote.notifications

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class RemoteNotificationSubscriptionDto(
    @SerialName("profile_id")
    val profileId: String,
    @SerialName("route_id")
    val routeId: String? = null,
    @SerialName("fcm_token")
    val fcmToken: String,
    val preferences: String = "all",
)
