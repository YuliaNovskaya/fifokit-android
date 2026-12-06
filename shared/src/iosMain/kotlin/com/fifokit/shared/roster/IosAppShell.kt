package com.fifokit.shared.roster

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import com.fifokit.shared.ui.FifokitPanel
import com.fifokit.shared.ui.FifoOrange
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fifokit.shared.finance.IosPayCalculatorScreen
import com.fifokit.shared.finance.IosAnnualEarningsScreen
import com.fifokit.shared.finance.IosFinancialGoalScreen
import platform.UIKit.UIPasteboard

private val editIcon = ImageVector.Builder(
    name = "Edit", defaultWidth = 24.dp, defaultHeight = 24.dp,
    viewportWidth = 24f, viewportHeight = 24f
).apply {
    path(fill = SolidColor(Color.Black)) {
        moveTo(3f, 17.25f)
        lineTo(3f, 21f)
        lineTo(6.75f, 21f)
        lineTo(17.81f, 9.94f)
        lineTo(14.06f, 6.19f)
        close()
        moveTo(20.71f, 7.04f)
        lineTo(18.88f, 8.87f)
        lineTo(15.13f, 5.12f)
        lineTo(16.96f, 3.29f)
        curveTo(17.35f, 2.9f, 17.98f, 2.9f, 18.37f, 3.29f)
        lineTo(20.71f, 5.63f)
        curveTo(21.1f, 6.02f, 21.1f, 6.65f, 20.71f, 7.04f)
        close()
    }
}.build()

private enum class IosToolsPage { MENU, PAY, ANNUAL, GOAL }

private enum class IosTab(val label: String) {
    EDIT("Edit"), ROSTER("Roster"), TOGETHER("Together"), TOOLS("Tools"), SETTINGS("More")
}

/** iOS navigation shell. Individual Android tools will be migrated in later batches. */
@Composable
internal fun IosAppShell(
    rosterName: String,
    rosterStart: RosterStartDate,
    schedule: RosterSchedule,
    holidayRegions: Set<HolidayRegion>,
    onHolidayRegionsChanged: (Set<HolidayRegion>) -> Unit,
    isEditing: Boolean,
    onLeaveEditor: () -> Unit,
    currentYear: Int,
    onEditRoster: () -> Unit,
    rosterContent: @Composable () -> Unit
) {
    var tab by remember { mutableStateOf(IosTab.ROSTER) }
    var toolsPage by remember { mutableStateOf(IosToolsPage.MENU) }
    var rosterCodeCopied by remember { mutableStateOf(false) }

    Scaffold(
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                for (item in IosTab.entries) {
                    NavigationBarItem(
                        selected = if (isEditing) item == IosTab.EDIT else tab == item,
                        onClick = {
                            if (item == IosTab.EDIT) {
                                tab = IosTab.ROSTER
                                if (!isEditing) onEditRoster()
                            } else {
                                onLeaveEditor()
                                tab = item
                            }
                            if (item != IosTab.TOOLS) toolsPage = IosToolsPage.MENU
                        },
                        icon = {
                            if (item == IosTab.EDIT) Icon(editIcon, contentDescription = null)
                            else Text(item.label.take(1))
                        },
                        label = { Text(item.label) }
                    )
                }
            }
        }
    ) { padding ->
        when (tab) {
            IosTab.EDIT, IosTab.ROSTER -> {
                Box(modifier = Modifier.fillMaxSize().padding(padding)) {
                    rosterContent()
                }
            }
            IosTab.TOGETHER -> {
                Box(modifier = Modifier.fillMaxSize().padding(padding)) {
                    TogetherScreen(myName = rosterName, myStart = rosterStart, mySchedule = schedule)
                }
            }
            IosTab.TOOLS -> {
                Box(modifier = Modifier.fillMaxSize().padding(padding)) {
                    when (toolsPage) {
                        IosToolsPage.PAY -> IosPayCalculatorScreen(
                            schedule = schedule,
                            rosterStart = rosterStart,
                            year = currentYear,
                            onBack = { toolsPage = IosToolsPage.MENU }
                        )
                        IosToolsPage.ANNUAL -> IosAnnualEarningsScreen(
                            schedule = schedule,
                            rosterStart = rosterStart,
                            initialYear = currentYear,
                            onBack = { toolsPage = IosToolsPage.MENU }
                        )
                        IosToolsPage.GOAL -> IosFinancialGoalScreen(
                            onBack = { toolsPage = IosToolsPage.MENU }
                        )
                        IosToolsPage.MENU -> Column(
                            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Text("Financial Tools", style = MaterialTheme.typography.headlineMedium)
                            Text("Pay estimates and financial goals", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            OutlinedButton(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { toolsPage = IosToolsPage.PAY }
                            ) { Text("Pay calculator") }
                            OutlinedButton(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { toolsPage = IosToolsPage.ANNUAL }
                            ) { Text("Annual earnings") }
                            OutlinedButton(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { toolsPage = IosToolsPage.GOAL }
                            ) { Text("Financial goals") }
                        }
                    }
                }
            }
            IosTab.SETTINGS -> {
                Column(
                    modifier = Modifier.fillMaxSize().padding(padding)
                        .verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Settings", style = MaterialTheme.typography.headlineMedium)
                    FifokitPanel {
                        Text("Active roster", style = MaterialTheme.typography.titleMedium)
                        Text(rosterName, color = FifoOrange)
                        Text("Start date: ${rosterStart.toIsoString()}")
                        Text("Pattern: ${schedule.label}")
                    }
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            val code = RosterShareCode.encode(
                                RosterShareData(rosterName, rosterStart, schedule.pattern,
                                    holidayRegions.firstOrNull() ?: HolidayRegion.WA, schedule)
                            )
                            UIPasteboard.generalPasteboard.string = code
                            rosterCodeCopied = true
                        }
                    ) {
                        Text("Copy roster sharing code")
                    }
                    if (rosterCodeCopied) {
                        Text("Code copied. Paste it into a message for your partner.")
                    }
                    Text("Sharing codes are snapshots; later edits do not update the recipient's roster.",
                        style = MaterialTheme.typography.bodySmall)
                    Text("Public holidays", style = MaterialTheme.typography.titleMedium)
                    Text("Show public holidays for:")
                    for (row in HolidayRegion.entries.chunked(4)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            for (region in row) {
                                val selected = region in holidayRegions
                                val toggle = {
                                    onHolidayRegionsChanged(if (selected) holidayRegions - region else holidayRegions + region)
                                }
                                val buttonModifier = Modifier.weight(1f)
                                if (selected) {
                                    Button(onClick = toggle, modifier = buttonModifier,
                                        contentPadding = PaddingValues(4.dp)) { Text(region.name) }
                                } else {
                                    OutlinedButton(onClick = toggle, modifier = buttonModifier,
                                        contentPadding = PaddingValues(4.dp)) { Text(region.name) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
