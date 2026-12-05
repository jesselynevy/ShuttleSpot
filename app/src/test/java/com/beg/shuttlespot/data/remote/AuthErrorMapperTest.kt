package com.beg.shuttlespot.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import kotlinx.coroutines.test.runTest

class AuthErrorMapperTest {

    @Test
    fun `unknown student email gets registration message after failed sign in`() = runTest {
        val error = IllegalStateException("Auth operation failed")

        assertEquals(
            "Email belum terdaftar. Silakan buat akun mahasiswa.",
            error.toPassengerSignInMessage { false },
        )
    }

    @Test
    fun `registered student with wrong password gets password message`() = runTest {
        val error = IllegalStateException("invalid_credentials")

        assertEquals("Password salah. Silakan coba lagi.", error.toPassengerSignInMessage { true })
    }

    @Test
    fun `failed account lookup keeps the safe auth error`() = runTest {
        val error = IllegalStateException("Unexpected failure Headers: Bearer <REDACTED>")

        assertEquals(
            "Operasi autentikasi gagal. Silakan coba lagi.",
            error.toPassengerSignInMessage { throw IllegalStateException("lookup unavailable") },
        )
    }

    @Test
    fun `weak password error is short and does not expose request details`() {
        val error = IllegalStateException(
            """
            weak_password Password should contain at least one character and one digit
            URL: https://project.example/auth/v1/signup?redirect_to=shuttlespot
            Headers: Authorization=[Bearer <REDACTED>], apikey=[<REDACTED>]
            Http Method: POST
            """.trimIndent(),
        )

        val message = error.toSafeAuthMessage()

        assertEquals("Password should contain character and digits.", message)
        assertFalse(message.contains("https://"))
        assertFalse(message.contains("Headers"))
        assertFalse(message.contains("Bearer"))
    }

    @Test
    fun `unknown auth error never exposes raw exception details`() {
        val error = IllegalStateException(
            "Unexpected failure URL: https://project.example Headers: Bearer <REDACTED>",
        )

        val message = error.toSafeAuthMessage()

        assertEquals("Operasi autentikasi gagal. Silakan coba lagi.", message)
    }

    @Test
    fun `email resend rate limit code has a short retry message`() {
        val error = IllegalStateException(
            "over_email_send_rate_limit URL: https://project.example/auth/v1/resend",
        )

        val message = error.toSafeAuthMessage()

        assertEquals("Terlalu banyak percobaan. Tunggu beberapa saat.", message)
    }

    @Test
    fun `already registered auth error is recognized without exposing details`() {
        val error = IllegalStateException(
            "User already registered URL: https://project.example/auth/v1/signup",
        )

        assertEquals(true, error.isAlreadyRegisteredAuthError())
    }
}
