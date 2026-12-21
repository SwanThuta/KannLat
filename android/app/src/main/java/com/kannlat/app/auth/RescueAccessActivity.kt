package com.kannlat.app.auth

import android.os.Bundle
import android.util.Patterns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

private enum class AccessPage { LOGIN, REGISTER, ENROLL, ORGANIZATION, ORG_PENDING, PENDING, APPROVED, MEMBERS, DENIED, PLATFORM }

/** Staff entry and membership requests. Rescue operations are added in a later phase. */
class RescueAccessActivity : ComponentActivity() {
    private lateinit var auth: KannLatAuthService
    private var page by mutableStateOf(AccessPage.LOGIN)
    private var busy by mutableStateOf(false)
    private var message by mutableStateOf<String?>(null)
    private var organizations by mutableStateOf<List<Organization>>(emptyList())
    private var approvedOrganization by mutableStateOf("")
    private var managedOrganization by mutableStateOf("")
    private var canManageMembers by mutableStateOf(false)
    private var pendingMembers by mutableStateOf<List<PendingMember>>(emptyList())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        auth = KannLatAuthService(this)
        if (auth.staffUser != null) refreshAccess()
        setContent {
            var reviewDecision by remember { mutableStateOf<Pair<PendingMember, Boolean>?>(null) }
            MaterialTheme {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text("ကယ်ဆယ်ရေးအဖွဲ့", style = MaterialTheme.typography.headlineMedium)
                    Text("Rescue team", style = MaterialTheme.typography.titleMedium)
                    message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    if (busy) CircularProgressIndicator()
                    when (page) {
                        AccessPage.LOGIN, AccessPage.REGISTER -> CredentialsForm(
                            register = page == AccessPage.REGISTER,
                            enabled = !busy,
                            submit = { email, password -> authenticate(email, password, page == AccessPage.REGISTER) },
                            switch = {
                                message = null
                                page = if (page == AccessPage.LOGIN) AccessPage.REGISTER else AccessPage.LOGIN
                            }
                        )
                        AccessPage.ENROLL -> {
                            EnrollmentForm(organizations, !busy) { name, orgId ->
                                submitMembership(name, orgId)
                            }
                            TextButton(onClick = { refreshAccess() }, enabled = !busy) { Text("ပြန်စစ်ရန် / Refresh") }
                            TextButton(onClick = { message = null; page = AccessPage.ORGANIZATION }, enabled = !busy) {
                                Text("အဖွဲ့အစည်းအသစ် မှတ်ပုံတင်ရန် / Request a new organization")
                            }
                        }
                        AccessPage.ORGANIZATION -> {
                            OrganizationForm(!busy) { name, organization -> submitOrganization(name, organization) }
                            TextButton(onClick = { page = AccessPage.ENROLL; message = null }, enabled = !busy) {
                                Text("Back to membership")
                            }
                        }
                        AccessPage.ORG_PENDING -> {
                            Text("အဖွဲ့အစည်း အတည်ပြုချက် စောင့်ဆိုင်းနေပါသည်။")
                            Text("Your organization request is awaiting platform review.")
                            TextButton(onClick = { refreshAccess() }, enabled = !busy) { Text("Refresh") }
                        }
                        AccessPage.PENDING -> {
                            Text("အတည်ပြုချက် စောင့်ဆိုင်းနေပါသည်။")
                            Text("Your membership is awaiting approval.")
                            TextButton(onClick = { refreshAccess() }, enabled = !busy) { Text("ပြန်စစ်ရန် / Refresh") }
                        }
                        AccessPage.APPROVED -> {
                            Text("အတည်ပြုပြီးပါပြီ။ / Membership approved")
                            Text(approvedOrganization)
                            if (canManageMembers) {
                                Button(onClick = { showMembers() }, enabled = !busy) { Text("အဖွဲ့ဝင်များ စိစစ်ရန် / Review members") }
                            }
                            Text("Rescue operations will be available in a later update.")
                        }
                        AccessPage.MEMBERS -> {
                            Text("အဖွဲ့ဝင်လျှောက်လွှာများ / Pending members")
                            if (pendingMembers.isEmpty()) Text("No pending members.")
                            pendingMembers.forEach { member ->
                                Text("${member.name} · ${member.email}")
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(onClick = { reviewDecision = member to true }, enabled = !busy) { Text("Approve") }
                                    TextButton(onClick = { reviewDecision = member to false }, enabled = !busy) { Text("Reject") }
                                }
                            }
                            TextButton(onClick = { refreshAccess() }, enabled = !busy) { Text("Back") }
                        }
                        AccessPage.DENIED -> {
                            Text("အကောင့်အသုံးပြုခွင့် မရှိပါ။ / Access unavailable")
                            TextButton(onClick = { refreshAccess() }, enabled = !busy) { Text("Refresh") }
                        }
                        AccessPage.PLATFORM -> Text("Platform administrators use the web portal.")
                    }
                    if (auth.staffUser != null) {
                        TextButton(onClick = {
                            auth.signOutStaff()
                            message = null
                            page = AccessPage.LOGIN
                        }, enabled = !busy) { Text("ထွက်ရန် / Sign out") }
                    }
                    TextButton(onClick = { finish() }) { Text("ပြန်သွားရန် / Back") }
                }
                reviewDecision?.let { (member, approve) ->
                    AlertDialog(
                        onDismissRequest = { reviewDecision = null },
                        title = { Text(if (approve) "Approve membership?" else "Reject membership?") },
                        text = { Text("${member.name} · ${member.email}") },
                        confirmButton = {
                            TextButton(onClick = { reviewDecision = null; reviewMember(member.uid, approve) }) {
                                Text(if (approve) "Approve" else "Reject")
                            }
                        },
                        dismissButton = { TextButton(onClick = { reviewDecision = null }) { Text("Cancel") } }
                    )
                }
            }
        }
    }

    private fun authenticate(email: String, password: String, register: Boolean) {
        busy = true
        message = null
        val task = if (register) auth.registerStaff(email, password) else auth.signInStaff(email, password)
        task.addOnCompleteListener(this) { result ->
            busy = false
            if (result.isSuccessful) refreshAccess()
            else message = if (register) "Account creation failed. Check your email, password or connection."
                else "Sign-in failed. Check your credentials or connection."
        }
    }

    private fun refreshAccess() {
        val user = auth.staffUser ?: run {
            page = AccessPage.LOGIN
            return
        }
        busy = true
        message = null
        auth.roles.loadAccess(user.uid).addOnCompleteListener(this) { result ->
            busy = false
            if (!result.isSuccessful) {
                page = AccessPage.DENIED
                message = "Could not verify access. Check your connection and refresh."
                return@addOnCompleteListener
            }
            when (val access = result.result) {
                StaffAccess.NoMembership -> loadOrganizations()
                StaffAccess.Pending -> page = AccessPage.PENDING
                StaffAccess.OrganizationPending -> page = AccessPage.ORG_PENDING
                StaffAccess.Denied -> page = AccessPage.DENIED
                StaffAccess.PlatformAdmin -> page = AccessPage.PLATFORM
                is StaffAccess.Approved -> {
                    approvedOrganization = access.organization.name
                    managedOrganization = access.organization.id
                    canManageMembers = access.member.role == MemberRole.ORGANIZATION_ADMIN
                    page = AccessPage.APPROVED
                }
            }
        }
    }

    private fun loadOrganizations() {
        busy = true
        page = AccessPage.ENROLL
        auth.roles.listOrganizations().addOnCompleteListener(this) { result ->
            busy = false
            if (result.isSuccessful) organizations = result.result
            else message = "Could not load organizations. Check your connection and refresh."
        }
    }

    private fun submitMembership(name: String, orgId: String) {
        val user = auth.staffUser ?: return
        val email = user.email ?: return
        busy = true
        message = null
        auth.roles.requestMembership(user.uid, email, name, orgId).addOnCompleteListener(this) { result ->
            busy = false
            if (result.isSuccessful) page = AccessPage.PENDING
            else {
                message = "Membership request failed. Refresh to check its status."
            }
        }
    }

    private fun submitOrganization(name: String, organization: String) {
        val user = auth.staffUser ?: return
        val email = user.email ?: return
        busy = true
        message = null
        auth.roles.requestOrganization(user.uid, email, name, organization).addOnCompleteListener(this) { result ->
            busy = false
            if (result.isSuccessful) page = AccessPage.ORG_PENDING
            else message = "Organization request failed. Return and refresh to check its status."
        }
    }

    private fun showMembers() {
        busy = true
        message = null
        page = AccessPage.MEMBERS
        auth.roles.pendingMembers(managedOrganization).addOnCompleteListener(this) { result ->
            busy = false
            if (result.isSuccessful) pendingMembers = result.result
            else message = "Could not load membership requests."
        }
    }

    private fun reviewMember(uid: String, approve: Boolean) {
        val actor = auth.staffUser ?: return
        busy = true
        auth.roles.reviewMember(actor.uid, managedOrganization, uid, approve).addOnCompleteListener(this) { result ->
            busy = false
            if (result.isSuccessful) showMembers()
            else message = "Review failed. Refresh the membership list and try again."
        }
    }
}

@Composable
private fun OrganizationForm(enabled: Boolean, submit: (String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var organization by remember { mutableStateOf("") }
    Text("အဖွဲ့အစည်း လျှောက်ထားရန် / Request organization", style = MaterialTheme.typography.titleLarge)
    OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("အမည် / Contact name") },
        singleLine = true, enabled = enabled)
    OutlinedTextField(organization, { organization = it }, Modifier.fillMaxWidth(),
        label = { Text("အဖွဲ့အစည်းအမည် / Organization name") }, singleLine = true, enabled = enabled)
    Button(onClick = { submit(name.trim(), organization.trim()) }, enabled = enabled &&
        name.trim().length in 2..100 && organization.trim().length in 2..120,
        modifier = Modifier.fillMaxWidth()) { Text("Submit for review") }
}

@Composable
private fun CredentialsForm(
    register: Boolean,
    enabled: Boolean,
    submit: (String, String) -> Unit,
    switch: () -> Unit
) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    Text(if (register) "အကောင့်ဖွင့်ရန် / Create staff account" else "အကောင့်ဝင်ရန် / Staff sign-in",
        style = MaterialTheme.typography.titleLarge)
    OutlinedTextField(email, { email = it }, Modifier.fillMaxWidth(), label = { Text("Email") },
        singleLine = true, enabled = enabled, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
    OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text("စကားဝှက် / Password") },
        singleLine = true, enabled = enabled, visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
    Button(onClick = { submit(email.trim(), password) }, enabled = enabled &&
        Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches() && password.length >= 6,
        modifier = Modifier.fillMaxWidth()) {
        Text(if (register) "Create account" else "Sign in")
    }
    TextButton(onClick = switch, enabled = enabled) {
        Text(if (register) "Already registered? Sign in" else "New rescue member? Register")
    }
}

@Composable
private fun EnrollmentForm(
    organizations: List<Organization>,
    enabled: Boolean,
    submit: (String, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<String?>(null) }
    Text("အဖွဲ့ဝင်လျှောက်ထားရန် / Request membership", style = MaterialTheme.typography.titleLarge)
    OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("အမည် / Name") },
        singleLine = true, enabled = enabled)
    Text("အဖွဲ့အစည်း ရွေးပါ / Select an organization")
    if (organizations.isEmpty()) Text("No verified organizations are available yet.")
    organizations.forEach { org ->
        Row {
            RadioButton(selected == org.id, onClick = { selected = org.id }, enabled = enabled)
            TextButton(onClick = { selected = org.id }, enabled = enabled) { Text(org.name) }
        }
    }
    Button(onClick = { selected?.let { submit(name.trim(), it) } },
        enabled = enabled && name.trim().length in 2..100 && selected != null,
        modifier = Modifier.fillMaxWidth()) { Text("Submit request") }
}
