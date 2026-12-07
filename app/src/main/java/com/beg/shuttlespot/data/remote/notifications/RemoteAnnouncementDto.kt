package com.beg.shuttlespot.data.remote.notifications

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class RemoteAnnouncementDto(
    val id: String? = null,
    @SerialName("author_id")
    val authorId: String,
    @SerialName("route_id")
    val routeId: String? = null,
    val title: String,
    val body: String,
    @SerialName("published_at")
    val publishedAt: String? = null,
    @SerialName("created_at")
    val createdAt: String? = null,
)
