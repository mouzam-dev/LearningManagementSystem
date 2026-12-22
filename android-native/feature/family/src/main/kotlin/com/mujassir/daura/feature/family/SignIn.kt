package com.mujassir.daura.feature.family

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.mujassir.daura.core.data.BuildConfig
import com.mujassir.daura.core.data.family.FamilyError
import com.mujassir.daura.core.data.people.FamilyRole
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraCard
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.SettingsGroup
import java.util.UUID

/** Google's token for the person, from the phone's own sheet; null if they closed it. */
private suspend fun googleToken(activity: Context): String? = try {
    val request = GetCredentialRequest.Builder().addCredentialOption(GetSignInWithGoogleOption.Builder(BuildConfig.GOOGLE_WEB_CLIENT_ID).build()).build()
    val credential = CredentialManager.create(activity).getCredential(activity, request).credential
    if (credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) GoogleIdTokenCredential.createFrom(credential.data).idToken
    else throw noGoogle()
} catch (_: GetCredentialCancellationException) {
    null
} catch (_: GetCredentialException) {
    throw noGoogle()
} catch (_: GoogleIdTokenParsingException) {
    throw noGoogle()
}
private fun noGoogle() = FamilyError.Server(0, "invalid_token", "Google did not sign you in. Try again.")

/** Signing in, and then the parent's consent. It closes by itself once both are done. */
@Composable
internal fun SignInScreen(child: UUID?, onBack: () -> Unit, onJoin: () -> Unit, model: FamilyViewModel = hiltViewModel(), onDone: () -> Unit) {
    val who by model.who.collectAsStateWithLifecycle()
    val state by model.state.collectAsStateWithLifecycle()
    // Only once the work is over: closing ends it.
    LaunchedEffect(state.managesChildren, model.busy) { if (state.managesChildren && model.busy == null) onDone() }
    LaunchedEffect(state.role) { if (state.role == FamilyRole.None) model.family.loadOptions() }

    DauraScreen(if (state.needsConsent) "One More Step" else "Sign In", onBack) { padding ->
        Form(padding) {
            if (state.needsConsent) Consent(model, onJoin)
            else {
                DauraCard {
                    val name = who.all.firstOrNull { it.id == child }?.firstName
                    Text(if (name != null) "To send lessons to $name’s own device, sign in first" else "Plan here, practise on another device",
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Daura.colors.ink)
                    Note("Plan a lesson here and it appears on your child’s device. When they finish, you see their score and what they missed. Another parent can plan too.", Modifier.padding(top = 8.dp))
                }
                Ways(model)
            }
        }
    }
}

@Composable
private fun Ways(model: FamilyViewModel) {
    val options by model.options.collectAsStateWithLifecycle()
    val activity = LocalContext.current
    val idle = model.busy == null
    val google = options.google && model.google
    var email by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    var sent by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(model.done) { if (model.done == "send") sent = true }

    if (google) {
        OutlinedButton({ model.run("google") { googleToken(activity)?.let { model.family.signInWithGoogle(it) } } }, Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 52.dp), idle) {
            Text(if (model.busy == "google") "Signing in…" else "Sign in with Google", style = MaterialTheme.typography.titleMedium)
        }
    }
    if (options.email) SettingsGroup(if (google) "Or with your email" else "With your email", if (sent) "We sent a code to ${email.trim()}. It works for 10 minutes." else null) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(email, { email = it }, Modifier.fillMaxWidth().semantics { contentType = ContentType.EmailAddress }, enabled = idle && !sent, label = { Text("Email") }, singleLine = true,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Email))
            if (sent) {
                OutlinedTextField(code, { text -> code = text.filter { it.isDigit() }.take(6) }, Modifier.fillMaxWidth().semantics { contentType = ContentType.SmsOtpCode }, enabled = idle,
                    label = { Text("6-digit code") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                Button({ model.run("email") { model.family.signInWithEmail(email, code) } }, Modifier.fillMaxWidth(), idle && code.length == 6) { Text(if (model.busy == "email") "Signing in…" else "Sign In") }
                TextButton({ sent = false; code = ""; model.problem = null; model.done = null }, enabled = idle) { Text("Use another email") }
            } else Button({ model.run("send") { model.family.sendCode(email) } }, Modifier.fillMaxWidth(), idle && '@' in email.trim().drop(1)) { Text(if (model.busy == "send") "Sending…" else "Email Me a Code") }
        }
    }
    Problem(model.problem)
    if (!google && !options.email) {
        Note("Signing in is not available right now. Check the internet and try again.", Modifier.padding(16.dp))
        TextButton({ model.run("options") { model.family.loadOptions() } }, enabled = idle) { Text("Try Again") }
    }
    Note("Children do not sign in. Sign in here, add your children, then connect each child’s device with a code.", Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
}

/** What a parent agrees to before anything about a child is kept on the service. */
@Composable
private fun Consent(model: FamilyViewModel, onJoin: () -> Unit) {
    var agreed by rememberSaveable { mutableStateOf(false) }
    val idle = model.busy == null
    DauraCard {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Before your children’s results are shared", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Daura.colors.ink)
            Point(Icons.Outlined.Badge, "What is kept", "Each child’s name and age as you entered them, the lessons you plan, and their results: when they practised, for how long, their score, and which letters, words or ayat they missed.")
            Point(Icons.Outlined.MicOff, "What is not", "Voice recordings and camera clips stay on the child’s device unless you turn them on later. No location, no contacts, no advertising, no tracking.")
            Point(Icons.Outlined.Shield, "Who sees it", "You, another parent you invite, and each child’s own device. Nobody else.")
            Point(Icons.Outlined.Delete, "Deleting", "You can delete your family’s data, or your account, here at any time. It is removed from our servers; backups are gone within 30 days.")
        }
    }
    SettingsGroup(footer = "See the privacy policy in Settings for the details.") {
        SwitchLine("I am the parent or guardian of these children and agree to their results being kept as described", agreed, { agreed = it }, enabled = idle)
        Button(model::agree, Modifier.fillMaxWidth().padding(16.dp).heightIn(min = 48.dp), agreed && idle) { Text(if (model.busy == "agree") "One moment…" else "Agree and Continue") }
    }
    Problem(model.problem)
    // Before agreeing: a parent with a family of their own begun cannot join another as simply.
    SettingsGroup(footer = "The other parent’s family is used, with what they agreed to.") { ActionLine("I Have a Code From Another Parent", onJoin, enabled = idle) }
    SettingsGroup { ActionLine("Sign Out", model::signOut, Daura.colors.red, idle) }
}

@Composable
private fun Point(icon: ImageVector, title: String, text: String) = Row(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(12.dp)) {
    Icon(icon, null, tint = Daura.colors.green)
    Column {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Daura.colors.ink)
        Note(text)
    }
}
