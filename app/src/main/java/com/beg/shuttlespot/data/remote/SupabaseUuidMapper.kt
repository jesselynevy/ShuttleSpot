package com.beg.shuttlespot.data.remote

import java.util.UUID

/**
 * Utility for mapping and sanitizing string identifiers (such as route slugs, demo route IDs, and user IDs)
 * into valid UUIDs required by Supabase PostgreSQL tables.
 */
object SupabaseUuidMapper {
    const val ROUTE_1_BSD_TO_UMN = "10000000-0000-0000-0000-000000000001"
    const val ROUTE_2_GADING_SERPONG_LOOP = "10000000-0000-0000-0000-000000000002"
    const val ROUTE_3_GROGOL_TO_UMN = "10000000-0000-0000-0000-000000000003"
    const val ROUTE_4_UMN_TO_GROGOL = "10000000-0000-0000-0000-000000000004"
    const val ROUTE_5_TANGCITY_TO_UMN_MNP = "10000000-0000-0000-0000-000000000005"
    const val ROUTE_6_UMN_TO_TANGCITY = "10000000-0000-0000-0000-000000000006"
    const val ROUTE_7_CISAUK_TO_UMN = "10000000-0000-0000-0000-000000000007"
    const val ROUTE_8_UMN_TO_CISAUK = "10000000-0000-0000-0000-000000000008"
    const val ROUTE_9_UMN_TO_BSD = "10000000-0000-0000-0000-000000000009"

    const val DEFAULT_BSD_ROUTE_UUID = ROUTE_1_BSD_TO_UMN
    const val DEFAULT_GADING_SERPONG_ROUTE_UUID = ROUTE_2_GADING_SERPONG_LOOP
    const val DEFAULT_FALLBACK_DRIVER_UUID = "181913bf-e6ad-46ae-a2b3-61e34c3b590d"

    val ROUTE_CATALOG = mapOf(
        ROUTE_1_BSD_TO_UMN to "Pasar Modern BSD ke UMN",
        ROUTE_2_GADING_SERPONG_LOOP to "Rute Keliling Gading Serpong",
        ROUTE_3_GROGOL_TO_UMN to "Grogol ke UMN",
        ROUTE_4_UMN_TO_GROGOL to "UMN ke Grogol",
        ROUTE_5_TANGCITY_TO_UMN_MNP to "Tangerang City ke UMN/MNP",
        ROUTE_6_UMN_TO_TANGCITY to "UMN ke Tangerang City",
        ROUTE_7_CISAUK_TO_UMN to "Intermoda Cisauk ke UMN",
        ROUTE_8_UMN_TO_CISAUK to "UMN ke Intermoda Cisauk",
        ROUTE_9_UMN_TO_BSD to "UMN ke Pasar Modern BSD",
    )

    /**
     * Converts a local route ID (slugs like "bsd", "bsd_umn", "gading_serpong", or a UUID)
     * into a valid UUID string suitable for Supabase PostgreSQL route_id (UUID) columns.
     * Returns null if string is empty, blank, "all", or an unrecognized non-UUID string.
     */
    fun toRemoteRouteUuid(routeId: String?): String? {
        if (routeId.isNullOrBlank() || (routeId.lowercase() == "all")) return null
        if (isValidUuid(routeId)) return routeId

        return when (routeId.lowercase().trim()) {
            "bsd", "bsd_umn", "bsd-umn", "pasar_modern_bsd_ke_umn", "route_1", "1" -> ROUTE_1_BSD_TO_UMN
            "gading_serpong", "gading-serpong", "gading_serpong_loop", "rute_keliling_gading_serpong", "route_2", "2" -> ROUTE_2_GADING_SERPONG_LOOP
            "grogol_umn", "grogol-umn", "grogol_ke_umn", "route_3", "3" -> ROUTE_3_GROGOL_TO_UMN
            "umn_grogol", "umn-grogol", "umn_ke_grogol", "route_4", "4" -> ROUTE_4_UMN_TO_GROGOL
            "tangerang_city_umn_mnp", "tangcity_umn", "tangerang_city_ke_umn", "tangerang_city_ke_umn_mnp", "route_5", "5" -> ROUTE_5_TANGCITY_TO_UMN_MNP
            "umn_tangerang_city", "umn_tangcity", "umn_ke_tangerang_city", "route_6", "6" -> ROUTE_6_UMN_TO_TANGCITY
            "cisauk_umn", "intermoda_umn", "intermoda_cisauk_ke_umn", "cisauk", "route_7", "7" -> ROUTE_7_CISAUK_TO_UMN
            "umn_cisauk", "umn_intermoda", "umn_ke_intermoda_cisauk", "route_8", "8" -> ROUTE_8_UMN_TO_CISAUK
            "umn_bsd", "umn-bsd", "umn_ke_pasar_modern_bsd", "route_9", "9" -> ROUTE_9_UMN_TO_BSD
            else -> null
        }
    }

    /**
     * Gets the human-readable route name for a given route ID or UUID.
     */
    fun getRouteName(routeId: String?): String {
        val uuid = toRemoteRouteUuid(routeId)
        return ROUTE_CATALOG[uuid] ?: if (!routeId.isNullOrBlank()) "Rute $routeId" else "Rute Shuttle"
    }

    /**
     * Validates if a string is a valid UUID. Returns the UUID string if valid, or null if invalid/blank.
     */
    fun toValidUuidOrNull(uuidStr: String?): String? {
        if (uuidStr.isNullOrBlank()) return null
        return if (isValidUuid(uuidStr)) uuidStr else null
    }

    /**
     * Validates if a profile/author ID is a valid UUID.
     * If not valid (e.g. "driver_id" or "default_user"), returns a fallback UUID
     * to prevent PostgreSQL 22P02 invalid input syntax errors.
     */
    fun toValidProfileUuidOrFallback(profileId: String?): String {
        if (!profileId.isNullOrBlank() && isValidUuid(profileId)) {
            return profileId
        }
        return DEFAULT_FALLBACK_DRIVER_UUID
    }

    fun isValidUuid(str: String): Boolean {
        return try {
            UUID.fromString(str)
            true
        } catch (_: IllegalArgumentException) {
            false
        }
    }
}
