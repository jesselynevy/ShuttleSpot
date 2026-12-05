package com.beg.shuttlespot.data.remote

internal const val PASSWORD_COMPLEXITY_MESSAGE =
    "Password should contain character and digits."

internal fun Throwable.isAlreadyRegisteredAuthError(): Boolean =
    "user already registered" in message.orEmpty().lowercase()

internal fun Throwable.isInvalidLoginCredentials(): Boolean =
    message.orEmpty().lowercase().let {
        "invalid login credentials" in it || "invalid_credentials" in it
    }

internal suspend fun Throwable.toPassengerSignInMessage(
    accountExists: suspend () -> Boolean,
): String = when (runCatching { accountExists() }.getOrNull()) {
    false -> "Email belum terdaftar. Silakan buat akun mahasiswa."
    true -> if (isInvalidLoginCredentials()) {
        "Password salah. Silakan coba lagi."
    } else {
        toSafeAuthMessage()
    }
    null -> toSafeAuthMessage()
}

internal fun Throwable.toSafeAuthMessage(): String {
    val rawMessage = message.orEmpty().lowercase()

    return when {
        "weak_password" in rawMessage ||
            "password should contain" in rawMessage ->
            PASSWORD_COMPLEXITY_MESSAGE

        "email not confirmed" in rawMessage ->
            "Email belum dikonfirmasi. Periksa inbox atau kirim ulang email konfirmasi."

        isInvalidLoginCredentials() ->
            "Email atau password salah."

        "user already registered" in rawMessage ->
            "Email tersebut sudah terdaftar."

        "rate limit" in rawMessage ||
            "rate_limit" in rawMessage ||
            "over_email_send_rate_limit" in rawMessage ->
            "Terlalu banyak percobaan. Tunggu beberapa saat."

        else ->
            "Operasi autentikasi gagal. Silakan coba lagi."
    }
}

internal fun Throwable.toSafeDriverAuthMessage(): String {
    val rawMessage = message.orEmpty().lowercase()
    return when {
        "driver account inactive" in rawMessage ->
            "Akun driver dinonaktifkan. Hubungi koordinator shuttle."

        "driver account required" in rawMessage ->
            "Akun ini bukan akun driver."

        "invalid login credentials" in rawMessage ->
            "Nomor telepon atau password salah."

        else -> toSafeAuthMessage()
    }
}
