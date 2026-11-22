package com.beg.shuttlespot.core.notifications

interface FCMApi {
    suspend fun sendMessage() {
    }

    suspend fun broadcastMessage() {
    }
}