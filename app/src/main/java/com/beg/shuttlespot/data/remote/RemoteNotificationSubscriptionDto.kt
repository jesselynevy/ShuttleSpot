package com.beg.shuttlespot.data.remote

import kotlinx.serialization.SerialName

data class RemoteNotificationSubscriptionDto(
    @SerialName("profile_id")
    val profileId: String,
    @SerialName("route_id")
    val routeId: String,
    @SerialName("fcm_token")
    val fcmToken: String,
    val preferences: String,
)
