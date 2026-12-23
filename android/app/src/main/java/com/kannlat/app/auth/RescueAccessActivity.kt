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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.rescuelink.demo.KannLatHeader
import com.rescuelink.demo.KannLatCard
import com.rescuelink.demo.KannLatMetric
import com.rescuelink.demo.KannLatSectionTitle
import com.rescuelink.demo.KannLatStatus
import com.rescuelink.demo.emergencyTypeLabel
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
    private var requestsLoaded by mutableStateOf(false)
    private var showAssigned by mutableStateOf(false)
    private var acceptDecision by mutableStateOf<RescueRequest?>(null)
    private var advanceDecision by mutableStateOf<RescueRequest?>(null)
    private var flagDecision by mutableStateOf<RescueRequest?>(null)
    private var flagReason by mutableStateOf("")
    private var responseFilter by mutableStateOf<String?>(null)
    private var typeFilter by mutableStateOf<String?>(null)
    private var onlyMine by mutableStateOf(false)
    private var summary by mutableStateOf<RescueSummary?>(null)
    private var summaryLoading by mutableStateOf(false)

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
                val pageScroll = remember(page, showAssigned) { ScrollState(0) }
                Column(
                    Modifier.fillMaxWidth().weight(1f).background(MaterialTheme.colorScheme.background)
                        .verticalScroll(pageScroll).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    message?.let { Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                        Text(it, Modifier.padding(14.dp), color = MaterialTheme.colorScheme.onSecondaryContainer)
                    } }
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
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
                            TextButton(onClick = { refreshAccess() }, enabled = !busy) { Text(stringResource(R.string.refresh)) }
                            TextButton(onClick = { message = null; page = AccessPage.ORGANIZATION }, enabled = !busy) {
                                Text(stringResource(R.string.rescue_new_org))
                            }
                        }
                        AccessPage.ORGANIZATION -> {
                            OrganizationForm(!busy) { name, organization -> submitOrganization(name, organization) }
                            TextButton(onClick = { page = AccessPage.ENROLL; message = null }, enabled = !busy) {
                                Text(stringResource(R.string.rescue_back_membership))
                            }
                        }
                        AccessPage.ORG_PENDING -> {
                            KannLatCard {
                                KannLatStatus(stringResource(R.string.pending))
                                Text(stringResource(R.string.rescue_org_pending), style = MaterialTheme.typography.titleMedium)
                                OutlinedButton(onClick = { refreshAccess() }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                                    Text(stringResource(R.string.refresh))
                                }
                            }
                        }
                        AccessPage.PENDING -> {
                            KannLatCard {
                                KannLatStatus(stringResource(R.string.pending))
                                Text(stringResource(R.string.rescue_membership_pending), style = MaterialTheme.typography.titleMedium)
                                OutlinedButton(onClick = { refreshAccess() }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                                    Text(stringResource(R.string.refresh))
                                }
                            }
                        }
                        AccessPage.APPROVED -> {
                            KannLatSectionTitle(stringResource(R.string.rescue_dashboard))
                            KannLatCard {
                                    Text(approvedOrganization, style = MaterialTheme.typography.titleLarge)
                                    Text(stringResource(if (canManageMembers) R.string.rescue_admin_role else R.string.rescue_member_role))
                                    KannLatStatus(stringResource(R.string.rescue_approved))
                            }
                            if (summaryLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
                            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                KannLatMetric(stringResource(R.string.rescue_dashboard_pending),
                                    summary?.pending?.toString() ?: "—", Modifier.weight(1f).fillMaxHeight())
                                KannLatMetric(stringResource(R.string.rescue_dashboard_active),
                                    summary?.active?.toString() ?: "—", Modifier.weight(1f).fillMaxHeight())
                            }
                            KannLatMetric(stringResource(R.string.rescue_dashboard_resolved),
                                summary?.resolved?.toString() ?: "—", Modifier.fillMaxWidth())
                            TextButton(onClick = { loadSummary() }, enabled = !busy && !summaryLoading) {
                                Text(stringResource(R.string.refresh))
                            }
                            Button(onClick = { loadRequests(false) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.rescue_available))
                            }
                            OutlinedButton(onClick = { loadRequests(true) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.rescue_assignments))
                            }
                            if (canManageMembers) {
                                OutlinedButton(onClick = { showMembers() }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                                    Text(stringResource(R.string.rescue_members))
                                }
                            }
                        }
                        AccessPage.QUEUE -> {
                            KannLatSectionTitle(stringResource(if (showAssigned) R.string.rescue_assignments else R.string.rescue_available))
                            Text(approvedOrganization, style = MaterialTheme.typography.bodyMedium)
                            KannLatCard {
                            if (showAssigned) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(null to R.string.rescue_active, "RESOLVED" to R.string.resolved).forEach { (status, label) ->
                                        FilterChip(selected = responseFilter == status,
                                            onClick = { responseFilter = status },
                                            label = { Text(stringResource(label)) })
                                    }
                                }
                                FilterChip(selected = onlyMine, onClick = { onlyMine = !onlyMine },
                                    label = { Text(stringResource(R.string.rescue_my_assignments)) })
                            }
                            RescueTypeFilter(typeFilter) { typeFilter = it }
                            OutlinedButton(onClick = { loadRequests(showAssigned) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.refresh))
                            }
                            }
                            val visible = requests.filter { request ->
                                val matchesType = typeFilter == null || (if (typeFilter == "") request.emergencyType.isNullOrBlank()
                                    else request.emergencyType == typeFilter)
                                val matchesStatus = !showAssigned || (if (responseFilter == "RESOLVED")
                                    request.status == "RESOLVED" else request.status in listOf("ACCEPTED", "RESPONDING"))
                                matchesType && matchesStatus && (!showAssigned || !onlyMine || request.assignedMemberUid == approvedMember?.uid)
                            }
                            if (!busy && requestsLoaded) Text(stringResource(R.string.rescue_request_count, visible.size),
                                style = MaterialTheme.typography.labelLarge)
                            if (!busy && requestsLoaded && visible.isEmpty()) KannLatCard {
                                Text(stringResource(R.string.history_empty))
                            }
                            visible.forEach { request ->
                                key(request.id) {
                                val ownAssignment = request.assignedMemberUid == approvedMember?.uid
                                RescueRequestCard(request, !busy && !showAssigned,
                                    !busy && showAssigned && ownAssignment,
                                    canFlag = !busy && request.status != "CANCELLED" &&
                                        request.reviewStatus in listOf("UNFLAGGED", "UNDER_REVIEW"),
                                    ownAssignment = ownAssignment,
                                    accept = { acceptDecision = request }, advance = { advanceDecision = request },
                                    flag = { flagReason = ""; flagDecision = request })
                                }
                            }
                        }
                        AccessPage.MEMBERS -> {
                            KannLatSectionTitle(stringResource(R.string.rescue_pending_members))
                            Text(approvedOrganization, style = MaterialTheme.typography.bodyMedium)
                            OutlinedButton(onClick = { showMembers() }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.refresh))
                            }
                            if (!busy && pendingMembers.isEmpty() && message == null) KannLatCard {
                                Text(stringResource(R.string.rescue_no_pending_members))
                            }
                            pendingMembers.forEach { member ->
                                KannLatCard {
                                    Text(member.name, style = MaterialTheme.typography.titleMedium)
                                    Text(member.email, style = MaterialTheme.typography.bodyMedium)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(onClick = { reviewDecision = member to true }, enabled = !busy) { Text(stringResource(R.string.rescue_approve)) }
                                        OutlinedButton(onClick = { reviewDecision = member to false }, enabled = !busy) { Text(stringResource(R.string.rescue_reject)) }
                                    }
                                }
                            }
                            TextButton(onClick = { refreshAccess() }, enabled = !busy) { Text(stringResource(R.string.back)) }
                        }
                        AccessPage.DENIED -> {
                            KannLatCard {
                                KannLatStatus(stringResource(R.string.rescue_access_denied), attention = true)
                                OutlinedButton(onClick = { refreshAccess() }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                                    Text(stringResource(R.string.refresh))
                                }
                            }
                        }
                        AccessPage.PLATFORM -> Text(stringResource(R.string.rescue_platform_portal))
                    }
                    if (auth.staffUser != null) {
                        TextButton(onClick = {
                            auth.signOutStaff()
                            requests = emptyList()
                            summary = null
                            pendingMembers = emptyList()
                            approvedMember = null
                            message = null
                            page = AccessPage.LOGIN
                        }, enabled = !busy) { Text(stringResource(R.string.rescue_sign_out)) }
                    }
                    TextButton(onClick = { finish() }) { Text(stringResource(R.string.rescue_return_public)) }
                }
                if (approvedScreen) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        NavigationBarItem(selected = page == AccessPage.APPROVED || page == AccessPage.MEMBERS,
                            onClick = { requests = emptyList(); refreshAccess() }, enabled = !busy,
                            icon = { Icon(Icons.Default.Home, null) }, label = { Text(stringResource(R.string.home)) })
                        NavigationBarItem(selected = page == AccessPage.QUEUE && !showAssigned,
                            onClick = { loadRequests(false) }, enabled = !busy,
                            icon = { Icon(Icons.AutoMirrored.Filled.List, null) }, label = { Text(stringResource(R.string.rescue_queue_tab)) })
                        NavigationBarItem(selected = page == AccessPage.QUEUE && showAssigned,
                            onClick = { loadRequests(true) }, enabled = !busy,
                            icon = { Icon(Icons.Default.CheckCircle, null) }, label = { Text(stringResource(R.string.rescue_assigned_tab)) })
                    }
                }
                }
                reviewDecision?.let { (member, approve) ->
                    AlertDialog(
                        onDismissRequest = { reviewDecision = null },
                        title = { Text(stringResource(if (approve) R.string.rescue_approve_confirm else R.string.rescue_reject_confirm)) },
                        text = { Text("${member.name} · ${member.email}") },
                        confirmButton = {
                            TextButton(onClick = { reviewDecision = null; reviewMember(member.uid, approve) }) {
                                Text(stringResource(if (approve) R.string.rescue_approve else R.string.rescue_reject))
                            }
                        },
                        dismissButton = { TextButton(onClick = { reviewDecision = null }) { Text(stringResource(R.string.cancel)) } }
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
            else message = getString(if (register) R.string.rescue_register_error else R.string.rescue_login_error)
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
                message = getString(R.string.rescue_verify_error)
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
                    loadSummary()
                }
            }
        }
    }

    private fun loadSummary() {
        val member = approvedMember ?: return
        if (auth.staffUser?.uid != member.uid) return
        summary = null
        summaryLoading = true
        message = null
        auth.rescueRequests.summary(member.organizationId).addOnCompleteListener(this) { result ->
            if (page == AccessPage.APPROVED && auth.staffUser?.uid == member.uid) {
                summaryLoading = false
                if (result.isSuccessful) summary = result.result
                else message = getString(R.string.rescue_summary_error)
            }
        }
    }

    private fun loadRequests(assigned: Boolean, notice: String? = null) {
        val member = approvedMember ?: return
        if (auth.staffUser?.uid != member.uid) return
        requests = emptyList()
        requestsLoaded = false
        if (page != AccessPage.QUEUE || showAssigned != assigned) {
            typeFilter = null
            onlyMine = false
        }
        showAssigned = assigned
        page = AccessPage.QUEUE
        busy = true
        message = notice
        val task = if (assigned) auth.rescueRequests.assigned(member.organizationId)
            else auth.rescueRequests.pending()
        task.addOnCompleteListener(this) { result ->
            busy = false
            if (result.isSuccessful) {
                requests = result.result
                requestsLoaded = true
            }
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
        requestsLoaded = false
        summary = null
        summaryLoading = false
        pendingMembers = emptyList()
        acceptDecision = null
        advanceDecision = null
        flagDecision = null
        flagReason = ""
        super.onStop()
    }

    override fun onStart() {
        super.onStart()
        if (page == AccessPage.QUEUE) loadRequests(showAssigned)
        else if (page == AccessPage.APPROVED || page == AccessPage.MEMBERS) refreshAccess()
    }

    private fun loadOrganizations() {
        busy = true
        page = AccessPage.ENROLL
        auth.roles.listOrganizations().addOnCompleteListener(this) { result ->
            busy = false
            if (result.isSuccessful) organizations = result.result
            else message = getString(R.string.rescue_org_load_error)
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
                message = getString(R.string.rescue_membership_error)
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
            else message = getString(R.string.rescue_org_request_error)
        }
    }

    private fun showMembers() {
        busy = true
        message = null
        pendingMembers = emptyList()
        page = AccessPage.MEMBERS
        auth.roles.pendingMembers(managedOrganization).addOnCompleteListener(this) { result ->
            busy = false
            if (result.isSuccessful) pendingMembers = result.result
            else message = getString(R.string.rescue_members_load_error)
        }
    }

    private fun reviewMember(uid: String, approve: Boolean) {
        val actor = auth.staffUser ?: return
        busy = true
        auth.roles.reviewMember(actor.uid, managedOrganization, uid, approve).addOnCompleteListener(this) { result ->
            busy = false
            if (result.isSuccessful) showMembers()
            else message = getString(R.string.rescue_member_review_error)
        }
    }
}

@Composable
private fun RescueTypeFilter(selected: String?, onSelect: (String?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val types = listOf(null, "", "flood", "fire", "earthquake", "landslide", "storm", "other")
    Text(stringResource(R.string.rescue_filter_type), style = MaterialTheme.typography.labelLarge)
    Column {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(if (selected == null) R.string.filter_all else emergencyTypeLabel(selected)))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            types.forEach { type ->
                DropdownMenuItem(text = {
                    Text(stringResource(if (type == null) R.string.filter_all else emergencyTypeLabel(type)))
                }, onClick = { onSelect(type); expanded = false })
            }
        }
    }
}

@Composable
private fun RescueRequestCard(request: RescueRequest, canAccept: Boolean, canAdvance: Boolean,
                              canFlag: Boolean, ownAssignment: Boolean,
                              accept: () -> Unit, advance: () -> Unit, flag: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    KannLatCard {
            val status = when (request.status) {
                "PENDING" -> R.string.pending
                "ACCEPTED" -> R.string.accepted
                "RESPONDING" -> R.string.responding
                "RESOLVED" -> R.string.resolved
                "CANCELLED" -> R.string.cancelled
                else -> R.string.unknown
            }
            KannLatStatus(stringResource(status), attention = request.status == "PENDING")
            if (request.reviewStatus == "UNDER_REVIEW") {
                KannLatStatus(stringResource(R.string.rescue_under_review), attention = true)
            }
            Text(stringResource(emergencyTypeLabel(request.emergencyType)),
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (request.createdAt > 0) Text(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(request.createdAt)),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (request.assignedMemberUid != null) {
                Text(stringResource(if (ownAssignment) R.string.rescue_own_assignment else R.string.rescue_team_assignment),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
            }
            Text(request.description, maxLines = if (expanded) Int.MAX_VALUE else 3,
                overflow = if (expanded) TextOverflow.Clip else TextOverflow.Ellipsis)
            Text(stringResource(R.string.rescue_people, request.people?.toString() ?: stringResource(R.string.unknown)))
            val address = listOf("region", "township", "ward", "street")
                .mapNotNull { request.locationAddress[it]?.takeIf(String::isNotBlank) }
                .joinToString(", ")
            if (address.isNotBlank()) Text(stringResource(R.string.rescue_address, address),
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            request.location?.let { Text(stringResource(R.string.rescue_location, it), maxLines = if (expanded) Int.MAX_VALUE else 2,
                overflow = TextOverflow.Ellipsis) }
            if (expanded) {
            val labels = mapOf("children" to R.string.group_children, "adults" to R.string.group_adults,
                "elderly" to R.string.group_elderly, "men" to R.string.group_men, "women" to R.string.group_women)
            if (request.groups.isNotEmpty()) {
                Text(stringResource(R.string.people_groups), style = MaterialTheme.typography.titleMedium)
                labels.forEach { (key, label) -> request.groups[key]?.let { Text("${stringResource(label)} · $it") } }
            }
            request.gps?.let {
                Text("GPS: ${it["latitude"]}, ${it["longitude"]} (±${it["accuracyMeters"]} m)")
            }
            request.transcript?.takeIf { it != request.description }?.let {
                Text(stringResource(R.string.original), style = MaterialTheme.typography.labelLarge)
                Text(it)
            }
            }
            TextButton(onClick = { expanded = !expanded }) {
                Text(stringResource(if (expanded) R.string.rescue_hide_details else R.string.rescue_show_details))
            }
            if (canAccept) Button(onClick = accept, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.rescue_accept))
            }
            val next = nextResponseStatus(request.status)
            if (canAdvance && next != null) Button(onClick = advance, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(if (next == "RESPONDING") R.string.rescue_start else R.string.rescue_resolve))
            }
            if (canFlag && expanded) OutlinedButton(onClick = flag, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.rescue_flag_title))
            }
    }
}

@Composable
private fun OrganizationForm(enabled: Boolean, submit: (String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var organization by remember { mutableStateOf("") }
    Text(stringResource(R.string.rescue_request_org), style = MaterialTheme.typography.titleLarge)
    OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.rescue_contact_name)) },
        singleLine = true, enabled = enabled)
    OutlinedTextField(organization, { organization = it }, Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.rescue_org_name)) }, singleLine = true, enabled = enabled)
    Button(onClick = { submit(name.trim(), organization.trim()) }, enabled = enabled &&
        name.trim().length in 2..100 && organization.trim().length in 2..120,
        modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.rescue_submit_review)) }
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
    Text(stringResource(if (register) R.string.rescue_create_account else R.string.rescue_staff_sign_in),
        style = MaterialTheme.typography.titleLarge)
    OutlinedTextField(email, { email = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.rescue_email)) },
        singleLine = true, enabled = enabled, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
    OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.rescue_password)) },
        singleLine = true, enabled = enabled, visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
    Button(onClick = { submit(email.trim(), password) }, enabled = enabled &&
        Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches() && password.length >= 6,
        modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(if (register) R.string.rescue_register else R.string.rescue_sign_in))
    }
    TextButton(onClick = switch, enabled = enabled) {
        Text(stringResource(if (register) R.string.rescue_already_registered else R.string.rescue_register_prompt))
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
    Text(stringResource(R.string.rescue_request_membership), style = MaterialTheme.typography.titleLarge)
    OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.rescue_name)) },
        singleLine = true, enabled = enabled)
    Text(stringResource(R.string.rescue_select_org))
    if (organizations.isEmpty()) Text(stringResource(R.string.rescue_no_orgs))
    organizations.forEach { org ->
        Row {
            RadioButton(selected == org.id, onClick = { selected = org.id }, enabled = enabled)
            TextButton(onClick = { selected = org.id }, enabled = enabled) { Text(org.name) }
        }
    }
    Button(onClick = { selected?.let { submit(name.trim(), it) } },
        enabled = enabled && name.trim().length in 2..100 && selected != null,
        modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.rescue_submit_membership)) }
}
