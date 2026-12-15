@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, kotlinx.cinterop.ExperimentalForeignApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.fifokit.shared.roster

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fifokit.shared.ui.FifoOrange
import com.fifokit.shared.finance.IosAnnualEarningsScreen
import com.fifokit.shared.finance.IosPayCalculatorScreen
import com.fifokit.shared.finance.IosFinanceStore
import com.fifokit.shared.finance.toRosterDate
import com.fifokit.shared.finance.today
import com.fifokit.shared.finance.IosFinancialGoalScreen
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.TextButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.key
import androidx.compose.ui.viewinterop.UIKitViewController
import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment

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

private enum class IosPayPage { CALCULATOR, ANNUAL_EARNINGS, GOALS }

private enum class IosTab(val label: String) {
    EDIT("Edit"), ROSTER("Roster"), CALENDAR("Calendar"), TOOLS("Pay"), SETTINGS("More")
}

@Composable
internal fun IosAppShell(
    roster: IosRosterSnapshot?,
    transfer: IosRosterData?,
    navigation: IosRosterNavigation,
    actions: IosRosterActions,
    month: String,
    holidayRegions: Set<HolidayRegion>,
    isEditing: Boolean,
    onLeaveEditor: () -> Unit,
    onEditRoster: () -> Unit,
    rosterContent: @Composable () -> Unit
) {
    var tab by remember { mutableStateOf(IosTab.CALENDAR) }
    var payPage by remember { mutableStateOf(IosPayPage.CALCULATOR) }
    var payMenu by remember { mutableStateOf(false) }
    var payVisit by remember { mutableStateOf(0) }
    var settingsVisit by remember { mutableStateOf(0) }
    val finance = remember(actions, navigation) { IosFinanceStore(actions, navigation) }
    fun calendar() {
        navigation.closePage()
        onLeaveEditor()
        tab = IosTab.CALENDAR
    }
    var menu by remember { mutableStateOf(false) }
    val page = navigation.page
    if (payMenu && page != "accept") {
        PayMenu(onClose = { payMenu = false }) { destination ->
            payMenu = false
            navigation.closePage()
            onLeaveEditor()
            payPage = destination
            payVisit++
            tab = IosTab.TOOLS
        }
    }
    androidx.compose.runtime.LaunchedEffect(navigation.payLinkPending) {
        if (navigation.payLinkPending) {
            navigation.consumePayLink()
            calendar()
            menu = false
            payMenu = true
        }
    }
    androidx.compose.runtime.LaunchedEffect(navigation.widgetProPending, navigation.accountBusy) {
        if (navigation.widgetProPending && !navigation.accountBusy) {
            navigation.consumeWidgetPro()
            menu = false
            payMenu = false
            navigation.page = "widgetPro"
        }
    }
    if (menu && page != "accept") {
        RosterMenu(hasRoster = roster != null, onClose = { menu = false }) { action ->
            menu = false
            onLeaveEditor()
            tab = IosTab.CALENDAR
            if (action == "create") { navigation.closePage(); onEditRoster() }
            else navigation.page = action
        }
    }
    androidx.compose.runtime.LaunchedEffect(page) { if (page == "accept") { menu = false; payMenu = false } }

    var showReview by remember { mutableStateOf(false) }
    val viewingCalendar = tab == IosTab.CALENDAR && page == null && !isEditing && roster != null && !menu && !payMenu
    androidx.compose.runtime.LaunchedEffect(viewingCalendar) {
        showReview = viewingCalendar && actions.reviewEligible()
    }
    if (viewingCalendar && showReview) {
        fun answer(accepted: Boolean) { showReview = false; actions.reviewAnswered(accepted) }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { answer(false) },
            title = { Text("Enjoying FIFOKIT?") },
            text = { Text("If FIFOKIT is useful for your roster, would you like to review it on the App Store?") },
            confirmButton = { TextButton(onClick = { answer(true) }) { Text("Review app") } },
            dismissButton = { TextButton(onClick = { answer(false) }) { Text("Not now") } }
        )
    }

    Scaffold(
        bottomBar = {
            if ((roster != null || navigation.signedIn) && page != "accept") {
                val colors = MaterialTheme.colorScheme
                val tabColor = if (colors.surface.luminance() < 0.5f) FifoOrange else Color.Black
                Surface(color = colors.surface, tonalElevation = 0.dp) {
                    Row(
                        Modifier.fillMaxWidth()
                            .windowInsetsPadding(NavigationBarDefaults.windowInsets)
                            .padding(horizontal = 4.dp, vertical = 4.dp)
                            .selectableGroup(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        for (item in IosTab.entries) {
                            val selected = when {
                                payMenu -> item == IosTab.TOOLS
                                menu || page in listOf("share", "received", "export") -> item == IosTab.ROSTER
                                page == "settings" -> item == IosTab.SETTINGS
                                isEditing -> item == IosTab.EDIT
                                else -> tab == item
                            }
                            val alpha = if (navigation.accountBusy) 0.38f else 1f
                            val iconColor = if (item == IosTab.CALENDAR) Color.Black else tabColor
                            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                Column(
                                    Modifier.size(56.dp).clip(CircleShape)
                                        .background(when {
                                            item == IosTab.CALENDAR -> FifoOrange
                                            selected -> colors.primaryContainer
                                            else -> Color.Transparent
                                        })
                                        .then(if (selected) Modifier.border(1.dp, colors.primary, CircleShape) else Modifier)
                                        .selectable(
                                            selected = selected,
                                            enabled = !navigation.accountBusy,
                                            role = Role.Tab,
                                            onClick = {
                                                when (item) {
                                                    IosTab.ROSTER -> { payMenu = false; menu = true }
                                                    IosTab.TOOLS -> { menu = false; payMenu = true }
                                                    IosTab.SETTINGS -> { calendar(); settingsVisit++; navigation.page = "settings" }
                                                    IosTab.EDIT -> {
                                                        navigation.closePage()
                                                        tab = IosTab.CALENDAR
                                                        if (!isEditing) onEditRoster()
                                                    }
                                                    else -> {
                                                        navigation.closePage()
                                                        onLeaveEditor()
                                                        tab = item
                                                    }
                                                }
                                            }
                                        ).padding(4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    CompositionLocalProvider(LocalContentColor provides iconColor.copy(alpha = alpha)) {
                                        if (item == IosTab.EDIT) Icon(editIcon, contentDescription = null, modifier = Modifier.size(22.dp))
                                        else RosterNavIcon(item)
                                    }
                                    if (item != IosTab.CALENDAR) {
                                        Spacer(Modifier.height(2.dp))
                                        Text(item.label, maxLines = 1, fontSize = 11.sp, lineHeight = 13.sp,
                                            color = tabColor.copy(alpha = alpha),
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    ) { padding ->
        if (page != null) {
            key(page, navigation.inviteId, if (page == "settings") settingsVisit else transfer?.key) {
                UIKitViewController(
                    factory = { actions.screen(page, transfer, month, navigation.inviteId) },
                    modifier = Modifier.fillMaxSize().padding(padding)
                )
            }
        } else when (tab) {
            IosTab.EDIT, IosTab.ROSTER, IosTab.CALENDAR -> {
                Box(modifier = Modifier.fillMaxSize().padding(padding)) { rosterContent() }
            }
            IosTab.TOOLS -> Box(Modifier.fillMaxSize().padding(padding)) {
                val schedule = roster?.schedule ?: RosterSchedule()
                val start = roster?.startDate ?: today().toRosterDate()
                key(payVisit, navigation.financeSession) {
                    when (payPage) {
                        IosPayPage.CALCULATOR -> IosPayCalculatorScreen(
                            schedule, start, holidayRegions, finance, onBack = ::calendar
                        )
                        IosPayPage.ANNUAL_EARNINGS -> if (navigation.pro) {
                            IosAnnualEarningsScreen(schedule, start, finance.payInput(), onBack = navigation::openPay)
                        } else {
                            UIKitViewController(
                                factory = { actions.screen("annualEarningsPro", null, month, "") },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        IosPayPage.GOALS -> IosFinancialGoalScreen(
                            finance, navigation.pro, onBack = ::calendar,
                            onProRequested = { calendar(); navigation.page = "financePro" },
                            rosterName = roster?.name,
                            isRosterWorkDay = if (roster == null) null else
                                { date -> schedule.workOn(date.toRosterDate(), start) == true }
                        )
                    }
                }
            }
            IosTab.SETTINGS -> Unit
        }
    }
}

@Composable
private fun PayMenu(onClose: () -> Unit, onSelect: (IosPayPage) -> Unit) {
    ModalBottomSheet(onDismissRequest = onClose) {
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Pay", style = MaterialTheme.typography.titleLarge)
            TextButton(onClick = onClose) { Text("Close") }
        }
        ActionMenuRow("FIFO Pay Calculator", "Calculate pay using your hourly, daily or salary rate.") {
            onSelect(IosPayPage.CALCULATOR)
        }
        HorizontalDivider()
        ActionMenuRow("Annual Earnings · PRO", "Estimate yearly work days, hours and gross earnings.") {
            onSelect(IosPayPage.ANNUAL_EARNINGS)
        }
        HorizontalDivider()
        ActionMenuRow("Financial Goal", "Estimate how long it will take to reach a savings target.") {
            onSelect(IosPayPage.GOALS)
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun RosterMenu(hasRoster: Boolean, onClose: () -> Unit, onAction: (String) -> Unit) {
    ModalBottomSheet(onDismissRequest = onClose) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Roster", style = MaterialTheme.typography.titleLarge)
            TextButton(onClick = onClose) { Text("Close") }
        }
        if (hasRoster) ActionMenuRow("Share roster", "Invite a partner or family member to view the selected roster.") { onAction("share") }
        else ActionMenuRow("Create roster", "Create your own FIFO or shutdown roster.") { onAction("create") }
        HorizontalDivider()
        ActionMenuRow("Shared rosters", "View rosters other people have shared with you.") { onAction("received") }
        if (hasRoster) {
            HorizontalDivider()
            ActionMenuRow("Export roster", "Save or share the selected roster as an image or PDF.") { onAction("export") }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun ActionMenuRow(title: String, description: String, onClick: () -> Unit) {
    val icon = remember(title) {
        val data = when (title) {
            "Financial Goal" -> "M14.4,6l-0.4,-2H5v17h2v-7h5.6l0.4,2h7V6z"
            "FIFO Pay Calculator", "Annual Earnings · PRO" -> "M19,3H5c-1.1,0 -2,0.9 -2,2v14c0,1.1 0.9,2 2,2h14c1.1,0 2,-0.9 2,-2V5c0,-1.1 -0.9,-2 -2,-2z M6,6h12v3H6z M6,11h3v3H6z M11,11h3v3h-3z M16,11h2v7h-2z M6,16h3v2H6z M11,16h3v2h-3z"
            "Share roster" -> "M18,16c-0.79,0 -1.5,0.31 -2.04,0.81L8.91,12.7a3.2,3.2 0,0 0,0 -1.4l7.05,-4.11A3,3 0,1 0,15 5c0,0.24 0.03,0.47 0.09,0.7L8.04,9.81a3,3 0,1 0,0 4.38l7.05,4.11A3,3 0,1 0,18 16z"
            "Shared rosters" -> "M16,11c1.66,0 3,-1.34 3,-3s-1.34,-3 -3,-3 -3,1.34 -3,3 1.34,3 3,3z M8,11c1.66,0 3,-1.34 3,-3S9.66,5 8,5 5,6.34 5,8s1.34,3 3,3z M8,13c-2.33,0 -7,1.17 -7,3.5V19h14v-2.5C15,14.17 10.33,13 8,13z M16,13c-0.29,0 -0.62,0.02 -0.97,0.05C16.2,13.9 17,15.04 17,16.5V19h6v-2.5c0,-2.33 -4.67,-3.5 -7,-3.5z"
            "Export roster" -> "M5,20h14v-2H5v2z M19,9h-4V3H9v6H5l7,7 7,-7z"
            else -> null
        }
        if (data == null) editIcon else ImageVector.Builder(title, 28.dp, 28.dp, 24f, 24f).apply {
            addPath(pathData = PathParser().parsePathString(data).toNodes(), fill = SolidColor(Color.Black))
        }.build()
    }
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(28.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(description, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun RosterNavIcon(item: IosTab) {
    val vector = remember(item) {
        ImageVector.Builder(item.label, 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f) {
                when (item) {
                    IosTab.ROSTER -> { moveTo(2f, 6f); lineTo(9f, 6f); lineTo(11f, 8f); lineTo(22f, 8f); lineTo(22f, 20f); lineTo(2f, 20f); close() }
                    IosTab.CALENDAR -> { moveTo(3f, 5f); lineTo(21f, 5f); lineTo(21f, 21f); lineTo(3f, 21f); close()
                        moveTo(3f, 10f); lineTo(21f, 10f); moveTo(7f, 2f); lineTo(7f, 7f); moveTo(17f, 2f); lineTo(17f, 7f) }
                    IosTab.TOOLS -> { moveTo(16f, 6f); curveTo(7f, 2f, 4f, 11f, 12f, 12f); curveTo(21f, 13f, 17f, 22f, 7f, 17f); moveTo(12f, 2f); lineTo(12f, 22f) }
                    else -> for (y in listOf(5f, 12f, 19f)) { moveTo(3f, y); lineTo(21f, y) }
                }
            }
        }.build()
    }
    Icon(vector, contentDescription = if (item == IosTab.CALENDAR) item.label else null,
        modifier = Modifier.size(if (item == IosTab.CALENDAR) 28.dp else 22.dp))
}
