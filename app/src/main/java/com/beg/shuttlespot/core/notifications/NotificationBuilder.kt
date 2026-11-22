package com.beg.shuttlespot.core.notifications

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.core.app.NotificationCompat
import com.google.firebase.Firebase
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.messaging
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class NotificationBuilder {
    private fun createNotification(context: Context) {
        val builder = NotificationCompat.Builder(context, "")
            .setContentTitle("ShuttleSpot Notification")
    }

    private fun createNotificationChannel() {
    }
}

@Composable
fun test() {
    val scope = rememberCoroutineScope()

    fun testing() {
        scope.launch {
            val localToken = Firebase.messaging.register().await()

            FirebaseMessaging.getInstance()
        }
    }
}