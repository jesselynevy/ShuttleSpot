package com.beg.shuttlespot.feature.driver.home

import com.beg.shuttlespot.core.model.Announcement
import com.beg.shuttlespot.core.model.AppNotification
import com.beg.shuttlespot.core.model.AppSession
import com.beg.shuttlespot.core.model.AuthActionResult
import com.beg.shuttlespot.core.model.DriverTripSnapshot
import com.beg.shuttlespot.core.model.Route
import com.beg.shuttlespot.core.model.RouteDetails
import com.beg.shuttlespot.core.model.RouteSelection
import com.beg.shuttlespot.core.model.SignInResult
import com.beg.shuttlespot.core.model.SignUpResult
import com.beg.shuttlespot.core.model.TripLifecycle
import com.beg.shuttlespot.core.model.UserRole
import com.beg.shuttlespot.core.model.Vehicle
import com.beg.shuttlespot.data.local.ShuttleSpotDao
import com.beg.shuttlespot.data.location.LocationPublisher
import com.beg.shuttlespot.data.remote.notifications.NotificationRemoteDataSource
import com.beg.shuttlespot.data.remote.notifications.RemoteAnnouncementDto
import com.beg.shuttlespot.data.remote.notifications.RemoteNotificationSubscriptionDto
import com.beg.shuttlespot.data.repository.AnnouncementRepository
import com.beg.shuttlespot.data.repository.DriverLocationOutbox
import com.beg.shuttlespot.data.repository.DriverTripRepository
import com.beg.shuttlespot.data.repository.InMemoryAnnouncementRepository
import com.beg.shuttlespot.data.repository.NotificationRepository
import com.beg.shuttlespot.data.repository.RouteRepository
import com.beg.shuttlespot.data.repository.SessionRepository
import com.beg.shuttlespot.data.sync.OutboxSyncTrigger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.lang.reflect.Proxy

@OptIn(ExperimentalCoroutinesApi::class)
class DriverHomeViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun driverWithoutAssignmentCreatesTripOnAssignedRouteAndVehicle() = runTest {
        val repository = FakeDriverTripRepository(null)
        val viewModel = DriverHomeViewModel(
            trips = repository,
            locationPublisher = FakeLocationPublisher(),
            locationOutbox = fakeLocationOutbox(),
            routes = FakeRouteRepository(),
            announcementRepository = InMemoryAnnouncementRepository(
                FakeNotificationRemoteDataSource(),
                FakeNotificationRepository(),
            ),
            sessions = FakeSessionRepository(driverSession()),
            notifications = FakeNotificationRepository(),
        )
        advanceUntilIdle()

        assertEquals("route-1" to "vehicle-1", repository.createdWith)
        assertEquals("route-1", viewModel.readyTrip().routeId)
        assertEquals(TripLifecycle.NOT_STARTED, viewModel.readyTrip().status)
    }

    @Test
    fun startAdvanceAndFinishUpdateStateAndLocationBoundary() = runTest {
        val repository = FakeDriverTripRepository(snapshot())
        val location = FakeLocationPublisher()
        val viewModel = DriverHomeViewModel(
            trips = repository,
            locationPublisher = location,
            locationOutbox = fakeLocationOutbox(),
            routes = FakeRouteRepository(),
            announcementRepository = InMemoryAnnouncementRepository(
                FakeNotificationRemoteDataSource(),
                FakeNotificationRepository(),
            ),
            sessions = FakeSessionRepository(driverSession()),
            notifications = FakeNotificationRepository(),
        )
        advanceUntilIdle()

        viewModel.startTrip()
        advanceUntilIdle()
        assertEquals(TripLifecycle.ACTIVE, viewModel.readyTrip().status)
        assertEquals("trip-1", location.startedTripId)

        viewModel.advanceStop()
        advanceUntilIdle()
        assertEquals(2, viewModel.readyTrip().currentStopSequence)

        viewModel.finishTrip()
        advanceUntilIdle()
        assertEquals(TripLifecycle.COMPLETED, viewModel.readyTrip().status)
        assertTrue(location.stopped)
    }

    @Test
    fun repositoryFailureBecomesRetryableErrorState() = runTest {
        val repository = FakeDriverTripRepository(snapshot()).apply {
            loadError = IllegalStateException("Jaringan belum tersedia.")
        }
        val viewModel = DriverHomeViewModel(
            trips = repository,
            locationPublisher = FakeLocationPublisher(),
            locationOutbox = fakeLocationOutbox(),
            routes = FakeRouteRepository(),
            announcementRepository = InMemoryAnnouncementRepository(
                FakeNotificationRemoteDataSource(),
                FakeNotificationRepository(),
            ),
            sessions = FakeSessionRepository(driverSession()),
            notifications = FakeNotificationRepository(),
        )
        advanceUntilIdle()

        assertEquals(
            "Jaringan belum tersedia.",
            (viewModel.state.value as DriverHomeUiState.Error).message,
        )

        repository.loadError = null
        viewModel.retry()
        advanceUntilIdle()
        assertTrue(viewModel.state.value is DriverHomeUiState.Ready)
    }

    @Test
    fun secondStartIsIgnoredWhileFirstActionIsRunning() = runTest {
        val repository = FakeDriverTripRepository(snapshot()).apply {
            startGate = CompletableDeferred()
        }
        val viewModel = DriverHomeViewModel(
            trips = repository,
            locationPublisher = FakeLocationPublisher(),
            locationOutbox = fakeLocationOutbox(),
            routes = FakeRouteRepository(),
            announcementRepository = InMemoryAnnouncementRepository(
                FakeNotificationRemoteDataSource(),
                FakeNotificationRepository(),
            ),
            sessions = FakeSessionRepository(driverSession()),
            notifications = FakeNotificationRepository(),
        )
        advanceUntilIdle()

        viewModel.startTrip()
        viewModel.startTrip()
        assertEquals(1, repository.startCalls)

        repository.startGate?.complete(Unit)
        advanceUntilIdle()
        assertEquals(TripLifecycle.ACTIVE, viewModel.readyTrip().status)
    }

    private fun DriverHomeViewModel.readyTrip() =
        (state.value as DriverHomeUiState.Ready).trip

    private fun snapshot() = DriverTripSnapshot(
        tripId = "trip-1",
        routeId = "route-1",
        vehicleLabel = "Bus 01",
        status = TripLifecycle.NOT_STARTED,
        currentStopName = null,
        nextStopName = "Halte A",
        currentStopSequence = 0,
        totalStops = 2,
        waitingPassengerCount = 1,
    )

    private fun driverSession() = AppSession(
        profileId = "driver-1",
        role = UserRole.DRIVER,
        displayName = "Driver",
        contact = "+628123456789",
    )

    private fun fakeLocationOutbox(): DriverLocationOutbox {
        val daoProxy = Proxy.newProxyInstance(
            ShuttleSpotDao::class.java.classLoader,
            arrayOf(ShuttleSpotDao::class.java),
        ) { _, _, _ -> null } as ShuttleSpotDao
        return DriverLocationOutbox(daoProxy) { }
    }
}

private class FakeDriverTripRepository(
    initial: DriverTripSnapshot?,
) : DriverTripRepository {
    override suspend fun getStopDemand(tripId: String) = emptyList<com.beg.shuttlespot.core.model.StopPassengerDemand>()

    private var trip = initial
    var loadError: Exception? = null
    var startGate: CompletableDeferred<Unit>? = null
    var startCalls = 0
    var createdWith: Pair<String, String>? = null

    override suspend fun getAssignedTrip(): DriverTripSnapshot? {
        loadError?.let { throw it }
        return trip
    }

    override suspend fun createTrip(routeId: String, vehicleId: String): DriverTripSnapshot {
        createdWith = routeId to vehicleId
        return DriverTripSnapshot(
            tripId = "trip-created",
            routeId = routeId,
            vehicleLabel = "Bus 01",
            status = TripLifecycle.NOT_STARTED,
            currentStopName = null,
            nextStopName = "Halte A",
            currentStopSequence = 0,
            totalStops = 2,
            waitingPassengerCount = 0,
        ).also { trip = it }
    }

    override suspend fun getActiveVehicles() = listOf(Vehicle("vehicle-1", "Bus 01"))

    override suspend fun startTrip(tripId: String): DriverTripSnapshot {
        startCalls += 1
        startGate?.await()
        return update { it.copy(status = TripLifecycle.ACTIVE) }
    }

    override suspend fun advanceStop(tripId: String): DriverTripSnapshot = update {
        it.copy(currentStopSequence = it.currentStopSequence + 2, nextStopName = null)
    }

    override suspend fun finishTrip(tripId: String): DriverTripSnapshot = update {
        it.copy(status = TripLifecycle.COMPLETED)
    }

    override suspend fun publishLocation(
        tripId: String,
        latitude: Double,
        longitude: Double,
        accuracyMeters: Float?,
        capturedAtEpochMillis: Long,
    ) = Unit

    private fun update(block: (DriverTripSnapshot) -> DriverTripSnapshot): DriverTripSnapshot {
        return block(requireNotNull(trip)).also { trip = it }
    }
}

private class FakeLocationPublisher : LocationPublisher {
    var startedTripId: String? = null
    var stopped = false

    override suspend fun start(tripId: String) {
        startedTripId = tripId
    }

    override suspend fun stop() {
        stopped = true
    }
}

private class FakeRouteRepository : RouteRepository {
    override fun observeRoutes() = flowOf(emptyList<Route>())
    override fun observeRouteDetails(routeId: String) = flowOf<RouteDetails?>(null)
    override fun observePrimarySelection() = flowOf<RouteSelection?>(null)
    override suspend fun refreshRoutes() = Unit
    override suspend fun getAssignedRoutes() = listOf(Route("route-1", "Rute 1"))
    override suspend fun savePrimaryRoute(routeId: String, pickupStopId: String, destinationStopId: String) = Unit
}

private class FakeSessionRepository(
    session: AppSession,
) : SessionRepository {
    private val sessionFlow = MutableStateFlow<AppSession?>(session)
    override fun observeSession(): Flow<AppSession?> = sessionFlow
    override suspend fun restoreSession() = Unit
    override suspend fun signUpPassenger(displayName: String, email: String, password: String) =
        SignUpResult.Rejected("unused")
    override suspend fun signInPassenger(email: String, password: String) =
        SignInResult.Rejected("unused")
    override suspend fun signInDriver(phoneNumber: String, password: String) =
        SignInResult.Rejected("unused")
    override suspend fun resendConfirmation(email: String) = AuthActionResult.Success
    override suspend fun sendPasswordReset(email: String) = AuthActionResult.Success
    override suspend fun updatePassword(newPassword: String) = AuthActionResult.Success
    override suspend fun updateDriverPassword(currentPassword: String, newPassword: String) =
        AuthActionResult.Success
    override suspend fun signOut() = Unit
}

private class FakeNotificationRemoteDataSource : NotificationRemoteDataSource {
    override suspend fun upsertNotificationSubscription(subscription: RemoteNotificationSubscriptionDto) = Unit
    override suspend fun publishAnnouncement(announcement: RemoteAnnouncementDto) = Unit
    override suspend fun fetchAnnouncementsForRoute(routeId: String): List<RemoteAnnouncementDto> = emptyList()
    override suspend fun deleteAnnouncement(announcementId: String) = Unit
}

private class FakeNotificationRepository : NotificationRepository {
    override fun observeNotifications(profileId: String): Flow<List<AppNotification>> = flowOf(emptyList())
    override suspend fun markRead(id: String) = Unit
    override suspend fun clear(profileId: String) = Unit
    override suspend fun updateRouteTopicSubscription(oldRouteId: String?, newRouteId: String) = Unit
    override suspend fun syncTokenWithActiveSession(fcmToken: String?, profileIdOverride: String?) = Unit
    override suspend fun notifyRouteAnnouncement(id: String?, routeId: String, title: String, body: String, showStatusBarNotification: Boolean) = Unit
}
