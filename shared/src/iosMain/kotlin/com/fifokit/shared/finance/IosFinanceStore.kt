@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.serialization.ExperimentalSerializationApi::class)

package com.fifokit.shared.finance

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.fifokit.shared.roster.IosRosterActions
import com.fifokit.shared.roster.IosRosterNavigation
import kotlinx.datetime.*
import kotlinx.serialization.*
import kotlinx.serialization.json.*
import platform.Foundation.*

internal class IosFinanceStore(private val actions: IosRosterActions, private val navigation: IosRosterNavigation) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false; coerceInputValues = true }

    @Composable
    fun payInput(): PayInput = remember(navigation.financeRevision) {
        runCatching { json.decodeFromString<PayInput>(actions.readFinance("payInput")) }.getOrDefault(PayInput())
    }

    @Composable
    fun goals(): List<FinancialGoal> = remember(navigation.financeRevision) {
        json.parseToJsonElement(actions.readFinance("goals")).jsonArray
            .mapNotNull { runCatching { json.decodeFromJsonElement<FinancialGoal>(it) }.getOrNull() }
            .filterNot { it.isDeleted }
            .sortedWith(compareBy<FinancialGoal> { it.id != "primary" }.thenBy { it.createdAt })
    }

    fun savePayInput(input: PayInput) = actions.writeFinance("payInput", json.encodeToString(input))
    fun saveFinancialGoal(goal: FinancialGoal) = actions.writeFinance("goal", json.encodeToString(goal))
    fun deleteFinancialGoal(id: String) = actions.writeFinance("deleteGoal", id)

    fun profile(): PayProfile = runCatching {
        val source = json.parseToJsonElement(actions.readFinance("advancedPayProfile")).jsonObject
        // Android writes empty strings for optional rule selectors.
        val normalized = source.toMutableMap()
        source["rates"]?.jsonArray?.let { rates ->
            normalized["rates"] = JsonArray(rates.map { rate ->
                JsonObject(rate.jsonObject.filterValues { it !is JsonPrimitive || it.content != "" })
            })
        }
        json.decodeFromJsonElement<PayProfile>(JsonObject(normalized))
    }.getOrDefault(PayProfile())

    fun saveProfile(profile: PayProfile) =
        actions.writeFinance("advancedPayProfile", json.encodeToString(profile))
}

internal fun String.finiteNumber(): Double? = toDoubleOrNull()?.takeIf { it.isFinite() }
internal fun today(): LocalDate = Clock.System.todayIn(TimeZone.currentSystemDefault())
internal fun yearLength(year: Int) = LocalDate(year, 1, 1).daysUntil(LocalDate(year + 1, 1, 1))
internal fun monthTitle(month: Int) = LocalDate(2000, month, 1).month.name.lowercase().replaceFirstChar { it.uppercase() }
internal fun LocalDate.goalDate() = "$dayOfMonth ${monthTitle(monthNumber).take(3)} $year"
internal fun LocalDateTime.shiftLabel() =
    "${dayOfMonth.toString().padStart(2, '0')}.${monthNumber.toString().padStart(2, '0')}.$year " +
        "${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}"

internal object FinanceFormatter {
    private val currency = NSNumberFormatter().apply {
        locale = NSLocale(localeIdentifier = "en_AU")
        numberStyle = NSNumberFormatterCurrencyStyle
    }
    fun money(value: Double): String = currency.stringFromNumber(NSNumber(double = value)) ?: value.toString()
}

private val decimals = mutableMapOf<Int, NSNumberFormatter>()
internal fun decimal(value: Double, places: Int): String {
    val formatter = decimals.getOrPut(places) {
        NSNumberFormatter().apply {
            locale = NSLocale(localeIdentifier = "en_AU")
            numberStyle = NSNumberFormatterDecimalStyle
            usesGroupingSeparator = false
            minimumFractionDigits = places.toULong()
            maximumFractionDigits = places.toULong()
        }
    }
    return formatter.stringFromNumber(NSNumber(double = value)) ?: value.toString()
}
