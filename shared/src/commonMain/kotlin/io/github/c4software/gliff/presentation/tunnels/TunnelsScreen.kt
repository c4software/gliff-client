package io.github.c4software.gliff.presentation.tunnels

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.c4software.gliff.domain.tunnel.LoginState
import io.github.c4software.gliff.domain.tunnel.Tunnel
import io.github.c4software.gliff.presentation.theme.Strings
import io.github.c4software.gliff.presentation.theme.loginFailure
import io.github.c4software.gliff.presentation.theme.rememberStrings
import org.koin.compose.viewmodel.koinViewModel

/** The Tailscale screen: the tunnels, their login state, and a form to create or edit one. */
@Composable
fun TunnelsRoute(
    onBack: () -> Unit,
    strings: Strings = rememberStrings(),
    /** The id of a Tunnel to log in as soon as the screen opens, when a session sent the user here. */
    login: String? = null,
    viewModel: TunnelsViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    LaunchedEffect(login) { login?.let(viewModel::loginInBrowser) }
    TunnelsContent(
        state, strings, onBack,
        onSave = viewModel::save,
        onDelete = viewModel::askToDelete,
        onConfirmDelete = viewModel::confirmDelete,
        onCancelDelete = viewModel::cancelDelete,
        onLoginWithKey = viewModel::loginWithKey,
        onDismissLoginFailure = viewModel::dismissLoginFailure,
        onLoginInBrowser = viewModel::loginInBrowser,
        onCancelLogin = viewModel::cancelBrowserLogin,
        onLogout = viewModel::logout,
        onBrowserLoginOpened = viewModel::browserLoginOpened,
        onRefresh = viewModel::refresh,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TunnelsContent(
    state: TunnelsUiState,
    strings: Strings,
    onBack: () -> Unit,
    onSave: (Tunnel) -> Unit,
    onDelete: (String) -> Unit = {},
    onConfirmDelete: () -> Unit = {},
    onCancelDelete: () -> Unit = {},
    onLoginWithKey: (Tunnel, String) -> Unit = { _, _ -> },
    onDismissLoginFailure: () -> Unit = {},
    onLoginInBrowser: (Tunnel) -> Unit = {},
    onCancelLogin: (String) -> Unit = {},
    onLogout: (Tunnel) -> Unit = {},
    onBrowserLoginOpened: () -> Unit = {},
    onRefresh: () -> Unit = {},
) {
    var keyFor by remember { mutableStateOf<TunnelItem?>(null) }
    var loggingOut by remember { mutableStateOf<TunnelItem?>(null) }
    val uriHandler = LocalUriHandler.current
    LaunchedEffect(state.browserLogin) {
        state.browserLogin?.let {
            uriHandler.openUri(it.url)
            onBrowserLoginOpened()
        }
    }
    LaunchedEffect(Unit) { onRefresh() }
    var editing by remember { mutableStateOf<TunnelItem?>(null) }
    var adding by remember { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.tailscale) },
                navigationIcon = { TextButton(onClick = onBack) { Text(strings.back) } },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { adding = true }) { Text(strings.addTunnel) }
        },
    ) { padding ->
        if (state.tunnels.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding).padding(24.dp), contentAlignment = Alignment.Center) {
                Column(Modifier.widthIn(max = 480.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(strings.noTunnels, style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(12.dp))
                    Text(
                        strings.tunnelsExplain,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Start,
                    )
                }
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                // Clear of the button floating over the last row.
                contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(state.tunnels, key = { it.tunnel.id }) { item ->
                    TunnelRow(
                        item, strings,
                        loggingIn = item.tunnel.id in state.loggingIn,
                        onLoginInBrowser = { onLoginInBrowser(item.tunnel) },
                        onCancelLogin = { onCancelLogin(item.tunnel.id) },
                        onLogout = { loggingOut = item },
                        onLoginWithKey = { keyFor = item },
                        onClick = { editing = item },
                    )
                }
            }
        }
    }
    if (adding) {
        TunnelDialog(
            TunnelItem(state.newTunnel, LoginState.NeedsLogin),
            isNew = true,
            strings = strings,
            onDismiss = { adding = false },
            onSave = {
                onSave(it)
                adding = false
            },
        )
    }
    editing?.let { item ->
        TunnelDialog(
            item,
            isNew = false,
            strings = strings,
            onDismiss = { editing = null },
            onSave = {
                onSave(it)
                editing = null
            },
            onDelete = {
                onDelete(item.tunnel.id)
                editing = null
            },
        )
    }
    loggingOut?.let { item ->
        AlertDialog(
            onDismissRequest = { loggingOut = null },
            title = { Text(strings.logoutTitle(item.tunnel.name)) },
            text = { Text(strings.logoutExplain) },
            confirmButton = {
                TextButton(onClick = {
                    onLogout(item.tunnel)
                    loggingOut = null
                }) { Text(strings.logoutAction, color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { loggingOut = null }) { Text(strings.cancel) } },
        )
    }
    keyFor?.let { item ->
        AuthKeyDialog(
            item.tunnel.name, strings,
            onDismiss = { keyFor = null },
            onLogin = { key ->
                onLoginWithKey(item.tunnel, key)
                keyFor = null
            },
        )
    }
    state.loginFailure?.let { failure ->
        val name = state.tunnels.firstOrNull { it.tunnel.id == failure.tunnelId }?.tunnel?.name.orEmpty()
        AlertDialog(
            onDismissRequest = onDismissLoginFailure,
            title = { Text(strings.loginFailedTitle(name)) },
            text = { Text(strings.loginFailure(failure.error)) },
            confirmButton = { TextButton(onClick = onDismissLoginFailure) { Text(strings.close) } },
        )
    }
    state.deleting?.let { deletion ->
        AlertDialog(
            onDismissRequest = onCancelDelete,
            title = { Text(strings.deleteTunnelTitle(deletion.tunnel.name)) },
            text = {
                Text(
                    if (deletion.machines.isEmpty()) strings.deleteTunnelUnused
                    else strings.deleteTunnelUsed(deletion.machines.joinToString(", ") { it.address }),
                )
            },
            confirmButton = {
                TextButton(onClick = onConfirmDelete) { Text(strings.delete, color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = onCancelDelete) { Text(strings.cancel) } },
        )
    }
}

@Composable
private fun TunnelRow(
    item: TunnelItem,
    strings: Strings,
    loggingIn: Boolean,
    onLoginInBrowser: () -> Unit,
    onCancelLogin: () -> Unit,
    onLogout: () -> Unit,
    onLoginWithKey: () -> Unit,
    onClick: () -> Unit,
) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(item.tunnel.name, style = MaterialTheme.typography.titleMedium)
            Text(
                "${item.tunnel.deviceName} · " + (item.tunnel.controlUrl.ifBlank { strings.controlServerDefault }),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                strings.login(item.login),
                style = MaterialTheme.typography.bodyMedium,
                color = if (item.login == LoginState.LoggedIn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
            if (loggingIn) {
                Text(strings.loggingIn, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = onCancelLogin) { Text(strings.cancel) }
            } else if (item.login != LoginState.LoggedIn) {
                Row {
                    TextButton(onClick = onLoginInBrowser) { Text(strings.loginInBrowser) }
                    TextButton(onClick = onLoginWithKey) { Text(strings.loginWithKey) }
                }
            } else {
                TextButton(onClick = onLogout) { Text(strings.logoutAction) }
            }
        }
    }
}

@Composable
private fun AuthKeyDialog(name: String, strings: Strings, onDismiss: () -> Unit, onLogin: (String) -> Unit) {
    var key by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.loginWithKeyTitle(name)) },
        text = {
            OutlinedTextField(
                value = key,
                onValueChange = { key = it },
                label = { Text(strings.authKey) },
                placeholder = { Text("tskey-auth-…") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Password,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(enabled = key.isNotBlank(), onClick = { onLogin(key) }) { Text(strings.logIn) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(strings.cancel) } },
    )
}

internal fun Strings.login(state: LoginState): String = when (state) {
    LoginState.LoggedIn -> loginLoggedIn
    LoginState.NeedsLogin -> loginNeedsLogin
    LoginState.Expired -> loginExpired
    LoginState.LoggedOut -> loginLoggedOut
}

@Composable
private fun TunnelDialog(
    item: TunnelItem,
    isNew: Boolean,
    strings: Strings,
    onDismiss: () -> Unit,
    onSave: (Tunnel) -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    val initial = item.tunnel
    var name by remember { mutableStateOf(initial.name) }
    var controlUrl by remember { mutableStateOf(initial.controlUrl) }
    var deviceName by remember { mutableStateOf(initial.deviceName) }
    var showError by remember { mutableStateOf(false) }
    val plain = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Uri)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) strings.addTunnel else strings.editTunnel) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(strings.tunnelName) },
                    singleLine = true,
                    isError = showError && name.isBlank(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = controlUrl,
                    onValueChange = { controlUrl = it },
                    label = { Text(strings.controlServer) },
                    placeholder = { Text(strings.controlServerDefault) },
                    singleLine = true,
                    keyboardOptions = plain,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = deviceName,
                    onValueChange = { deviceName = it },
                    label = { Text(strings.deviceName) },
                    singleLine = true,
                    enabled = item.deviceNameEditable,
                    supportingText = if (item.deviceNameEditable) null else ({ Text(strings.deviceNameLocked) }),
                    keyboardOptions = plain,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (name.isBlank() || deviceName.isBlank()) {
                    showError = true
                    return@TextButton
                }
                onSave(initial.copy(name = name.trim(), controlUrl = controlUrl.trim(), deviceName = deviceName.trim()))
            }) { Text(strings.save) }
        },
        dismissButton = {
            Row {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) { Text(strings.delete, color = MaterialTheme.colorScheme.error) }
                }
                TextButton(onClick = onDismiss) { Text(strings.cancel) }
            }
        },
    )
}
