package com.beg.shuttlespot.data.remote

import kotlinx.serialization.SerialName

data class RemoteAnnouncementDto(
    val id: String,
    @SerialName("author_id")
    val authorId: String,
    @SerialName("route_id")
    val routeId: String,
    val title: String,
    val body: String
)
