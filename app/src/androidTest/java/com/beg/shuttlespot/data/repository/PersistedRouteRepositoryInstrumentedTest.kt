package com.beg.shuttlespot.data.repository

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.beg.shuttlespot.core.model.AppSession
import com.beg.shuttlespot.core.model.Route
import com.beg.shuttlespot.core.model.SignInResult
import com.beg.shuttlespot.core.model.UserRole
import com.beg.shuttlespot.core.model.BoardingIntentStatus
import com.beg.shuttlespot.core.model.AuthActionResult
import com.beg.shuttlespot.core.model.SignUpResult
import com.beg.shuttlespot.data.demo.StaticDemoRouteDataSource
import com.beg.shuttlespot.data.local.ShuttleSpotDatabase
import com.beg.shuttlespot.data.remote.CancelBoardingIntentMutation
import com.beg.shuttlespot.data.remote.PassengerMutationRemote
import com.beg.shuttlespot.data.remote.PublishVehicleLocationMutation
import com.beg.shuttlespot.data.remote.SavePassengerPreferenceMutation
import com.beg.shuttlespot.data.remote.SubmitBoardingIntentMutation
import com.beg.shuttlespot.data.remote.SupabaseRouteDataSource
import com.beg.shuttlespot.data.sync.MutationDeliveryResult
import com.beg.shuttlespot.data.sync.OutboxProcessor
import com.beg.shuttlespot.data.sync.RemoteMutationSink
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PersistedRouteRepositoryInstrumentedTest {
    private lateinit var database: ShuttleSpotDatabase
    private lateinit var repository: PersistedRouteRepository

    @Before fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            ShuttleSpotDatabase::class.java,
        ).allowMainThreadQueries().build()
        val demo = StaticDemoRouteDataSource()
        repository = PersistedRouteRepository(
            demo,
            object : SupabaseRouteDataSource {
                override suspend fun fetchRoutes() = demo.getRoutes()
                override suspend fun fetchAssignedRoutes(): List<Route> = emptyList()
            },
            SessionFake(),
            database.shuttleSpotDao(),
        )
    }

    @After fun tearDown() = database.close()

    @Test fun refresh_caches_routes_stops_and_geometry() = runBlocking {
        repository.refreshRoutes()

        assertEquals(9, repository.observeRoutes().first().size)
        val bsd = repository.observeRouteDetails("bsd_umn").first()
        assertEquals(9, bsd?.stops?.size)
        assertNotNull(bsd?.path?.firstOrNull())
    }

    @Test fun save_selection_persists_locally_and_queues_one_mutation() = runBlocking {
        repository.refreshRoutes()
        repository.savePrimaryRoute("bsd_umn", "bsd_umn_1", "bsd_umn_9")

        assertEquals("bsd_umn", repository.observePrimarySelection().first()?.routeId)
        assertEquals("SAVE_PRIMARY_SELECTION", database.shuttleSpotDao().observeOutbox().first().single().operationType)
    }

    @Test fun boarding_intent_is_persisted_once_and_queued_for_sync() = runBlocking {
        val trips = RoomPassengerTripRepository(
            dao = database.shuttleSpotDao(),
            sessions = SessionFake(),
            passengerMutationRemote = NoOpPassengerMutationRemote(),
        )
        val first = trips.submitBoardingIntent("trip-bsd-1", "bsd_umn_1", "intent-key")
        val retry = trips.submitBoardingIntent("trip-bsd-1", "bsd_umn_1", "different-key")

        assertEquals(BoardingIntentStatus.PENDING_SYNC, first.status)
        assertEquals(first, retry)
        assertEquals(1, database.shuttleSpotDao().observeOutbox().first().size)

        val processor = OutboxProcessor(
            database.shuttleSpotDao(),
            object : RemoteMutationSink {
                override suspend fun deliver(operation: com.beg.shuttlespot.data.local.OutboxEntity) =
                    MutationDeliveryResult.Delivered
            },
        )
        processor.processAll()

        assertEquals(
            BoardingIntentStatus.CONFIRMED,
            trips.observeBoardingIntent("trip-bsd-1", "bsd_umn_1").first()?.status,
        )
        assertEquals(0, database.shuttleSpotDao().observeOutbox().first().size)
    }

    @Test fun offline_mutation_is_retried_then_removed_after_reconnection() = runBlocking {
        repository.refreshRoutes()
        repository.savePrimaryRoute("bsd_umn", "bsd_umn_1", "bsd_umn_9")
        var online = false
        val processor = OutboxProcessor(
            database.shuttleSpotDao(),
            object : RemoteMutationSink {
                override suspend fun deliver(operation: com.beg.shuttlespot.data.local.OutboxEntity) =
                    if (online) MutationDeliveryResult.Delivered
                    else MutationDeliveryResult.RetryableFailure("offline")
            },
        )

        assertEquals(false, processor.processAll())
        assertEquals(1, database.shuttleSpotDao().observeOutbox().first().single().retryCount)

        online = true
        assertEquals(true, processor.processAll())
        assertEquals(0, database.shuttleSpotDao().observeOutbox().first().size)
    }

    @Test fun cancelling_before_sync_keeps_local_intent_cancelled_after_delivery() = runBlocking {
        val trips = RoomPassengerTripRepository(
            dao = database.shuttleSpotDao(),
            sessions = SessionFake(),
            passengerMutationRemote = NoOpPassengerMutationRemote(),
        )
        trips.submitBoardingIntent("trip-bsd-1", "bsd_umn_1", "cancelled-intent-key")
        trips.cancelBoardingIntent("trip-bsd-1", "bsd_umn_1")
        val processor = OutboxProcessor(
            database.shuttleSpotDao(),
            object : RemoteMutationSink {
                override suspend fun deliver(operation: com.beg.shuttlespot.data.local.OutboxEntity) =
                    MutationDeliveryResult.Delivered
            },
        )

        processor.processAll()

        assertEquals(
            BoardingIntentStatus.CANCELLED,
            trips.observeBoardingIntent("trip-bsd-1", "bsd_umn_1").first()?.status,
        )
        assertEquals(0, database.shuttleSpotDao().observeOutbox().first().size)
    }

    private class NoOpPassengerMutationRemote : PassengerMutationRemote {
        override suspend fun savePreference(mutation: SavePassengerPreferenceMutation) = Unit
        override suspend fun submitBoardingIntent(mutation: SubmitBoardingIntentMutation) = Unit
        override suspend fun cancelBoardingIntent(mutation: CancelBoardingIntentMutation) = Unit
        override suspend fun confirmPassengerBoarded(tripId: String, stopId: String) = Unit
        override suspend fun publishVehicleLocation(mutation: PublishVehicleLocationMutation) = Unit
    }

    private class SessionFake : SessionRepository {
        private val session = MutableStateFlow<AppSession?>(AppSession("passenger-test", UserRole.PASSENGER, "Test", "test@student.umn.ac.id"))
        override fun observeSession(): Flow<AppSession?> = session
        override suspend fun restoreSession() = Unit
        override suspend fun signUpPassenger(displayName: String, email: String, password: String): SignUpResult =
            SignUpResult.Rejected("unused")
        override suspend fun signInPassenger(email: String, password: String): SignInResult = SignInResult.Success(requireNotNull(session.value))
        override suspend fun signInDriver(
            phoneNumber: String,
            password: String,
        ): SignInResult = SignInResult.Rejected("unused")
        override suspend fun resendConfirmation(email: String): AuthActionResult = AuthActionResult.Success
        override suspend fun sendPasswordReset(email: String): AuthActionResult = AuthActionResult.Success
        override suspend fun updatePassword(newPassword: String): AuthActionResult = AuthActionResult.Success
        override suspend fun updateDriverPassword(
            currentPassword: String,
            newPassword: String,
        ): AuthActionResult = AuthActionResult.Success
        override suspend fun signOut() { session.value = null }
    }
}
