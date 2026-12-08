package com.beg.shuttlespot.data.repository

import com.beg.shuttlespot.core.model.TripStatus
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

import kotlinx.coroutines.runBlocking

class InMemoryPassengerTripRepositoryTest {
    @Test fun bus_starts_by_heading_to_the_first_pickup_stop() = runBlocking {
        val routes = InMemoryRouteRepository().apply {
            savePrimaryRoute("bsd_umn", "bsd_umn_1", "bsd_umn_9")
        }
        val repository = InMemoryPassengerTripRepository(routes)

        assertEquals(
            TripStatus.AT_PICKUP,
            repository.observeActiveTrip("bsd_umn").filterNotNull().first().status,
        )
    }

    @Test fun active_trip_is_available_only_for_its_selected_route() = runBlocking {
        // The demo trip only exists once a primary route is selected. Without this,
        // filterNotNull().first() below waits forever and the test run never finishes.
        val routes = InMemoryRouteRepository().apply {
            savePrimaryRoute("bsd_umn", "bsd_umn_1", "bsd_umn_9")
        }
        val repository = InMemoryPassengerTripRepository(routes)

        assertEquals("bsd_umn", repository.observeActiveTrip("bsd_umn").filterNotNull().first().routeId)
        assertNull(repository.observeActiveTrip("grogol_umn").first())
    }

    @Test fun duplicate_idempotency_key_reuses_existing_intent() = runTest {
        val repository = InMemoryPassengerTripRepository(InMemoryRouteRepository())
        val first = repository.submitBoardingIntent("trip-bsd-1", "bsd_stop", "same-key")
        val retry = repository.submitBoardingIntent("trip-bsd-1", "bsd_stop", "same-key")
        assertEquals(first, retry)
    }

    @Test fun boarding_intent_is_available_only_for_its_selected_trip_and_stop() = runTest {
        val repository = InMemoryPassengerTripRepository(InMemoryRouteRepository())
        repository.submitBoardingIntent("trip-bsd-1", "bsd_umn_1", "key")

        assertEquals("bsd_umn_1", repository.observeBoardingIntent("trip-bsd-1", "bsd_umn_1").first()?.stopId)
        assertNull(repository.observeBoardingIntent("trip-bsd-1", "bsd_umn_2").first())
    }

    @Test fun duplicate_trip_and_stop_with_new_key_reuses_existing_intent() = runTest {
        val repository = InMemoryPassengerTripRepository(InMemoryRouteRepository())
        val first = repository.submitBoardingIntent("trip-bsd-1", "bsd_stop", "initial-key")
        val retry = repository.submitBoardingIntent("trip-bsd-1", "bsd_stop", "retry-key")
        assertEquals(first, retry)
    }
}
