package io.github.miyako.fourd.sample

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.github.miyako.fourd.compose.FourDDraftState
import io.github.miyako.fourd.compose.FourDProvider
import io.github.miyako.fourd.compose.collectFourDSessionAsState
import io.github.miyako.fourd.compose.rememberFourDClient
import io.github.miyako.fourd.compose.rememberFourDDraft
import io.github.miyako.fourd.compose.rememberFourDSelectionState
import io.github.miyako.fourd.core.FourDError
import io.github.miyako.fourd.core.FourDException
import io.github.miyako.fourd.orda.FourDEntity
import io.github.miyako.fourd.orda.SaveResult
import io.github.miyako.fourd.rest.QueryOptions
import io.github.miyako.fourd.session.SessionState
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Employee Directory sample. It talks only to an explicitly configured 4D server and
 * uses the same SDK API on desktop, iOS, and (when enabled) Android.
 */
@Composable
fun EmployeeDirectoryApp(
    baseUrl: String = "http://127.0.0.1:19712",
    allowInsecureHttp: Boolean = true,
) {
    val client = rememberFourDClient {
        this.baseUrl = baseUrl
        this.allowInsecureHttp = allowInsecureHttp
        session {
            persistCookies = true
            persistSessionState = true
            storageNamespace = "fourd-sample"
        }
    }
    FourDProvider(client) {
        MaterialTheme {
            Surface(modifier = Modifier.fillMaxSize()) {
                val session by collectFourDSessionAsState()
                when (val state = session) {
                    is SessionState.Authenticated -> EmployeeDirectory(baseUrl)
                    else -> LoginScreen(
                        baseUrl = baseUrl,
                        persistedSession = state !is SessionState.Disconnected,
                    )
                }
            }
        }
    }
}

@Composable
private fun LoginScreen(baseUrl: String, persistedSession: Boolean) {
    val client = io.github.miyako.fourd.compose.LocalFourDClient.current
    val scope = rememberCoroutineScope()
    var username by remember { mutableStateOf("admin") }
    var password by remember { mutableStateOf("admin") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (persistedSession) runCatching { client.restoreSession() }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text("4D Employee Directory", style = MaterialTheme.typography.headlineMedium)
        Text(baseUrl, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(username, { username = it }, label = { Text("Username") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(
            password,
            { password = it },
            label = { Text("Password") },
            modifier = Modifier.fillMaxWidth(),
        )
        if (error != null) {
            Text(error!!, color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(12.dp))
        Button(
            enabled = !busy && username.isNotBlank(),
            onClick = {
                scope.launch {
                    busy = true
                    error = null
                    try {
                        val guest = client.authenticateGuest()
                        if (!guest.isSuccess) {
                            error = "Guest catalog request failed"
                            return@launch
                        }
                        val result = client.login(username, password)
                        if (!result.isSuccess) {
                            error = (result as? io.github.miyako.fourd.session.AuthenticationResult.Failure)
                                ?.error?.message ?: "Login failed"
                        }
                    } catch (e: FourDException) {
                        error = e.error.message ?: "Login failed"
                    } finally {
                        busy = false
                    }
                }
            },
        ) {
            Text(if (busy) "Signing in…" else "Sign in")
        }
    }
}

@Composable
private fun EmployeeDirectory(baseUrl: String) {
    val client = io.github.miyako.fourd.compose.LocalFourDClient.current
    val employees = remember { client.dataClass("Employees") }
    val state = rememberFourDSelectionState(employees, QueryOptions(top = 25))
    val items by state.items.collectAsState()
    val loading by state.isLoading.collectAsState()
    val loadingMore by state.isLoadingMore.collectAsState()
    val hasMore by state.hasMore.collectAsState()
    val error by state.error.collectAsState()
    var search by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<FourDEntity?>(null) }
    var isNew by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) { state.refresh() }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Text("Employees", style = MaterialTheme.typography.headlineMedium)
                Text(baseUrl, style = MaterialTheme.typography.bodySmall)
            }
            Row {
                TextButton(onClick = {
                    scope.launch {
                        val entity = employees.create(JsonObject(emptyMap()))
                        isNew = true
                        editing = entity
                    }
                }) { Text("New") }
                TextButton(onClick = { scope.launch { state.refresh() } }) { Text("Refresh") }
                TextButton(onClick = {
                    scope.launch {
                        client.logout()
                    }
                }) { Text("Sign out") }
            }
        }
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            label = { Text("Filter loaded rows") },
            modifier = Modifier.fillMaxWidth(),
        )
        if (error != null) {
            Text(error!!.message ?: "Query failed", color = MaterialTheme.colorScheme.error)
        }
        if (loading) {
            Text("Loading…")
        }
        val visible = items.filter { entity ->
            val first = entity.get("firstName")?.jsonPrimitive?.contentOrNull.orEmpty()
            val last = entity.get("lastName")?.jsonPrimitive?.contentOrNull.orEmpty()
            search.isBlank() || first.contains(search, ignoreCase = true) || last.contains(search, ignoreCase = true)
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            items(visible, key = { it.key ?: it.hashCode().toString() }) { entity ->
                EmployeeRow(entity, onClick = { editing = entity })
            }
        }
        if (hasMore) {
            TextButton(enabled = !loadingMore, onClick = { scope.launch { state.loadNext() } }) {
                Text(if (loadingMore) "Loading more…" else "Load more")
            }
        }
    }

    editing?.let { entity ->
        EmployeeEditor(entity, isNew, onClose = {
            editing = null
            isNew = false
        }, onChanged = { scope.launch { state.refresh() } })
    }
}

@Composable
private fun EmployeeRow(entity: FourDEntity, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Column(Modifier.padding(12.dp)) {
            Text(
                "${entity.get("firstName")?.jsonPrimitive?.contentOrNull.orEmpty()} " +
                    entity.get("lastName")?.jsonPrimitive?.contentOrNull.orEmpty(),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(entity.get("fullName")?.jsonPrimitive?.contentOrNull ?: "Calculated fullName", style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onClick) { Text("Edit") }
        }
    }
}

@Composable
private fun EmployeeEditor(
    entity: FourDEntity,
    isNew: Boolean,
    onClose: () -> Unit,
    onChanged: () -> Unit,
) {
    val draft = rememberFourDDraft(entity)
    val scope = rememberCoroutineScope()
    var firstName by remember(entity) { mutableStateOf(draft.get("firstName")?.jsonPrimitive?.contentOrNull.orEmpty()) }
    var lastName by remember(entity) { mutableStateOf(draft.get("lastName")?.jsonPrimitive?.contentOrNull.orEmpty()) }
    var salary by remember(entity) { mutableStateOf(draft.get("salary")?.jsonPrimitive?.contentOrNull.orEmpty()) }
    var message by remember(entity) { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onClose) {
        Surface(shape = MaterialTheme.shapes.large) {
            Column(Modifier.padding(20.dp)) {
                Text(if (isNew) "New Employee" else "Employee ${entity.key}", style = MaterialTheme.typography.titleLarge)
                OutlinedTextField(firstName, { firstName = it }, label = { Text("First name") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(lastName, { lastName = it }, label = { Text("Last name") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(salary, { salary = it }, label = { Text("Salary") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                draft.error?.let { Text(it.message ?: "Request failed", color = MaterialTheme.colorScheme.error) }
                draft.conflict?.let {
                    Text("Stamp conflict: the server changed this entity.", color = MaterialTheme.colorScheme.error)
                    Text(
                        "Server: ${it.serverEntity?.get("firstName")?.jsonPrimitive?.contentOrNull.orEmpty()} " +
                            it.serverEntity?.get("lastName")?.jsonPrimitive?.contentOrNull.orEmpty(),
                    )
                }
                message?.let { Text(it) }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = !busy, onClick = {
                        scope.launch {
                            busy = true
                            message = null
                            draft.set("firstName", firstName)
                            draft.set("lastName", lastName)
                            salary.toDoubleOrNull()?.let { draft.set("salary", it) }
                            try {
                                when (val result = draft.save()) {
                                    is SaveResult.Saved -> {
                                        message = "Saved"
                                        onChanged()
                                        if (isNew) onClose()
                                    }
                                    is SaveResult.Conflict -> message = "Reload the entity before saving again"
                                    is SaveResult.Rejected -> message = result.error.message ?: "Save rejected"
                                }
                            } catch (e: FourDException) {
                                message = e.error.message ?: "Save failed"
                            } finally {
                                busy = false
                            }
                        }
                    }) { Text("Save") }
                    if (draft.conflict != null) {
                        TextButton(onClick = { draft.acceptServerVersion() }) { Text("Discard changes") }
                    }
                    if (!isNew) {
                        TextButton(enabled = !busy, onClick = {
                            scope.launch {
                                try {
                                    draft.delete()
                                    onChanged()
                                    onClose()
                                } catch (e: FourDException) {
                                    message = e.error.message
                                }
                            }
                        }) { Text("Delete") }
                    }
                    TextButton(onClick = onClose) { Text("Close") }
                }
            }
        }
    }
}
