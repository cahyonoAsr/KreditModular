package com.bukukredit.bukukredit.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import com.bukukredit.bukukredit.data.model.AppOperatingMode
import com.bukukredit.bukukredit.data.model.CreditContract
import com.bukukredit.bukukredit.data.model.DueUrgency
import com.bukukredit.bukukredit.data.model.InstallmentFrequency
import com.bukukredit.bukukredit.ui.LedgerWorkspaceData
import com.bukukredit.bukukredit.ui.screens.PaymentWidgetPeriodFilter
import com.bukukredit.bukukredit.ui.screens.isCreditPaidOff
import org.json.JSONArray
import org.json.JSONObject

data class HomeWidgetCreditRow(
    val creditId: String,
    val customerName: String,
    val productName: String,
    val paidInstallments: Long,
    val totalInstallments: Long,
    val dueNowAmount: Long,
    val remainingBalance: Long,
    val frequency: InstallmentFrequency,
    val urgency: DueUrgency,
    val progressPercent: Int
)

data class HomeWidgetSnapshot(
    val isHutangMode: Boolean = false,
    val totalOutstandingReceivables: Long = 0L,
    val hideBalances: Boolean = false,
    val updatedAtMillis: Long = 0L,
    val items: List<HomeWidgetCreditRow> = emptyList()
)

/**
 * Persistent local snapshot bridge between the in-app LedgerWorkspaceData and the Android Home
 * Screen Payment Widget. Uses lightweight JSON in SharedPreferences so the widget renders
 * immediately on boot, launcher redraws, and offline sessions without waking Firestore.
 */
object HomePaymentWidgetStore {
    private const val PREFS_NAME = "bukukredit_home_payment_widget_v1"
    private const val KEY_SNAPSHOT_JSON = "snapshot_json"
    private const val KEY_SNAPSHOT_FINGERPRINT = "snapshot_fingerprint"
    private const val KEY_PERIOD_PREFIX = "period_widget_"
    private const val MAX_WIDGET_ITEMS = 120

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadPeriod(context: Context, appWidgetId: Int): PaymentWidgetPeriodFilter {
        val raw = prefs(context).getString("$KEY_PERIOD_PREFIX$appWidgetId", null)
        return PaymentWidgetPeriodFilter.fromRaw(raw)
    }

    fun savePeriod(context: Context, appWidgetId: Int, period: PaymentWidgetPeriodFilter) {
        prefs(context).edit()
            .putString("$KEY_PERIOD_PREFIX$appWidgetId", period.name)
            .apply()
    }

    fun cyclePeriod(context: Context, appWidgetId: Int): PaymentWidgetPeriodFilter {
        val current = loadPeriod(context, appWidgetId)
        val entries = PaymentWidgetPeriodFilter.entries
        val next = entries[(entries.indexOf(current) + 1) % entries.size]
        savePeriod(context, appWidgetId, next)
        return next
    }

    fun clearWidgetConfig(context: Context, appWidgetId: Int) {
        prefs(context).edit().remove("$KEY_PERIOD_PREFIX$appWidgetId").apply()
    }

    fun buildSnapshot(
        data: LedgerWorkspaceData,
        hideBalances: Boolean,
        nowMillis: Long = System.currentTimeMillis()
    ): HomeWidgetSnapshot = buildSnapshotFromCredits(
        credits = data.credits,
        isHutangMode = data.appMode == AppOperatingMode.HUTANG_PIUTANG,
        totalOutstandingReceivables = data.totalOutstandingReceivables,
        hideBalances = hideBalances,
        nowMillis = nowMillis
    )

    fun buildSnapshotFromCredits(
        credits: List<CreditContract>,
        isHutangMode: Boolean,
        totalOutstandingReceivables: Long,
        hideBalances: Boolean,
        nowMillis: Long = System.currentTimeMillis()
    ): HomeWidgetSnapshot {
        val unpaidRows = credits
            .asSequence()
            .filter { !isCreditPaidOff(it) }
            .map { credit ->
                val dueNow = credit.installmentAmount
                    .coerceAtMost(credit.remainingBalance)
                    .coerceAtLeast(0L)
                val urgency = credit.dueUrgency(nowMillis)
                HomeWidgetCreditRow(
                    creditId = credit.id,
                    customerName = credit.customerName.ifBlank { "Tanpa Nama" },
                    productName = credit.productName,
                    paidInstallments = credit.paidInstallments,
                    totalInstallments = credit.totalInstallments,
                    dueNowAmount = dueNow,
                    remainingBalance = credit.remainingBalance.coerceAtLeast(0L),
                    frequency = credit.frequencyEnum(),
                    urgency = urgency,
                    progressPercent = (credit.progressFraction() * 100f).toInt().coerceIn(0, 100)
                ) to credit
            }
            .sortedWith(
                compareBy<Pair<HomeWidgetCreditRow, CreditContract>>(
                    { urgencyRank(it.first.urgency) },
                    { if (it.second.nextDueDateMillis > 0L) it.second.nextDueDateMillis else Long.MAX_VALUE },
                    { it.first.customerName.lowercase() }
                )
            )
            .take(MAX_WIDGET_ITEMS)
            .map { it.first }
            .toList()

        return HomeWidgetSnapshot(
            isHutangMode = isHutangMode,
            totalOutstandingReceivables = totalOutstandingReceivables.coerceAtLeast(0L),
            hideBalances = hideBalances,
            updatedAtMillis = nowMillis,
            items = unpaidRows
        )
    }

    fun filterRows(
        snapshot: HomeWidgetSnapshot,
        period: PaymentWidgetPeriodFilter
    ): List<HomeWidgetCreditRow> = when (period) {
        PaymentWidgetPeriodFilter.ALL -> snapshot.items
        PaymentWidgetPeriodFilter.DAILY -> snapshot.items.filter { it.frequency == InstallmentFrequency.DAILY }
        PaymentWidgetPeriodFilter.WEEKLY -> snapshot.items.filter { it.frequency == InstallmentFrequency.WEEKLY }
        PaymentWidgetPeriodFilter.MONTHLY -> snapshot.items.filter { it.frequency == InstallmentFrequency.MONTHLY }
    }

    fun syncFromWorkspaceData(
        context: Context,
        data: LedgerWorkspaceData,
        hideBalances: Boolean
    ) {
        val snapshot = buildSnapshot(data, hideBalances)
        val fingerprint = computeFingerprint(snapshot)
        val p = prefs(context)
        val previousFingerprint = p.getString(KEY_SNAPSHOT_FINGERPRINT, null)
        if (previousFingerprint == fingerprint) return

        val serialized = serializeSnapshot(snapshot)
        p.edit()
            .putString(KEY_SNAPSHOT_JSON, serialized)
            .putString(KEY_SNAPSHOT_FINGERPRINT, fingerprint)
            .apply()

        HomePaymentWidgetProvider.requestRefreshAll(context)
    }

    fun saveSnapshotForTest(context: Context, snapshot: HomeWidgetSnapshot) {
        prefs(context).edit()
            .putString(KEY_SNAPSHOT_JSON, serializeSnapshot(snapshot))
            .putString(KEY_SNAPSHOT_FINGERPRINT, computeFingerprint(snapshot))
            .apply()
    }

    fun loadSnapshot(context: Context): HomeWidgetSnapshot {
        val raw = prefs(context).getString(KEY_SNAPSHOT_JSON, null) ?: return HomeWidgetSnapshot()
        return deserializeSnapshot(raw)
    }

    fun requestPinWidget(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        return runCatching {
            val manager = AppWidgetManager.getInstance(context)
            val provider = ComponentName(context, HomePaymentWidgetProvider::class.java)
            if (manager.isRequestPinAppWidgetSupported) {
                manager.requestPinAppWidget(provider, null, null)
            } else {
                false
            }
        }.getOrDefault(false)
    }

    internal fun serializeSnapshot(snapshot: HomeWidgetSnapshot): String {
        val root = JSONObject().apply {
            put("isHutangMode", snapshot.isHutangMode)
            put("totalOutstandingReceivables", snapshot.totalOutstandingReceivables)
            put("hideBalances", snapshot.hideBalances)
            put("updatedAtMillis", snapshot.updatedAtMillis)
            val arr = JSONArray()
            snapshot.items.forEach { row ->
                arr.put(
                    JSONObject().apply {
                        put("id", row.creditId)
                        put("name", row.customerName)
                        put("prod", row.productName)
                        put("paid", row.paidInstallments)
                        put("total", row.totalInstallments)
                        put("due", row.dueNowAmount)
                        put("rem", row.remainingBalance)
                        put("freq", row.frequency.name)
                        put("urg", row.urgency.name)
                        put("pct", row.progressPercent)
                    }
                )
            }
            put("items", arr)
        }
        return root.toString()
    }

    internal fun deserializeSnapshot(raw: String): HomeWidgetSnapshot {
        return runCatching {
            val root = JSONObject(raw)
            val arr = root.optJSONArray("items") ?: JSONArray()
            val rows = buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val freq = runCatching {
                        InstallmentFrequency.valueOf(obj.optString("freq", InstallmentFrequency.DAILY.name))
                    }.getOrDefault(InstallmentFrequency.DAILY)
                    val urg = runCatching {
                        DueUrgency.valueOf(obj.optString("urg", DueUrgency.UPCOMING.name))
                    }.getOrDefault(DueUrgency.UPCOMING)
                    add(
                        HomeWidgetCreditRow(
                            creditId = obj.optString("id"),
                            customerName = obj.optString("name", "Tanpa Nama"),
                            productName = obj.optString("prod", ""),
                            paidInstallments = obj.optLong("paid", 0L),
                            totalInstallments = obj.optLong("total", 0L),
                            dueNowAmount = obj.optLong("due", 0L),
                            remainingBalance = obj.optLong("rem", 0L),
                            frequency = freq,
                            urgency = urg,
                            progressPercent = obj.optInt("pct", 0).coerceIn(0, 100)
                        )
                    )
                }
            }
            HomeWidgetSnapshot(
                isHutangMode = root.optBoolean("isHutangMode", false),
                totalOutstandingReceivables = root.optLong("totalOutstandingReceivables", 0L),
                hideBalances = root.optBoolean("hideBalances", false),
                updatedAtMillis = root.optLong("updatedAtMillis", 0L),
                items = rows
            )
        }.getOrDefault(HomeWidgetSnapshot())
    }

    private fun computeFingerprint(snapshot: HomeWidgetSnapshot): String {
        val sb = StringBuilder()
        sb.append(snapshot.isHutangMode).append('|')
            .append(snapshot.totalOutstandingReceivables).append('|')
            .append(snapshot.hideBalances).append('|')
            .append(snapshot.items.size)
        snapshot.items.forEach { row ->
            sb.append(';')
                .append(row.creditId).append(':')
                .append(row.customerName).append(':')
                .append(row.paidInstallments).append('/')
                .append(row.totalInstallments).append(':')
                .append(row.dueNowAmount).append(':')
                .append(row.remainingBalance).append(':')
                .append(row.frequency.ordinal).append(':')
                .append(row.urgency.ordinal)
        }
        return sb.toString()
    }

    private fun urgencyRank(urgency: DueUrgency): Int = when (urgency) {
        DueUrgency.OVERDUE -> 0
        DueUrgency.DUE_TODAY -> 1
        DueUrgency.DUE_SOON -> 2
        DueUrgency.UPCOMING -> 3
        DueUrgency.PAID_OFF -> 4
    }
}
