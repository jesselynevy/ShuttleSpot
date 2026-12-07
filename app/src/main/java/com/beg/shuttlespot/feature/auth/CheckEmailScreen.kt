package com.beg.shuttlespot.feature.auth

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beg.shuttlespot.R

/**
 * Shown after student sign-up. Uses the same top spacing (168dp) and side padding (28dp)
 * as the driver sign-in screen so the title lines up across auth screens.
 * The whole column scrolls; it has no weight() children, so it is safe inside verticalScroll.
 */
@Composable
fun CheckEmailScreen(
    email: String,
    onBackToSignIn: () -> Unit,
    viewModel: AuthViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(168.dp))
        Text(
            text = stringResource(R.string.auth_check_email_title),
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.headlineSmall,
            color = colors.onBackground,
        )
        Spacer(Modifier.height(36.dp))
        Text(
            text = stringResource(R.string.auth_confirmation_sent_to),
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onBackground,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = email,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.titleMedium,
            color = colors.onBackground,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.auth_check_email_description),
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onBackground,
        )
        state.messageRes?.let {
            Spacer(Modifier.height(12.dp))
            Text(stringResource(it), color = colors.primary, textAlign = TextAlign.Center)
        }
        state.error?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, color = colors.error, textAlign = TextAlign.Center)
        }
        state.errorRes?.let {
            Spacer(Modifier.height(12.dp))
            Text(stringResource(it), color = colors.error, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(32.dp))
        Button(
            onClick = { viewModel.resendConfirmation(email) },
            enabled = !state.loading,
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(6.dp),
        ) {
            Text(stringResource(if (state.loading) R.string.auth_sending else R.string.auth_resend_email))
        }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onBackToSignIn) {
            Text(stringResource(R.string.auth_back_to_login))
        }
        Spacer(Modifier.height(24.dp))
    }
}
