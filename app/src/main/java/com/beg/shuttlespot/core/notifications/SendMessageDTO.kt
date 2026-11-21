package com.beg.shuttlespot.core.notifications

data class SendMessageDTO(
    val to: String?,
    val notification: NotificationBody
)
