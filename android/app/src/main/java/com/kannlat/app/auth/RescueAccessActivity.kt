package com.kannlat.app.auth

import android.os.Bundle
import android.content.Context
import android.content.res.Configuration
import android.util.Patterns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.rescuelink.demo.KannLatHeader
import com.rescuelink.demo.Navy
import com.rescuelink.demo.R
import com.rescuelink.demo.kannLatColorScheme
import java.util.Locale

private enum class AccessPage { LOGIN, REGISTER, ENROLL, ORGANIZATION, ORG_PENDING, PENDING, APPROVED, QUEUE, MEMBERS, DENIED, PLATFORM }

/** Staff entry, membership requests and rescue operations. */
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
    private var approvedMember: RescueMember? = null
    private var requests by mutableStateOf<List<RescueRequest>>(emptyList())
    private var showAssigned by mutableStateOf(false)
    private var acceptDecision by mutableStateOf<RescueRequest?>(null)
    private var advanceDecision by mutableStateOf<RescueRequest?>(null)
    private var flagDecision by mutableStateOf<RescueRequest?>(null)
    private var flagReason by mutableStateOf("")
    private var responseFilter by mutableStateOf<String?>(null)

    override fun attachBaseContext(newBase: Context) {
        val language = newBase.getSharedPreferences("public_ui", MODE_PRIVATE).getString("language", "my") ?: "my"
        val config = Configuration(newBase.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) }
        super.attachBaseContext(newBase.createConfigurationContext(config))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        auth = KannLatAuthService(this)
        if (auth.staffUser != null) refreshAccess()
        val dark = getSharedPreferences("public_ui", MODE_PRIVATE).getBoolean("dark", false)
        setContent {
            var reviewDecision by remember { mutableStateOf<Pair<PendingMember, Boolean>?>(null) }
            MaterialTheme(colorScheme = kannLatColorScheme(dark)) {
                CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                val approvedScreen = page in listOf(AccessPage.APPROVED, AccessPage.QUEUE, AccessPage.MEMBERS)
                Column(Modifier.fillMaxSize().background(Navy).safeDrawingPadding()) {
                KannLatHeader(
                    onBack = if (approvedScreen) null else ({ finish() }),
                    modeLabel = stringResource(R.string.rescue_mode)
                )
                Column(
                    Modifier.fillMaxWidth().weight(1f).background(MaterialTheme.colorScheme.background)
                        .verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    message?.let { Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                        Text(it, Modifier.padding(14.dp), color = MaterialTheme.colorScheme.onSecondaryContainer)
                    } }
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
                            Text(stringResource(R.string.rescue_dashboard), style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold)
                            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(approvedOrganization, style = MaterialTheme.typography.titleLarge)
                                    Text(stringResource(R.string.rescue_approved), color = MaterialTheme.colorScheme.secondary)
                                }
                            }
                            if (canManageMembers) {
                                OutlinedButton(onClick = { showMembers() }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                                    Text(stringResource(R.string.rescue_members))
                                }
                            }
                            Button(onClick = { loadRequests(false) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.rescue_available))
                            }
                        }
                        AccessPage.QUEUE -> {
                            Text(stringResource(if (showAssigned) R.string.rescue_assignments else R.string.rescue_available),
                                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                            Text(approvedOrganization, style = MaterialTheme.typography.bodyMedium)
                            if (showAssigned) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(null to R.string.rescue_active, "RESOLVED" to R.string.resolved).forEach { (status, label) ->
                                        FilterChip(selected = responseFilter == status,
                                            onClick = { responseFilter = status },
                                            label = { Text(stringResource(label)) })
                                    }
                                }
                            }
                            OutlinedButton(onClick = { loadRequests(showAssigned) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.refresh))
                            }
                            val visible = if (!showAssigned) requests else requests.filter {
                                if (responseFilter == "RESOLVED") it.status == "RESOLVED" else it.status != "RESOLVED"
                            }
                            if (!busy && visible.isEmpty()) Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                                Text(stringResource(R.string.history_empty), Modifier.padding(16.dp))
                            }
                            visible.forEach { request ->
                                val ownAssignment = request.assignedMemberUid == approvedMember?.uid
                                RescueRequestCard(request, !busy && !showAssigned,
                                    !busy && showAssigned && ownAssignment,
                                    canFlag = !busy && request.status != "CANCELLED" &&
                                        request.reviewStatus in listOf("UNFLAGGED", "UNDER_REVIEW"),
                                    accept = { acceptDecision = request }, advance = { advanceDecision = request },
                                    flag = { flagReason = ""; flagDecision = request })
                            }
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
                            requests = emptyList()
                            approvedMember = null
                            message = null
                            page = AccessPage.LOGIN
                        }, enabled = !busy) { Text("ထွက်ရန် / Sign out") }
                    }
                    TextButton(onClick = { finish() }) { Text("ပြန်သွားရန် / Back") }
                }
                if (approvedScreen) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        NavigationBarItem(selected = page == AccessPage.APPROVED || page == AccessPage.MEMBERS,
                            onClick = { requests = emptyList(); refreshAccess() }, enabled = !busy,
                            icon = { Icon(Icons.Default.Home, null) }, label = { Text(stringResource(R.string.home)) })
                        NavigationBarItem(selected = page == AccessPage.QUEUE && !showAssigned,
                            onClick = { loadRequests(false) }, enabled = !busy,
                            icon = { Icon(Icons.Default.List, null) }, label = { Text(stringResource(R.string.rescue_queue_tab)) })
                        NavigationBarItem(selected = page == AccessPage.QUEUE && showAssigned,
                            onClick = { loadRequests(true) }, enabled = !busy,
                            icon = { Icon(Icons.Default.CheckCircle, null) }, label = { Text(stringResource(R.string.rescue_assigned_tab)) })
                    }
                }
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
                acceptDecision?.takeIf { selected -> requests.any { it.id == selected.id } }?.let { request ->
                    AlertDialog(
                        onDismissRequest = { acceptDecision = null },
                        title = { Text(stringResource(R.string.rescue_accept_confirm)) },
                        text = { Text(request.description) },
                        confirmButton = { TextButton(onClick = {
                            acceptDecision = null
                            acceptRequest(request)
                        }, enabled = !busy && page == AccessPage.QUEUE && requests.any { it.id == request.id }) {
                            Text(stringResource(R.string.rescue_accept))
                        } },
                        dismissButton = { TextButton(onClick = { acceptDecision = null }) { Text(stringResource(R.string.cancel)) } }
                    )
                }
                advanceDecision?.takeIf { selected -> requests.any { it.id == selected.id && it.status == selected.status } }?.let { request ->
                    val next = nextResponseStatus(request.status)
                    if (next != null) AlertDialog(
                        onDismissRequest = { advanceDecision = null },
                        title = { Text(stringResource(if (next == "RESPONDING") R.string.rescue_start_confirm else R.string.rescue_resolve_confirm)) },
                        text = { Text(request.description) },
                        confirmButton = {
                            TextButton(onClick = { advanceDecision = null; advanceRequest(request) }, enabled = !busy) {
                                Text(stringResource(if (next == "RESPONDING") R.string.rescue_start else R.string.rescue_resolve))
                            }
                        },
                        dismissButton = { TextButton(onClick = { advanceDecision = null }) { Text(stringResource(R.string.cancel)) } }
                    )
                }
                flagDecision?.takeIf { selected -> requests.any { it.id == selected.id } }?.let { request ->
                    AlertDialog(
                        onDismissRequest = { flagDecision = null; flagReason = "" },
                        title = { Text(stringResource(R.string.rescue_flag_title)) },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(stringResource(R.string.rescue_flag_explanation))
                                OutlinedTextField(flagReason, { if (it.length <= 500) flagReason = it },
                                    Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.rescue_flag_reason)) },
                                    minLines = 3)
                                Text("${flagReason.length}/500", style = MaterialTheme.typography.bodySmall)
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                val reason = flagReason.trim()
                                flagDecision = null
                                flagReason = ""
                                flagRequest(request, reason)
                            }, enabled = !busy && flagReason.trim().length in 3..500) {
                                Text(stringResource(R.string.rescue_flag_submit))
                            }
                        },
                        dismissButton = { TextButton(onClick = { flagDecision = null; flagReason = "" }) {
                            Text(stringResource(R.string.cancel))
                        } }
                    )
                }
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
                    approvedMember = access.member
                    approvedOrganization = access.organization.name
                    managedOrganization = access.organization.id
                    canManageMembers = access.member.role == MemberRole.ORGANIZATION_ADMIN
                    page = AccessPage.APPROVED
                }
            }
        }
    }

    private fun loadRequests(assigned: Boolean, notice: String? = null) {
        val member = approvedMember ?: return
        if (auth.staffUser?.uid != member.uid) return
        requests = emptyList()
        showAssigned = assigned
        page = AccessPage.QUEUE
        busy = true
        message = notice
        val task = if (assigned) auth.rescueRequests.assigned(member.organizationId)
            else auth.rescueRequests.pending()
        task.addOnCompleteListener(this) { result ->
            busy = false
            if (result.isSuccessful) requests = result.result
            else message = getString(R.string.rescue_load_error)
        }
    }

    private fun acceptRequest(request: RescueRequest) {
        val member = approvedMember ?: return
        if (busy || auth.staffUser?.uid != member.uid) return
        busy = true
        requests = emptyList()
        auth.rescueRequests.accept(request.id, member).addOnCompleteListener(this) { result ->
            val accepted = result.isSuccessful && result.result
            if (accepted) {
                responseFilter = null
                loadRequests(true)
            }
            else loadRequests(false, getString(R.string.rescue_accept_error))
        }
    }

    private fun advanceRequest(request: RescueRequest) {
        val member = approvedMember ?: return
        if (busy || auth.staffUser?.uid != member.uid || request.assignedMemberUid != member.uid) return
        busy = true
        requests = emptyList()
        auth.rescueRequests.advance(request, member).addOnCompleteListener(this) { result ->
            val success = result.isSuccessful && result.result
            if (success) responseFilter = if (nextResponseStatus(request.status) == "RESOLVED") "RESOLVED" else null
            loadRequests(true, getString(if (success) R.string.rescue_status_updated else R.string.rescue_status_error))
        }
    }

    private fun flagRequest(request: RescueRequest, reason: String) {
        val member = approvedMember ?: return
        if (busy || auth.staffUser?.uid != member.uid || reason.length !in 3..500) return
        busy = true
        requests = emptyList()
        auth.rescueRequests.flag(request.id, member, reason).addOnCompleteListener(this) { result ->
            val success = result.isSuccessful && result.result
            loadRequests(showAssigned, getString(if (success) R.string.rescue_flag_sent else R.string.rescue_flag_error))
        }
    }

    override fun onStop() {
        requests = emptyList()
        acceptDecision = null
        advanceDecision = null
        flagDecision = null
        flagReason = ""
        super.onStop()
    }

    override fun onStart() {
        super.onStart()
        if (page == AccessPage.QUEUE) loadRequests(showAssigned)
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
private fun RescueRequestCard(request: RescueRequest, canAccept: Boolean, canAdvance: Boolean,
                              canFlag: Boolean, accept: () -> Unit, advance: () -> Unit, flag: () -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val type = when (request.emergencyType) {
                "flood" -> R.string.flood
                "fire" -> R.string.fire
                "earthquake" -> R.string.earthquake
                "landslide" -> R.string.landslide
                "storm" -> R.string.storm
                "other" -> R.string.other
                else -> R.string.unknown
            }
            val status = when (request.status) {
                "PENDING" -> R.string.pending
                "ACCEPTED" -> R.string.accepted
                "RESPONDING" -> R.string.responding
                "RESOLVED" -> R.string.resolved
                "CANCELLED" -> R.string.cancelled
                else -> R.string.unknown
            }
            Text(stringResource(type), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(stringResource(status), color = MaterialTheme.colorScheme.secondary,
                style = MaterialTheme.typography.labelLarge)
            if (request.reviewStatus == "UNDER_REVIEW") {
                Text(stringResource(R.string.rescue_under_review), color = MaterialTheme.colorScheme.secondary,
                    style = MaterialTheme.typography.labelLarge)
            }
            Text(request.description)
            Text(stringResource(R.string.rescue_people, request.people?.toString() ?: stringResource(R.string.unknown)))
            val labels = mapOf("children" to R.string.group_children, "adults" to R.string.group_adults,
                "elderly" to R.string.group_elderly, "men" to R.string.group_men, "women" to R.string.group_women)
            labels.forEach { (key, label) -> request.groups[key]?.let { Text("${stringResource(label)} · $it") } }
            val address = listOf("region", "township", "ward", "street")
                .mapNotNull { request.locationAddress[it]?.takeIf(String::isNotBlank) }
                .joinToString(", ")
            if (address.isNotBlank()) Text(stringResource(R.string.rescue_address, address),
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            request.location?.let { Text(stringResource(R.string.rescue_location, it)) }
            request.gps?.let {
                Text("GPS: ${it["latitude"]}, ${it["longitude"]} (±${it["accuracyMeters"]} m)")
            }
            request.transcript?.takeIf { it != request.description }?.let {
                Text(stringResource(R.string.original), style = MaterialTheme.typography.labelLarge)
                Text(it)
            }
            if (request.createdAt > 0) Text(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(request.createdAt)),
                style = MaterialTheme.typography.bodySmall)
            if (canAccept) Button(onClick = accept, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.rescue_accept))
            }
            val next = nextResponseStatus(request.status)
            if (canAdvance && next != null) Button(onClick = advance, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(if (next == "RESPONDING") R.string.rescue_start else R.string.rescue_resolve))
            }
            if (canFlag) OutlinedButton(onClick = flag, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.rescue_flag_title))
            }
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
