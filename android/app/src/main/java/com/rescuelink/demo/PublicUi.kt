package com.rescuelink.demo

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

internal val Navy = Color(0xFF152638)
private val Red = Color(0xFFC9232D)
private val RedLight = Color(0xFFFFE1E2)
private val Paper = Color(0xFFF2F4F7)

internal fun kannLatColorScheme(dark: Boolean) =
    if (dark) darkColorScheme(primary = Color(0xFFFFB3B6), background = Color(0xFF111B26),
        surface = Color(0xFF1C2B3B), secondary = Color(0xFF9DCBFF))
    else lightColorScheme(primary = Red, background = Paper, surface = Color.White, secondary = Color(0xFF235A83))

@Composable
private fun s(id: Int) = stringResource(id)

@Composable
internal fun PublicApp(
    page: PublicPage, draft: PublicDraft, savedDraft: PublicDraft?, dark: Boolean, language: String,
    recording: Boolean, busy: Boolean, locating: Boolean, notice: Int?,
    reports: List<LocalSos>, historyLoading: Boolean,
    onPage: (PublicPage) -> Unit, onDraft: (PublicDraft) -> Unit, onRecord: () -> Unit,
    onStop: () -> Unit, onReview: () -> Unit, onCancelWork: () -> Unit, onLocation: () -> Unit, onRemoveLocation: () -> Unit,
    onSave: () -> Unit, onOpen: () -> Unit, onDelete: () -> Unit,
    onSubmit: () -> Unit, onRefresh: () -> Unit, onRetry: (String) -> Unit,
    onCancelRequest: (String) -> Unit, onHistoryBack: () -> Unit,
    onLanguage: (String) -> Unit, onDark: (Boolean) -> Unit, onRescue: () -> Unit, onDismissNotice: () -> Unit
) {
    var chooseMethod by remember { mutableStateOf(false) }
    var deleteDialog by remember { mutableStateOf(false) }
    var replaceDialog by remember { mutableStateOf(false) }
    var credits by remember { mutableStateOf(false) }
    var submitDialog by remember { mutableStateOf(false) }
    var cancelId by remember { mutableStateOf<String?>(null) }
    var activeOnly by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scheme = kannLatColorScheme(dark)
    fun back() {
        if (recording) onStop()
        else if (!busy) {
            if (page == PublicPage.HISTORY) onHistoryBack()
            else onPage(if (page == PublicPage.REVIEW || page == PublicPage.RECORD) PublicPage.WRITE else PublicPage.HOME)
        }
    }
    BackHandler(enabled = page != PublicPage.HOME) { back() }
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
        Column(Modifier.fillMaxSize().background(Navy).safeDrawingPadding()) {
            Header(page, onBack = { back() })
            Column(Modifier.fillMaxWidth().weight(1f).background(MaterialTheme.colorScheme.background)) {
                val pageScroll = remember(page) { ScrollState(0) }
                Column(Modifier.fillMaxSize().verticalScroll(pageScroll).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (notice != null) {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(s(notice), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                TextButton(onClick = onDismissNotice) { Text(s(R.string.discard)) }
                            }
                        }
                    }
                    when (page) {
                        PublicPage.HOME -> {
                            KannLatCard {
                            Column(Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Box(Modifier.size(216.dp).clip(CircleShape).background(if (dark) Color(0xFF46282F) else RedLight),
                                    contentAlignment = Alignment.Center) {
                                    Box(Modifier.size(190.dp).clip(CircleShape).background(Color(0xFFED9C9F)),
                                        contentAlignment = Alignment.Center) {
                                        Box(Modifier.size(164.dp).clip(CircleShape).background(Red)
                                            .clickable(role = Role.Button) { chooseMethod = true }, contentAlignment = Alignment.Center) {
                                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                Text(s(R.string.sos), color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.Bold)
                                                Text(s(R.string.request_help), color = Color.White, style = MaterialTheme.typography.labelMedium,
                                                    textAlign = TextAlign.Center)
                                            }
                                        }
                                    }
                                }
                                Text(s(R.string.home_title), style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                                Text(s(R.string.home_hint), style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                            }
                            }
                            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                KannLatMetric(s(R.string.public_active_reports), reports.count {
                                    it.delivery == Delivery.SENT && it.active
                                }.toString(), Modifier.weight(1f).fillMaxHeight())
                                KannLatMetric(s(R.string.public_unsent_reports), reports.count {
                                    it.delivery != Delivery.SENT
                                }.toString(), Modifier.weight(1f).fillMaxHeight())
                            }
                            OutlinedButton(onClick = { onPage(PublicPage.HISTORY) }, modifier = Modifier.fillMaxWidth()) {
                                Text(s(R.string.history))
                            }
                            KannLatCard {
                                    Text(s(R.string.drafts), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    if (savedDraft == null) Text(s(R.string.no_draft), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    else {
                                        Text(savedDraft.description, maxLines = 3, overflow = TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.bodyLarge)
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            TextButton(onClick = onOpen) { Text(s(R.string.open_draft)) }
                                            TextButton(onClick = { deleteDialog = true }) { Text(s(R.string.delete)) }
                                        }
                                    }
                            }
                            OutlinedButton(onClick = onRescue, modifier = Modifier.fillMaxWidth()) { Text(s(R.string.rescue_team)) }
                        }
                        PublicPage.SETTINGS -> {
                            SectionTitle(s(R.string.settings))
                            KannLatCard {
                                    Text(s(R.string.language), style = MaterialTheme.typography.titleMedium)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FilterChip(selected = language == "my", onClick = { onLanguage("my") }, label = { Text(s(R.string.burmese)) })
                                        FilterChip(selected = language == "en", onClick = { onLanguage("en") }, label = { Text(s(R.string.english)) })
                                    }
                            }
                            KannLatCard {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text(s(R.string.dark_mode), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                                    Switch(checked = dark, onCheckedChange = onDark)
                                }
                            }
                            OutlinedButton(onClick = onRescue, modifier = Modifier.fillMaxWidth()) { Text(s(R.string.rescue_team)) }
                            OutlinedButton(onClick = { credits = true }, modifier = Modifier.fillMaxWidth()) { Text(s(R.string.credits)) }
                        }
                        PublicPage.HISTORY -> {
                            SectionTitle(s(R.string.history))
                            OutlinedButton(onClick = onRefresh, enabled = !historyLoading, modifier = Modifier.fillMaxWidth()) {
                                Text(s(R.string.refresh))
                            }
                            if (historyLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(selected = !activeOnly, onClick = { activeOnly = false }, label = { Text(s(R.string.filter_all)) })
                                FilterChip(selected = activeOnly, onClick = { activeOnly = true }, label = { Text(s(R.string.rescue_active)) })
                            }
                            val visibleReports = if (activeOnly) reports.filter { it.active } else reports
                            if (visibleReports.isEmpty() && !historyLoading) KannLatCard { Text(s(R.string.history_empty)) }
                            visibleReports.forEach { report ->
                                KannLatCard {
                                        KannLatStatus(s(deliveryLabel(report)), report.delivery == Delivery.FAILED)
                                        Text(s(emergencyTypeLabel(report.draft.emergencyType)), style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold)
                                        Text(report.draft.description, style = MaterialTheme.typography.bodyLarge)
                                        report.draft.location.takeIf { it.isNotBlank() }?.let {
                                            Text(stringResource(R.string.rescue_location, it), style = MaterialTheme.typography.bodyMedium)
                                        }
                                        Text(java.text.DateFormat.getDateTimeInstance().format(Date(report.createdAt)),
                                            style = MaterialTheme.typography.bodySmall)
                                        if (report.delivery == Delivery.SENT && report.status != null) {
                                            Text(s(R.string.sent), style = MaterialTheme.typography.bodySmall)
                                        }
                                        if (report.delivery == Delivery.FAILED) {
                                            TextButton(onClick = { onRetry(report.id) }) { Text(s(R.string.retry)) }
                                        }
                                        if (report.delivery == Delivery.SENT && report.status == "PENDING") {
                                            TextButton(onClick = { cancelId = report.id }, enabled = !historyLoading) {
                                                Text(s(R.string.cancel_request))
                                            }
                                        }
                                }
                            }
                        }
                        PublicPage.WRITE -> {
                            SectionTitle(s(R.string.type_title))
                            OutlinedTextField(draft.description, {
                                onDraft(draft.copy(description = it, emergencyType = "", people = "", breakdown = PeopleBreakdown()))
                            }, Modifier.fillMaxWidth(), label = { Text(s(R.string.description)) },
                                placeholder = { Text(s(R.string.description_hint)) }, minLines = 5)
                            if (draft.originalTranscript.isNotBlank()) {
                                Text(s(R.string.original), style = MaterialTheme.typography.titleMedium)
                                Text(draft.originalTranscript, style = MaterialTheme.typography.bodyMedium)
                            }
                            OutlinedButton(onClick = onRecord, modifier = Modifier.fillMaxWidth()) { Text(s(R.string.record_voice)) }
                            Button(onClick = onReview, enabled = draft.description.isNotBlank() && !busy,
                                modifier = Modifier.fillMaxWidth()) { Text(s(R.string.continue_label)) }
                        }
                        PublicPage.RECORD -> {
                            SectionTitle(s(R.string.recording))
                            Text(s(R.string.recording_hint))
                            if (recording) {
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                                Button(onClick = onStop, modifier = Modifier.fillMaxWidth()) { Text(s(R.string.stop)) }
                            } else if (!busy) {
                                Button(onClick = onRecord, modifier = Modifier.fillMaxWidth()) { Text(s(R.string.record_voice)) }
                                OutlinedButton(onClick = { onPage(PublicPage.WRITE) }, modifier = Modifier.fillMaxWidth()) { Text(s(R.string.type_text)) }
                            }
                        }
                        PublicPage.REVIEW -> {
                            SectionTitle(s(R.string.review))
                            KannLatCard {
                            OutlinedTextField(draft.description, { onDraft(draft.copy(description = it)) },
                                Modifier.fillMaxWidth(), label = { Text(s(R.string.description)) }, minLines = 4)
                            if (draft.originalTranscript.isNotBlank()) {
                                Text(s(R.string.original), style = MaterialTheme.typography.titleMedium)
                                Text(draft.originalTranscript)
                            }
                            }
                            val groups = draft.breakdown
                            val groupsValid = groups.fits(draft.people.toLongOrNull())
                            KannLatCard {
                            Text(s(R.string.details), style = MaterialTheme.typography.titleMedium)
                            TypePicker(draft.emergencyType) { onDraft(draft.copy(emergencyType = it)) }
                            OutlinedTextField(draft.people, { value ->
                                normalizePeopleInput(value)?.let { onDraft(draft.copy(people = it)) }
                            }, Modifier.fillMaxWidth(),
                                label = { Text(s(R.string.people)) }, singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                            Text(s(R.string.people_review_note), style = MaterialTheme.typography.bodySmall)
                            }
                            KannLatCard {
                            Text(s(R.string.people_groups), style = MaterialTheme.typography.titleMedium)
                            Text(s(R.string.age_groups), style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.secondary)
                            val groupFields = listOf(
                                Triple(R.string.group_children, groups.children) { v: String -> groups.copy(children = v) },
                                Triple(R.string.group_adults, groups.adults) { v: String -> groups.copy(adults = v) },
                                Triple(R.string.group_elderly, groups.elderly) { v: String -> groups.copy(elderly = v) },
                                Triple(R.string.group_men, groups.men) { v: String -> groups.copy(men = v) },
                                Triple(R.string.group_women, groups.women) { v: String -> groups.copy(women = v) }
                            )
                            groupFields.take(3).forEach { (label, value, update) ->
                                OutlinedTextField(value, { input ->
                                    normalizePeopleInput(input)?.let { onDraft(draft.copy(breakdown = update(it))) }
                                }, Modifier.fillMaxWidth(), label = { Text(s(label)) }, singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                            }
                            if (listOf(groups.children, groups.adults, groups.elderly).any { it.isNotBlank() } &&
                                groups.ageSum() <= 1_000_000) {
                                TextButton(onClick = { onDraft(draft.copy(people = groups.ageSum().toString())) }) {
                                    Text(s(R.string.use_age_total))
                                }
                            }
                            HorizontalDivider()
                            Text(s(R.string.gender_groups), style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.secondary)
                            Text(s(R.string.gender_overlap_note), style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                groupFields.drop(3).forEach { (label, value, update) ->
                                    OutlinedTextField(value, { input ->
                                        normalizePeopleInput(input)?.let { onDraft(draft.copy(breakdown = update(it))) }
                                    }, Modifier.weight(1f), label = { Text(s(label)) }, singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                                }
                            }
                            if (groups.men.isNotBlank() && groups.women.isNotBlank() && groups.genderSum() <= 1_000_000) {
                                TextButton(onClick = { onDraft(draft.copy(people = groups.genderSum().toString())) }) {
                                    Text(s(R.string.use_gender_total))
                                }
                            }
                            if (!groupsValid) Text(s(R.string.groups_invalid), color = MaterialTheme.colorScheme.error)
                            }
                            KannLatCard {
                            Text(s(R.string.review_location_title), style = MaterialTheme.typography.titleMedium)
                            OutlinedTextField(draft.location, { onDraft(draft.copy(location = it)) }, Modifier.fillMaxWidth(),
                                label = { Text(s(R.string.location)) }, minLines = 2)
                            val fix = draft.fix
                            if (fix != null) {
                                Text(s(R.string.address_title), style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold)
                                OutlinedTextField(draft.address.region,
                                    { onDraft(draft.copy(address = draft.address.copy(region = it))) },
                                    Modifier.fillMaxWidth(), label = { Text(s(R.string.address_region)) }, singleLine = true)
                                OutlinedTextField(draft.address.township,
                                    { onDraft(draft.copy(address = draft.address.copy(township = it))) },
                                    Modifier.fillMaxWidth(), label = { Text(s(R.string.address_township)) }, singleLine = true)
                                OutlinedTextField(draft.address.ward,
                                    { onDraft(draft.copy(address = draft.address.copy(ward = it))) },
                                    Modifier.fillMaxWidth(), label = { Text(s(R.string.address_ward)) }, singleLine = true)
                                OutlinedTextField(draft.address.street,
                                    { onDraft(draft.copy(address = draft.address.copy(street = it))) },
                                    Modifier.fillMaxWidth(), label = { Text(s(R.string.address_street)) }, singleLine = true)
                                Text(s(R.string.address_hint), style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(stringResource(R.string.gps_value, fix.latitude, fix.longitude, fix.accuracy.toDouble()))
                                val format = remember { SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") } }
                                Text(stringResource(R.string.gps_time, format.format(Date(fix.capturedAt))),
                                    style = MaterialTheme.typography.bodySmall)
                                TextButton(onClick = onRemoveLocation) { Text(s(R.string.gps_remove)) }
                            } else {
                                OutlinedButton(onClick = onLocation, enabled = !locating, modifier = Modifier.fillMaxWidth()) {
                                    Text(s(if (locating) R.string.gps_wait else R.string.gps))
                                }
                            }
                            }
                            Text(s(R.string.draft_notice), style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            val validCount = groupsValid && (draft.people.isBlank() || (draft.people.toIntOrNull()?.let { it >= 0 } == true))
                            if (!validCount) Text(s(R.string.invalid_count), color = MaterialTheme.colorScheme.error)
                            OutlinedButton(onClick = { if (savedDraft == null) onSave() else replaceDialog = true },
                                enabled = draft.description.isNotBlank() && validCount,
                                modifier = Modifier.fillMaxWidth()) { Text(s(R.string.save_draft)) }
                            Button(onClick = { submitDialog = true }, enabled = draft.description.isNotBlank() && validCount,
                                modifier = Modifier.fillMaxWidth()) { Text(s(R.string.submit_sos)) }
                        }
                    }
                    if (busy) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text(s(R.string.processing))
                        OutlinedButton(onClick = onCancelWork, modifier = Modifier.fillMaxWidth()) {
                            Text(s(R.string.cancel_processing))
                        }
                    }
                }
            }
            if (page == PublicPage.HOME || page == PublicPage.SETTINGS || (page == PublicPage.HISTORY)) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    NavigationBarItem(selected = page == PublicPage.HOME, onClick = { onPage(PublicPage.HOME) },
                        icon = { Icon(Icons.Default.Home, null) }, label = { Text(s(R.string.home)) })
                    NavigationBarItem(selected = page == PublicPage.HISTORY, onClick = { onPage(PublicPage.HISTORY) },
                        icon = { Icon(Icons.AutoMirrored.Filled.List, null) }, label = { Text(s(R.string.history)) })
                    NavigationBarItem(selected = page == PublicPage.SETTINGS, onClick = { onPage(PublicPage.SETTINGS) },
                        icon = { Icon(Icons.Default.Settings, null) }, label = { Text(s(R.string.settings)) })
                }
            }
        }
        if (chooseMethod) AlertDialog(onDismissRequest = { chooseMethod = false }, title = { Text(s(R.string.choose_method)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        chooseMethod = false; onDraft(PublicDraft()); onRecord()
                    }, modifier = Modifier.fillMaxWidth()) { Text(s(R.string.record_voice)) }
                    OutlinedButton(onClick = {
                        chooseMethod = false; onDraft(PublicDraft()); onPage(PublicPage.WRITE)
                    }, modifier = Modifier.fillMaxWidth()) { Text(s(R.string.type_text)) }
                }
            }, confirmButton = { TextButton(onClick = { chooseMethod = false }) { Text(s(R.string.cancel)) } })
        if (deleteDialog) AlertDialog(onDismissRequest = { deleteDialog = false }, text = { Text(s(R.string.delete_confirm)) },
            confirmButton = { TextButton(onClick = { deleteDialog = false; onDelete() }) { Text(s(R.string.delete)) } },
            dismissButton = { TextButton(onClick = { deleteDialog = false }) { Text(s(R.string.cancel)) } })
        if (replaceDialog) AlertDialog(onDismissRequest = { replaceDialog = false }, text = { Text(s(R.string.replace_draft)) },
            confirmButton = { TextButton(onClick = { replaceDialog = false; onSave() }) { Text(s(R.string.replace)) } },
            dismissButton = { TextButton(onClick = { replaceDialog = false }) { Text(s(R.string.cancel)) } })
        if (submitDialog) AlertDialog(
            onDismissRequest = { submitDialog = false },
            title = { Text(s(R.string.submit_confirm)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(s(R.string.submit_note))
                    if (reports.any { it.active }) Text(s(R.string.active_warning))
                }
            },
            confirmButton = { TextButton(onClick = { submitDialog = false; onSubmit() }) { Text(s(R.string.submit)) } },
            dismissButton = {
                Row {
                    if (reports.any { it.active }) TextButton(onClick = {
                        submitDialog = false; onPage(PublicPage.HISTORY)
                    }) { Text(s(R.string.history)) }
                    TextButton(onClick = { submitDialog = false }) { Text(s(R.string.cancel)) }
                }
            }
        )
        cancelId?.let { id -> AlertDialog(onDismissRequest = { cancelId = null }, text = { Text(s(R.string.cancel_request_confirm)) },
            confirmButton = { TextButton(onClick = { cancelId = null; onCancelRequest(id) }) { Text(s(R.string.cancel_request)) } },
            dismissButton = { TextButton(onClick = { cancelId = null }) { Text(s(R.string.cancel)) } }) }
        if (credits) {
            val notices = remember {
                listOf("nara/NOTICE", "nara/LICENSE", "nara/LICENSES/Meta-omniASR-LICENSE.txt",
                    "nara/LICENSES/fairseq2-MIT.txt", "myanmartools/LICENSE").joinToString("\n\n") { path ->
                    context.assets.open("rescuelink/licenses/" + path).bufferedReader().use { it.readText() }
                }
            }
            AlertDialog(onDismissRequest = { credits = false }, title = { Text(s(R.string.credits)) },
                text = { Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) { Text(notices) } },
                confirmButton = { TextButton(onClick = { credits = false }) { Text(s(R.string.discard)) } })
        }
        }
    }
}

private fun deliveryLabel(report: LocalSos): Int = when (report.delivery) {
    Delivery.QUEUED -> R.string.queued
    Delivery.SENDING -> R.string.sending
    Delivery.FAILED -> R.string.failed
    Delivery.SENT -> when (report.status) {
        "PENDING" -> R.string.pending
        "ACCEPTED" -> R.string.accepted
        "RESPONDING" -> R.string.responding
        "RESOLVED" -> R.string.resolved
        "CANCELLED" -> R.string.cancelled
        else -> R.string.sent
    }
}

@Composable
private fun Header(page: PublicPage, onBack: () -> Unit) {
    val home = page == PublicPage.HOME || page == PublicPage.SETTINGS
    KannLatHeader(if (home) null else onBack, if (home) s(R.string.public_mode) else null)
}

@Composable
internal fun KannLatHeader(onBack: (() -> Unit)?, modeLabel: String?) {
    Column(Modifier.fillMaxWidth().background(Navy).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (onBack != null) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, s(R.string.back), tint = Color.White) }
            } else {
                Image(painter = painterResource(R.drawable.kannlat_logo), contentDescription = null,
                    modifier = Modifier.size(48.dp).clip(CircleShape))
            }
            Column {
                Text(s(R.string.app_name), color = Color.White, style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold)
                Text(s(R.string.subtitle), color = Color(0xFFD2DFEB), style = MaterialTheme.typography.bodySmall)
            }
        }
        if (modeLabel != null) {
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF263A50)).padding(12.dp)) {
                Text(modeLabel, color = Color(0xFFE0EAF4), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String) {
    KannLatSectionTitle(title)
}

@Composable
private fun TypePicker(value: String, onSelect: (String) -> Unit) {
    val options = listOf("" to R.string.unknown, "flood" to R.string.flood, "fire" to R.string.fire,
        "earthquake" to R.string.earthquake, "landslide" to R.string.landslide,
        "storm" to R.string.storm, "other" to R.string.other)
    var expanded by remember { mutableStateOf(false) }
    Column {
        Text(s(R.string.disaster_type), style = MaterialTheme.typography.labelLarge)
        Box {
            OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                Text(s(options.firstOrNull { it.first == value }?.second ?: R.string.unknown))
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { (key, label) ->
                    DropdownMenuItem(text = { Text(s(label)) }, onClick = { onSelect(key); expanded = false })
                }
            }
        }
    }
}
