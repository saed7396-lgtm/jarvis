package com.example.ui.screens

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.design.HudAmberWarn
import com.example.core.design.HudEmeraldOk
import com.example.core.design.HudObsidian
import com.example.core.design.HudPanelSurface
import com.example.data.local.MemoryItemEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.RoutineActionType
import com.example.data.local.RoutineEntity
import com.example.data.local.RoutineStep
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

@Composable
fun MemoryRemindersScreen(
    initialTab: Int,
    memoryEnabled: Boolean,
    memories: List<MemoryItemEntity>,
    reminders: List<ReminderEntity>,
    routines: List<RoutineEntity>,
    hasNotificationPermission: Boolean,
    canScheduleExactAlarms: Boolean,
    decodeSteps: (String) -> List<RoutineStep>,
    onToggleMemory: (Boolean) -> Unit,
    onSaveMemory: (Long, String, String, String) -> Unit,
    onDeleteMemory: (Long) -> Unit,
    onClearMemories: () -> Unit,
    onSaveReminder: (Long, String, String, Long) -> Unit,
    onDeleteReminder: (Long) -> Unit,
    onTestNotification: () -> Unit,
    onOpenExactAlarmSettings: () -> Unit,
    onSaveRoutine: (Long, String, String, List<RoutineStep>) -> Unit,
    onRunRoutine: (RoutineEntity) -> Unit,
    onDeleteRoutine: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by rememberSaveable(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 2)) }
    val tabs = listOf("Memory", "Reminders", "Routines")

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(androidx.compose.ui.graphics.Color.Transparent)
    ) {
        TabRow(selectedTabIndex = selectedTab, containerColor = HudPanelSurface) {
            tabs.forEachIndexed { index, title ->
                Tab(
                    selected = selectedTab == index,
                    onClick = { selectedTab = index },
                    text = { Text(title) },
                    modifier = Modifier.testTag("tab_${title.lowercase()}")
                )
            }
        }

        when (selectedTab) {
            0 -> MemoryTab(
                memoryEnabled = memoryEnabled,
                memories = memories,
                onToggleMemory = onToggleMemory,
                onSaveMemory = onSaveMemory,
                onDeleteMemory = onDeleteMemory,
                onClearMemories = onClearMemories
            )
            1 -> RemindersTab(
                reminders = reminders,
                hasNotificationPermission = hasNotificationPermission,
                canScheduleExactAlarms = canScheduleExactAlarms,
                onSaveReminder = onSaveReminder,
                onDeleteReminder = onDeleteReminder,
                onTestNotification = onTestNotification,
                onOpenExactAlarmSettings = onOpenExactAlarmSettings
            )
            2 -> RoutinesTab(
                routines = routines,
                decodeSteps = decodeSteps,
                onSaveRoutine = onSaveRoutine,
                onRunRoutine = onRunRoutine,
                onDeleteRoutine = onDeleteRoutine
            )
        }
    }
}

@Composable
private fun MemoryTab(
    memoryEnabled: Boolean,
    memories: List<MemoryItemEntity>,
    onToggleMemory: (Boolean) -> Unit,
    onSaveMemory: (Long, String, String, String) -> Unit,
    onDeleteMemory: (Long) -> Unit,
    onClearMemories: () -> Unit
) {
    var editingItem by remember { mutableStateOf<MemoryItemEntity?>(null) }
    var showDialog by remember { mutableStateOf(false) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = HudPanelSurface)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("User-Approved Local Memory", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = if (memoryEnabled) "JARVIS includes approved entries below as context."
                            else "Memory is OFF. Stored facts are not sent to AI.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = memoryEnabled,
                        onCheckedChange = onToggleMemory,
                        modifier = Modifier.testTag("memory_enabled_switch")
                    )
                }
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { editingItem = null; showDialog = true },
                    modifier = Modifier.weight(1f).testTag("add_memory_button")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Add Memory")
                }
                if (memories.isNotEmpty()) {
                    OutlinedButton(onClick = onClearMemories) { Text("Clear All") }
                }
            }
        }

        if (memories.isEmpty()) {
            item {
                Text(
                    text = "No saved memories yet. Nothing is stored automatically without your explicit approval.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(memories, key = { it.id }) { item ->
                Card(colors = CardDefaults.cardColors(containerColor = HudPanelSurface)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${item.category} • ${item.label}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.height(4.dp))
                            Text(item.value, style = MaterialTheme.typography.bodyLarge)
                        }
                        IconButton(onClick = { editingItem = item; showDialog = true }) {
                            Icon(Icons.Filled.Edit, contentDescription = "Edit memory")
                        }
                        IconButton(onClick = { onDeleteMemory(item.id) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete memory")
                        }
                    }
                }
            }
        }
    }

    if (showDialog) {
        var label by remember(editingItem) { mutableStateOf(editingItem?.label.orEmpty()) }
        var value by remember(editingItem) { mutableStateOf(editingItem?.value.orEmpty()) }
        var category by remember(editingItem) { mutableStateOf(editingItem?.category ?: "Personal") }

        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text(if (editingItem == null) "Approve New Memory" else "Edit Memory") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("Category") }, singleLine = true)
                    OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("Label (e.g., Preferred Name)") }, singleLine = true)
                    OutlinedTextField(value = value, onValueChange = { value = it }, label = { Text("Details") }, maxLines = 4)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveMemory(editingItem?.id ?: 0L, label, value, category)
                        showDialog = false
                    },
                    enabled = label.isNotBlank() && value.isNotBlank()
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun RemindersTab(
    reminders: List<ReminderEntity>,
    hasNotificationPermission: Boolean,
    canScheduleExactAlarms: Boolean,
    onSaveReminder: (Long, String, String, Long) -> Unit,
    onDeleteReminder: (Long) -> Unit,
    onTestNotification: () -> Unit,
    onOpenExactAlarmSettings: () -> Unit
) {
    val context = LocalContext.current
    var editingReminder by remember { mutableStateOf<ReminderEntity?>(null) }
    var showDialog by remember { mutableStateOf(false) }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = HudPanelSurface)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Scheduling & Alert Status", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = if (hasNotificationPermission) "Notifications: Permitted"
                        else "Notifications: Denied (reminders cannot display banners)",
                        color = if (hasNotificationPermission) HudEmeraldOk else HudAmberWarn
                    )
                    Text(
                        text = if (canScheduleExactAlarms) "Exact Alarms: Permitted"
                        else "Exact Alarms: Unavailable — reminders use approximate system delivery.",
                        color = if (canScheduleExactAlarms) HudEmeraldOk else HudAmberWarn
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!hasNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            OutlinedButton(onClick = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                                Text("Allow Notifications")
                            }
                        }
                        if (!canScheduleExactAlarms && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            OutlinedButton(onClick = onOpenExactAlarmSettings) {
                                Text("Exact Alarm Settings")
                            }
                        }
                        FilledTonalButton(onClick = onTestNotification, modifier = Modifier.testTag("test_notification_button")) {
                            Icon(Icons.Filled.Notifications, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Test Alert")
                        }
                    }
                }
            }
        }

        item {
            Button(
                onClick = { editingReminder = null; showDialog = true },
                modifier = Modifier.fillMaxWidth().testTag("add_reminder_button")
            ) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Create Reminder")
            }
        }

        if (reminders.isEmpty()) {
            item {
                Text(
                    text = "No reminders scheduled.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(reminders, key = { it.id }) { rem ->
                val timeStr = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                    .format(Date(rem.triggerAtMillis))
                Card(colors = CardDefaults.cardColors(containerColor = HudPanelSurface)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(rem.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "$timeStr • ${if (rem.isCompleted) "Triggered" else if (rem.exactScheduled) "Exact" else "Approximate"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            if (rem.notes.isNotBlank()) {
                                Text(rem.notes, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        IconButton(onClick = { editingReminder = rem; showDialog = true }) {
                            Icon(Icons.Filled.Edit, contentDescription = "Edit reminder")
                        }
                        IconButton(onClick = { onDeleteReminder(rem.id) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete reminder")
                        }
                    }
                }
            }
        }
    }

    if (showDialog) {
        var title by remember(editingReminder) { mutableStateOf(editingReminder?.title.orEmpty()) }
        var notes by remember(editingReminder) { mutableStateOf(editingReminder?.notes.orEmpty()) }
        var triggerAt by remember(editingReminder) {
            mutableLongStateOf(editingReminder?.triggerAtMillis ?: (System.currentTimeMillis() + 5 * 60_000L))
        }

        val cal = remember(triggerAt) { Calendar.getInstance().apply { timeInMillis = triggerAt } }

        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text(if (editingReminder == null) "New Reminder" else "Edit Reminder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Title") },
                        singleLine = true,
                        modifier = Modifier.testTag("reminder_title_input")
                    )
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Notes (optional)") },
                        maxLines = 3
                    )
                    Text(
                        text = "Scheduled: ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(triggerAt))}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (triggerAt <= System.currentTimeMillis()) {
                        Text(
                            text = "Please choose a reminder date and time in the future.",
                            style = MaterialTheme.typography.labelSmall,
                            color = HudAmberWarn
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            DatePickerDialog(
                                context,
                                { _, y, m, d ->
                                    val c = Calendar.getInstance().apply { timeInMillis = triggerAt }
                                    c.set(y, m, d)
                                    triggerAt = c.timeInMillis
                                },
                                cal.get(Calendar.YEAR),
                                cal.get(Calendar.MONTH),
                                cal.get(Calendar.DAY_OF_MONTH)
                            ).show()
                        }) { Text("Pick Date") }
                        OutlinedButton(onClick = {
                            TimePickerDialog(
                                context,
                                { _, h, min ->
                                    val c = Calendar.getInstance().apply { timeInMillis = triggerAt }
                                    c.set(Calendar.HOUR_OF_DAY, h)
                                    c.set(Calendar.MINUTE, min)
                                    c.set(Calendar.SECOND, 0)
                                    triggerAt = c.timeInMillis
                                },
                                cal.get(Calendar.HOUR_OF_DAY),
                                cal.get(Calendar.MINUTE),
                                true
                            ).show()
                        }) { Text("Pick Time") }
                    }
                }
            },
            confirmButton = {
                val validFuture = triggerAt > System.currentTimeMillis()
                Button(
                    onClick = {
                        onSaveReminder(editingReminder?.id ?: 0L, title, notes, triggerAt)
                        showDialog = false
                    },
                    enabled = title.isNotBlank() && validFuture,
                    modifier = Modifier.testTag("save_reminder_confirm")
                ) { Text("Schedule") }
            },
            dismissButton = { TextButton(onClick = { showDialog = false }) { Text("Cancel") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RoutinesTab(
    routines: List<RoutineEntity>,
    decodeSteps: (String) -> List<RoutineStep>,
    onSaveRoutine: (Long, String, String, List<RoutineStep>) -> Unit,
    onRunRoutine: (RoutineEntity) -> Unit,
    onDeleteRoutine: (Long) -> Unit
) {
    var showCreateDialog by remember { mutableStateOf(false) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Button(
                onClick = { showCreateDialog = true },
                modifier = Modifier.fillMaxWidth().testTag("add_routine_button")
            ) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Create Supported Routine")
            }
        }

        if (routines.isEmpty()) {
            item {
                Text(
                    text = "Create routines using supported actions: Read Battery, Speak Text, Open App, Open Settings, or Set Media Volume.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(routines, key = { it.id }) { routine ->
                val steps = decodeSteps(routine.stepsJson)
                Card(colors = CardDefaults.cardColors(containerColor = HudPanelSurface)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(routine.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                if (routine.description.isNotBlank()) {
                                    Text(routine.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Row {
                                FilledTonalButton(onClick = { onRunRoutine(routine) }) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = "Run routine")
                                    Spacer(Modifier.width(4.dp))
                                    Text("Run")
                                }
                                IconButton(onClick = { onDeleteRoutine(routine.id) }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Delete routine")
                                }
                            }
                        }
                        steps.forEachIndexed { idx, step ->
                            Text(
                                text = "${idx + 1}. ${step.actionType.label}${if (step.parameter.isNotBlank()) ": ${step.parameter}" else ""}",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                        if (!routine.lastRunSummary.isNullOrBlank()) {
                            Text(
                                text = "Last run:\n${routine.lastRunSummary}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        var name by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        var selectedType by remember { mutableStateOf(RoutineActionType.READ_BATTERY) }
        var paramText by remember { mutableStateOf("") }
        var dropdownExpanded by remember { mutableStateOf(false) }
        val steps = remember { mutableStateListOf<RoutineStep>() }

        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("New Routine") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Routine Name") }, singleLine = true)
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") }, singleLine = true)

                    ExposedDropdownMenuBox(
                        expanded = dropdownExpanded,
                        onExpandedChange = { dropdownExpanded = it }
                    ) {
                        OutlinedTextField(
                            value = selectedType.label,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Action Step") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = dropdownExpanded) },
                            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                        )
                        ExposedDropdownMenu(
                            expanded = dropdownExpanded,
                            onDismissRequest = { dropdownExpanded = false }
                        ) {
                            RoutineActionType.entries.forEach { action ->
                                DropdownMenuItem(
                                    text = { Text(action.label) },
                                    onClick = { selectedType = action; dropdownExpanded = false }
                                )
                            }
                        }
                    }

                    if (selectedType != RoutineActionType.READ_BATTERY) {
                        OutlinedTextField(
                            value = paramText,
                            onValueChange = { paramText = it },
                            label = {
                                Text(
                                    when (selectedType) {
                                        RoutineActionType.SPEAK_TEXT -> "Text to speak"
                                        RoutineActionType.OPEN_APP -> "App name or package"
                                        RoutineActionType.OPEN_SETTINGS -> "wifi / bluetooth / display"
                                        RoutineActionType.SET_MEDIA_VOLUME -> "Percent (0-100)"
                                        RoutineActionType.READ_BATTERY -> ""
                                    }
                                )
                            },
                            singleLine = true
                        )
                    }

                    OutlinedButton(onClick = {
                        steps.add(RoutineStep(selectedType, paramText.trim()))
                        paramText = ""
                    }) {
                        Text("Add Step (${steps.size})")
                    }

                    steps.forEachIndexed { idx, s ->
                        Text("${idx + 1}. ${s.actionType.label} ${s.parameter}", style = MaterialTheme.typography.labelSmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveRoutine(0L, name, desc, steps.toList())
                        showCreateDialog = false
                    },
                    enabled = name.isNotBlank() && steps.isNotEmpty()
                ) { Text("Save Routine") }
            },
            dismissButton = { TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") } }
        )
    }
}
