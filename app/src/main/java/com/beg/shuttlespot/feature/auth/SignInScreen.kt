package com.beg.shuttlespot.feature.auth

// Overview: Defines sign in screen for the feature auth area of ShuttleSpot.

// Dependencies used by this file.
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beg.shuttlespot.R
import com.beg.shuttlespot.core.model.AppSession
import com.beg.shuttlespot.core.ui.components.StudentOnboardingProgressHeader
import com.beg.shuttlespot.core.ui.components.StudentOnboardingStep

@Composable
// Renders the sign in screen UI section.
fun SignInScreen(
    isDriver: Boolean,
    accountAlreadyRegistered: Boolean = false,
    onSuccess: (AppSession) -> Unit,
    onCreateAccount: () -> Unit,
    onForgotPassword: () -> Unit,
    showPassengerOnboardingProgress: Boolean = false,
    viewModel: AuthViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.signedInSession) {
        state.signedInSession?.let(onSuccess)
    }
    if (isDriver) {
        DriverSignInContent(state, viewModel::signInDriver)
    } else {
        PassengerSignInContent(
            state = state,
            showProgress = showPassengerOnboardingProgress,
            onLogin = viewModel::signInPassenger,
            onCreateAccount = onCreateAccount,
            onForgotPassword = onForgotPassword,
            accountAlreadyRegistered = accountAlreadyRegistered,
        )
    }
}

@Composable
// Renders the driver sign in content UI section.
private fun DriverSignInContent(
    state: AuthUiState,
    onLogin: (String, String) -> Unit,
) {
    var phoneNumber by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var showAdminHelp by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme

    Box(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding(),
    ) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp),
        ) {
            Spacer(Modifier.height(168.dp))
            Text(
                text = stringResource(R.string.driver_login_title),
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.headlineSmall,
                color = colors.onBackground,
            )
            Spacer(Modifier.height(36.dp))
            Text(
                text = stringResource(R.string.driver_login_description),
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onBackground,
            )
            Spacer(Modifier.height(32.dp))
            Text(stringResource(R.string.driver_phone), style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    modifier = Modifier.height(56.dp),
                    shape = RoundedCornerShape(6.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.outline),
                ) {
                    Box(Modifier.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                        Text("🇮🇩 +62", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                OutlinedTextField(
                    value = phoneNumber,
                    onValueChange = { phoneNumber = it.filter(Char::isDigit) },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text(stringResource(R.string.driver_phone_hint)) },
                    singleLine = true,
                    shape = RoundedCornerShape(6.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                )
            }
            Spacer(Modifier.height(28.dp))
            Text(stringResource(R.string.auth_password), style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(4.dp))
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(6.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                        Icon(
                            imageVector = if (passwordVisible) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                            contentDescription = stringResource(
                                if (passwordVisible) R.string.sso_hide_password else R.string.sso_show_password,
                            ),
                        )
                    }
                },
            )
            state.error?.let {
                Spacer(Modifier.height(12.dp))
                Text(it, color = colors.error, style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(144.dp))
        }

        Column(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .padding(horizontal = 28.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Button(
                onClick = { onLogin("+62${phoneNumber.removePrefix("62").removePrefix("0")}", password) },
                enabled = !state.loading,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(6.dp),
            ) {
                Text(if (state.loading) "Memeriksa…" else stringResource(R.string.sso_login))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.driver_no_account), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { showAdminHelp = true }) {
                    Text(
                        stringResource(R.string.driver_contact_admin),
                        style = MaterialTheme.typography.bodySmall,
                        textDecoration = TextDecoration.Underline,
                    )
                }
            }
        }
    }
    if (showAdminHelp) {
        AlertDialog(
            onDismissRequest = { showAdminHelp = false },
            title = { Text(stringResource(R.string.driver_admin_help_title)) },
            text = { Text(stringResource(R.string.driver_admin_help_message)) },
            confirmButton = {
                TextButton(onClick = { showAdminHelp = false }) { Text(stringResource(R.string.driver_admin_help_ok)) }
            },
        )
    }
}

@Composable
// Renders the passenger sign in content UI section.
private fun PassengerSignInContent(
    state: AuthUiState,
    showProgress: Boolean,
    onLogin: (String, String) -> Unit,
    onCreateAccount: () -> Unit,
    onForgotPassword: () -> Unit,
    accountAlreadyRegistered: Boolean,
) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = 32.dp),
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight)) {
            if (showProgress) StudentOnboardingProgressHeader(StudentOnboardingStep.SSO) else Spacer(Modifier.height(20.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = colors.surface),
                border = BorderStroke(1.dp, colors.outline),
            ) {
                Column(Modifier.padding(horizontal = 28.dp, vertical = 32.dp)) {
                    Text(stringResource(R.string.sso_title), Modifier.align(Alignment.CenterHorizontally), color = colors.primaryContainer, style = MaterialTheme.typography.displaySmall)
                    if (accountAlreadyRegistered) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.auth_account_already_registered),
                            color = colors.primary,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    Spacer(Modifier.height(28.dp))
                    Text(stringResource(R.string.sso_email_label), style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(value = username, onValueChange = { username = it }, modifier = Modifier.fillMaxWidth(), placeholder = { Text("e.g name@student.umn.ac.id") }, singleLine = true)
                    Spacer(Modifier.height(16.dp))
                    Text(stringResource(R.string.sso_password_label), style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                Icon(
                                    imageVector = if (passwordVisible) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                                    contentDescription = stringResource(if (passwordVisible) R.string.sso_hide_password else R.string.sso_show_password),
                                )
                            }
                        },
                    )
                    state.error?.let {
                        Spacer(Modifier.height(12.dp))
                        Text(it, color = colors.error, style = MaterialTheme.typography.bodyMedium)
                    }
                    TextButton(
                        onClick = onForgotPassword,
                        modifier = Modifier.align(Alignment.End),
                    ) {
                        Text(stringResource(R.string.auth_forgot_password_action))
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
            Spacer(Modifier.weight(1f))
            Button(onClick = { onLogin(username, password) }, enabled = !state.loading, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text(if (state.loading) "Memeriksa…" else stringResource(R.string.sso_login))
            }
            TextButton(
                onClick = onCreateAccount,
                enabled = !state.loading,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.auth_create_student_account))
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
