package com.beg.shuttlespot.feature.auth

import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beg.shuttlespot.R

@Composable
fun DriverPasswordChangeScreen(
    onPasswordUpdated: () -> Unit,
    viewModel: AuthViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var currentPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }

    LaunchedEffect(state.passwordUpdated) {
        if (state.passwordUpdated) onPasswordUpdated()
    }

    Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp),
        ) {
            Spacer(Modifier.height(168.dp))
            Text(
                text = stringResource(R.string.driver_password_change_title),
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.headlineSmall,
            )
            Spacer(Modifier.height(36.dp))
            Text(
                text = stringResource(R.string.driver_password_change_description),
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(32.dp))
            PasswordField(
                value = currentPassword,
                onValueChange = { currentPassword = it },
                label = stringResource(R.string.driver_temporary_password),
            )
            Spacer(Modifier.height(16.dp))
            PasswordField(
                value = newPassword,
                onValueChange = { newPassword = it },
                label = stringResource(R.string.auth_new_password),
            )
            Spacer(Modifier.height(16.dp))
            PasswordField(
                value = confirmation,
                onValueChange = { confirmation = it },
                label = stringResource(R.string.auth_new_password_confirmation),
            )
            state.error?.let {
                Spacer(Modifier.height(12.dp))
                Text(it, color = MaterialTheme.colorScheme.error)
            }
            state.errorRes?.let {
                Spacer(Modifier.height(12.dp))
                Text(stringResource(it), color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(96.dp))
        }
        Button(
            onClick = {
                viewModel.updateDriverPassword(
                    currentPassword = currentPassword,
                    newPassword = newPassword,
                    confirmation = confirmation,
                )
            },
            enabled = !state.loading &&
                currentPassword.isNotBlank() &&
                newPassword.isNotBlank() &&
                confirmation.isNotBlank(),
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .padding(horizontal = 28.dp, vertical = 16.dp).height(48.dp),
        ) {
            Text(
                stringResource(
                    if (state.loading) R.string.auth_saving
                    else R.string.auth_save_password,
                ),
            )
        }
    }
}

@Composable
private fun PasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        visualTransformation = if (visible) {
            VisualTransformation.None
        } else {
            PasswordVisualTransformation()
        },
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    imageVector = if (visible) {
                        Icons.Filled.Visibility
                    } else {
                        Icons.Filled.VisibilityOff
                    },
                    contentDescription = stringResource(
                        if (visible) R.string.sso_hide_password
                        else R.string.sso_show_password,
                    ),
                )
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}
