package com.beg.shuttlespot.data.sync

// Overview: Checks Supabase for new announcements in the background (fallback when the
// send-announcement-push server function is not deployed). Alerts only for announcements
// newer than the last one the passenger has seen.

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.beg.shuttlespot.data.repository.PersistedAnnouncementRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit

@EntryPoint
@InstallIn(SingletonComponent::class)
interface AnnouncementSyncEntryPoint {
    fun announcementRepository(): PersistedAnnouncementRepository
}

class AnnouncementSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        EntryPointAccessors.fromApplication(applicationContext, AnnouncementSyncEntryPoint::class.java)
            .announcementRepository()
            .syncForCurrentPassenger()
        return Result.success()
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "shuttlespot-announcement-sync"

        /** Every 15 minutes (Android's minimum for periodic work) while online. */
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<AnnouncementSyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }
    }
}
