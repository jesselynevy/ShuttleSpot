package com.beg.shuttlespot.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SupabaseUuidMapperTest {

    @Test
    fun `toRemoteRouteUuid maps demo route slug bsd to valid uuid`() {
        val result = SupabaseUuidMapper.toRemoteRouteUuid("bsd")
        assertEquals(SupabaseUuidMapper.DEFAULT_BSD_ROUTE_UUID, result)
        assertTrue(SupabaseUuidMapper.isValidUuid(result!!))
    }

    @Test
    fun `toRemoteRouteUuid maps bsd_umn to valid uuid`() {
        val result = SupabaseUuidMapper.toRemoteRouteUuid("bsd_umn")
        assertEquals(SupabaseUuidMapper.DEFAULT_BSD_ROUTE_UUID, result)
    }

    @Test
    fun `toRemoteRouteUuid maps gading_serpong to valid uuid`() {
        val result = SupabaseUuidMapper.toRemoteRouteUuid("gading_serpong")
        assertEquals(SupabaseUuidMapper.DEFAULT_GADING_SERPONG_ROUTE_UUID, result)
    }

    @Test
    fun `toRemoteRouteUuid preserves valid uuid`() {
        val validUuid = "10000000-0000-0000-0000-000000000005"
        val result = SupabaseUuidMapper.toRemoteRouteUuid(validUuid)
        assertEquals(validUuid, result)
    }

    @Test
    fun `toRemoteRouteUuid returns null for empty or all`() {
        assertNull(SupabaseUuidMapper.toRemoteRouteUuid(null))
        assertNull(SupabaseUuidMapper.toRemoteRouteUuid(""))
        assertNull(SupabaseUuidMapper.toRemoteRouteUuid("  "))
        assertNull(SupabaseUuidMapper.toRemoteRouteUuid("all"))
    }

    @Test
    fun `toValidProfileUuidOrFallback maps invalid driver string to valid fallback uuid`() {
        val result = SupabaseUuidMapper.toValidProfileUuidOrFallback("driver_id")
        assertEquals(SupabaseUuidMapper.DEFAULT_FALLBACK_DRIVER_UUID, result)
        assertTrue(SupabaseUuidMapper.isValidUuid(result))
    }

    @Test
    fun `toValidProfileUuidOrFallback preserves valid uuid`() {
        val validUuid = "90000000-0000-0000-0000-000000000003"
        val result = SupabaseUuidMapper.toValidProfileUuidOrFallback(validUuid)
        assertEquals(validUuid, result)
    }
}
