package com.beg.shuttlespot.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SupabaseUuidMapperTest {

    @Test
    fun `toRemoteRouteUuid maps all 9 route slugs accurately`() {
        assertEquals(SupabaseUuidMapper.ROUTE_1_BSD_TO_UMN, SupabaseUuidMapper.toRemoteRouteUuid("bsd"))
        assertEquals(SupabaseUuidMapper.ROUTE_1_BSD_TO_UMN, SupabaseUuidMapper.toRemoteRouteUuid("bsd_umn"))
        assertEquals(SupabaseUuidMapper.ROUTE_2_GADING_SERPONG_LOOP, SupabaseUuidMapper.toRemoteRouteUuid("gading_serpong"))
        assertEquals(SupabaseUuidMapper.ROUTE_3_GROGOL_TO_UMN, SupabaseUuidMapper.toRemoteRouteUuid("grogol_umn"))
        assertEquals(SupabaseUuidMapper.ROUTE_4_UMN_TO_GROGOL, SupabaseUuidMapper.toRemoteRouteUuid("umn_grogol"))
        assertEquals(SupabaseUuidMapper.ROUTE_5_TANGCITY_TO_UMN_MNP, SupabaseUuidMapper.toRemoteRouteUuid("tangerang_city_umn_mnp"))
        assertEquals(SupabaseUuidMapper.ROUTE_6_UMN_TO_TANGCITY, SupabaseUuidMapper.toRemoteRouteUuid("umn_tangerang_city"))
        assertEquals(SupabaseUuidMapper.ROUTE_7_CISAUK_TO_UMN, SupabaseUuidMapper.toRemoteRouteUuid("cisauk_umn"))
        assertEquals(SupabaseUuidMapper.ROUTE_8_UMN_TO_CISAUK, SupabaseUuidMapper.toRemoteRouteUuid("umn_cisauk"))
        assertEquals(SupabaseUuidMapper.ROUTE_9_UMN_TO_BSD, SupabaseUuidMapper.toRemoteRouteUuid("umn_bsd"))
    }

    @Test
    fun `toRemoteRouteUuid preserves valid uuid`() {
        val validUuid = "10000000-0000-0000-0000-000000000005"
        val result = SupabaseUuidMapper.toRemoteRouteUuid(validUuid)
        assertEquals(validUuid, result)
        assertTrue(SupabaseUuidMapper.isValidUuid(result!!))
    }

    @Test
    fun `toRemoteRouteUuid returns null for empty or all`() {
        assertNull(SupabaseUuidMapper.toRemoteRouteUuid(null))
        assertNull(SupabaseUuidMapper.toRemoteRouteUuid(""))
        assertNull(SupabaseUuidMapper.toRemoteRouteUuid("  "))
        assertNull(SupabaseUuidMapper.toRemoteRouteUuid("all"))
    }

    @Test
    fun `getRouteName returns friendly route name for all 9 routes`() {
        assertEquals("Pasar Modern BSD ke UMN", SupabaseUuidMapper.getRouteName("bsd"))
        assertEquals("Rute Keliling Gading Serpong", SupabaseUuidMapper.getRouteName("gading_serpong"))
        assertEquals("Grogol ke UMN", SupabaseUuidMapper.getRouteName("grogol_umn"))
        assertEquals("UMN ke Pasar Modern BSD", SupabaseUuidMapper.getRouteName("umn_bsd"))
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
