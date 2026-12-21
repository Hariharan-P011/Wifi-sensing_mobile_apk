package com.example.wifisensemobile.ui

import androidx.compose.material3.FilledTonalButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import com.example.wifisensemobile.cloud.CloudUiState
import com.example.wifisensemobile.cloud.KeyState
import com.example.wifisensemobile.cloud.PassphraseStrength

/** What the cloud section can ask for. All no-ops by default (previews, tests). */
class CloudActions(
    val signIn: (String, String) -> Unit = { _, _ -> },
    val register: (String, String) -> Unit = { _, _ -> },
    val signOut: () -> Unit = {},
    val createPassphrase: (String, String) -> Unit = { _, _ -> },
    val unlock: (String) -> Unit = {},
    val setBackup: (Boolean) -> Unit = {}, val setSync: (Boolean) -> Unit = {}, val setPhotos: (Boolean) -> Unit = {},
    val setDiagnoses: (Boolean) -> Unit = {}, val setPeriodic: (Boolean) -> Unit = {},
    val syncNow: () -> Unit = {},
    val deleteEverything: (String) -> Unit = {},
    val signInWithGoogle: () -> Unit = {}
)

/** Test hook: starts with the delete confirmation open. */
enum class CloudPanel { NONE, DELETE }

/** Settings -> Cloud backup & sync (optional). Off unless the user signs in; shows "not set up" when the build has no Firebase config. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CloudSection(state: CloudUiState, actions: CloudActions = CloudActions(), initialPanel: CloudPanel = CloudPanel.NONE) {
    Panel("Cloud backup & sync (optional)") {
        if (!state.configured) {
            Text(state.unavailableText)
            Hint("Everything stays on this phone.")
            return@Panel
        }
        Hint("Off until you sign in. Surveys are encrypted on this phone before they are uploaded: the server stores only unreadable data, sizes and times. It never sees network names, addresses or plans.")
        if (!state.signedIn) SignedOut(state, actions) else SignedIn(state, actions, initialPanel)
        if (state.busy) Hint(state.message ?: "Working...")
        else state.message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Good) }
        state.error?.let { Text(it, color = Danger, style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun SignedOut(state: CloudUiState, a: CloudActions) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    OutlinedTextField(email, { email = it }, label = { Text("Email") }, singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Email))
    PasswordField(password, { password = it }, "Account password (6+ characters)")
    Row(horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
        Button(onClick = { a.signIn(email, password) }, enabled = !state.busy && email.isNotBlank() && password.isNotEmpty()) { Text("Sign in") }
        FilledTonalButton(onClick = { a.register(email, password) }, enabled = !state.busy && email.isNotBlank() && password.length >= 6) { Text("Create account") }
    }
    if (state.googleSupported) OutlinedButton(onClick = a.signInWithGoogle, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) { Text("Sign in with Google") }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SignedIn(state: CloudUiState, a: CloudActions, initialPanel: CloudPanel) {
    var confirmDelete by rememberSaveable { mutableStateOf(initialPanel == CloudPanel.DELETE) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text("Signed in"); Hint(state.email.orEmpty()) }
        OutlinedButton(onClick = a.signOut, enabled = !state.busy) { Text("Sign out") }
    }
    when (state.keyState) {
        KeyState.NEEDS_CREATE -> CreatePassphrase(state, a)
        KeyState.NEEDS_UNLOCK -> UnlockPassphrase(state, a)
        KeyState.READY -> {
            ToggleRow("Back up my surveys", state.backup, a.setBackup, "Uploads new and changed surveys.")
            ToggleRow("Sync between my phones", state.sync, a.setSync, "Downloads surveys saved on your other phones. Newest edit wins; deletions sync too.")
            ToggleRow("Include plan photos", state.photos, a.setPhotos, "Photos can show your home. Off by default.")
            ToggleRow("Include Diagnose history", state.diagnoses, a.setDiagnoses, "")
            ToggleRow("Sync automatically", state.periodic, a.setPeriodic, "About once a day, on unmetered Wi-Fi while charging.")
            Hint(state.lastSync?.let { "Last sync: $it" } ?: "Not synced yet.")
            Button(onClick = a.syncNow, enabled = !state.busy) { Text("Sync now") }
        }
        KeyState.NONE -> Hint("Checking your account...")
    }
    if (!confirmDelete) OutlinedButton(onClick = { confirmDelete = true }, enabled = !state.busy) { Text("Delete cloud data and account", color = Danger) }
    else DeleteConfirm(state, a) { confirmDelete = false }
}

@Composable
private fun ToggleRow(title: String, on: Boolean, onChange: (Boolean) -> Unit, hint: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(title); if (hint.isNotEmpty()) Hint(hint) }
        Switch(on, onChange, modifier = Modifier.semantics { contentDescription = title })
    }
}

@Composable
private fun CreatePassphrase(state: CloudUiState, a: CloudActions) {
    var p by rememberSaveable { mutableStateOf("") }
    var again by rememberSaveable { mutableStateOf("") }
    val level = PassphraseStrength.rate(p)
    Text("Create a recovery passphrase", style = MaterialTheme.typography.titleSmall)
    Text("If you lose this passphrase your cloud data cannot be recovered. Nobody can reset it, not even us. Write it down somewhere safe.", color = Danger, style = MaterialTheme.typography.bodySmall)
    PasswordField(p, { p = it }, "Recovery passphrase")
    if (p.isNotEmpty()) Hint("Strength: ${level.label}. A few random words is best.")
    PasswordField(again, { again = it }, "Repeat the passphrase")
    Button(onClick = { a.createPassphrase(p, again) }, enabled = !state.busy && p.isNotEmpty()) { Text("Set passphrase") }
}

@Composable
private fun UnlockPassphrase(state: CloudUiState, a: CloudActions) {
    var p by rememberSaveable { mutableStateOf("") }
    Text("Enter your recovery passphrase", style = MaterialTheme.typography.titleSmall)
    Hint("This account already has backed-up data. The passphrase unlocks it on this phone.")
    PasswordField(p, { p = it }, "Recovery passphrase")
    Button(onClick = { a.unlock(p) }, enabled = !state.busy && p.isNotEmpty()) { Text("Unlock") }
}

@Composable
private fun DeleteConfirm(state: CloudUiState, a: CloudActions, onCancel: () -> Unit) {
    var password by rememberSaveable { mutableStateOf("") }
    Text("Delete cloud data and account?", color = Danger, style = MaterialTheme.typography.titleSmall)
    Text("This deletes every backed-up survey, the key and shared links from the cloud, then your account. Surveys on this phone stay. It cannot be undone.", style = MaterialTheme.typography.bodySmall)
    if (state.usesPassword) PasswordField(password, { password = it }, "Account password to confirm")
    else Hint("You signed in with Google: you will be asked to confirm with your Google account.")
    Row(horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
        Button(onClick = { a.deleteEverything(password) }, enabled = !state.busy && (password.isNotEmpty() || !state.usesPassword), colors = ButtonDefaults.buttonColors(containerColor = Danger)) { Text("Delete everything") }
        OutlinedButton(onClick = onCancel) { Text("Cancel") }
    }
}

@Composable
private fun PasswordField(value: String, onChange: (String) -> Unit, label: String, visible: Boolean = false) {
    OutlinedTextField(
        value, onChange, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Password)
    )
}
