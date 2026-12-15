package de.kontoradar.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

data class StoreSnapshot(
    val contracts: List<ContractItem> = emptyList(),
    val emails: List<EmailMessage> = emptyList(),
    val settings: AppSettings = AppSettings(),
    val dismissedHints: Set<String> = emptySet()
)

/**
 * Speichert alles als JSON-Datei im privaten App-Speicher. Nichts verlässt das Gerät.
 * Eine beschädigte Datei wird beiseitegelegt statt überschrieben.
 */
class KontoRadarStore(context: Context) {
    private val dir = context.applicationContext.filesDir
    private val file = File(dir, "kontoradar.json")

    @Synchronized
    fun load(): StoreSnapshot {
        if (!file.exists()) return StoreSnapshot()
        return try {
            fromJson(JSONObject(file.readText()))
        } catch (e: Exception) {
            file.copyTo(File(dir, "kontoradar-defekt-${System.currentTimeMillis()}.json"), overwrite = true)
            StoreSnapshot()
        }
    }

    @Synchronized
    fun save(snapshot: StoreSnapshot) {
        val tmp = File(dir, "kontoradar.json.tmp")
        tmp.writeText(toJson(snapshot).toString())
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }

    // ---------- Sicherung ----------

    /** Komplette Sicherung als lesbares JSON (für Export in eine Datei). */
    fun exportJson(s: StoreSnapshot): String = toJson(s).apply {
        put("app", "KontoRadar")
        put("exportedAt", LocalDate.now().toString())
    }.toString(2)

    /** Liest eine Sicherungsdatei. Wirft eine Ausnahme, wenn es keine KontoRadar-Sicherung ist. */
    fun parseBackup(text: String): StoreSnapshot {
        val o = JSONObject(text.removePrefix("\uFEFF"))
        if (!o.has("contracts") || o.optString("app", "KontoRadar") != "KontoRadar") {
            throw IllegalArgumentException("Das ist keine KontoRadar-Sicherung.")
        }
        return fromJson(o)
    }

    // ---------- JSON ----------

    private fun toJson(s: StoreSnapshot) = JSONObject().apply {
        put("version", 2)
        put("contracts", JSONArray().apply { s.contracts.forEach { put(contractToJson(it)) } })
        put("emails", JSONArray().apply { s.emails.forEach { put(mailToJson(it)) } })
        put("settings", JSONObject().apply {
            put("senderName", s.settings.senderName)
            put("senderAddress", s.settings.senderAddress)
            put("senderEmail", s.settings.senderEmail)
            put("hourlyRateEuro", s.settings.hourlyRateEuro)
            put("reminderLeadDays", s.settings.reminderLeadDays)
            put("remindersEnabled", s.settings.remindersEnabled)
            put("askedNotificationPermission", s.settings.askedNotificationPermission)
            putOpt("lastBackupDate", s.settings.lastBackupDate?.toString())
        })
        put("dismissedHints", JSONArray().apply { s.dismissedHints.forEach { put(it) } })
    }

    private fun fromJson(o: JSONObject): StoreSnapshot {
        val contracts = o.optJSONArray("contracts")?.let { arr ->
            (0 until arr.length()).mapNotNull { i -> runCatching { contractFromJson(arr.getJSONObject(i)) }.getOrNull() }
        }.orEmpty()
        val emails = o.optJSONArray("emails")?.let { arr ->
            (0 until arr.length()).mapNotNull { i -> runCatching { mailFromJson(arr.getJSONObject(i)) }.getOrNull() }
        }.orEmpty()
        val st = o.optJSONObject("settings") ?: JSONObject()
        val defaults = AppSettings()
        val settings = AppSettings(
            senderName = st.optString("senderName", ""),
            senderAddress = st.optString("senderAddress", ""),
            senderEmail = st.optString("senderEmail", ""),
            hourlyRateEuro = st.optDouble("hourlyRateEuro", defaults.hourlyRateEuro),
            reminderLeadDays = st.optInt("reminderLeadDays", defaults.reminderLeadDays),
            remindersEnabled = st.optBoolean("remindersEnabled", true),
            askedNotificationPermission = st.optBoolean("askedNotificationPermission", false),
            lastBackupDate = st.optDateOrNull("lastBackupDate")
        )
        val dismissed = o.optJSONArray("dismissedHints")?.let { arr ->
            (0 until arr.length()).map { arr.getString(it) }.toSet()
        }.orEmpty()
        return StoreSnapshot(contracts, emails, settings, dismissed)
    }

    private fun contractToJson(c: ContractItem) = JSONObject().apply {
        put("id", c.id)
        put("name", c.name)
        put("provider", c.provider)
        put("recipientEmail", c.recipientEmail)
        put("ccEmail", c.ccEmail)
        put("category", c.category)
        put("amount", c.amount)
        put("cycle", c.cycle.name)
        putOpt("previousAmount", c.previousAmount)
        putOpt("startDate", c.startDate?.toString())
        put("minTermMonths", c.minTermMonths)
        put("renewalMonths", c.renewalMonths)
        put("noticeValue", c.noticeValue)
        put("noticeUnit", c.noticeUnit.name)
        put("cancelAnytime", c.cancelAnytime)
        put("contractNumber", c.contractNumber)
        put("rarelyUsed", c.rarelyUsed)
        put("sourceTag", c.sourceTag)
        put("status", c.status.name)
        putOpt("sentDate", c.sentDate?.toString())
        putOpt("confirmedDate", c.confirmedDate?.toString())
        put("note", c.note)
    }

    private fun contractFromJson(o: JSONObject) = ContractItem(
        id = o.getString("id"),
        name = o.getString("name"),
        provider = o.optString("provider", ""),
        recipientEmail = o.optString("recipientEmail", ""),
        ccEmail = o.optString("ccEmail", ""),
        category = o.optString("category", Categories.all.first()),
        amount = o.optDouble("amount", 0.0),
        cycle = enumOr(o.optString("cycle"), BillingCycle.MONTHLY),
        previousAmount = o.optDoubleOrNull("previousAmount"),
        startDate = o.optDateOrNull("startDate"),
        minTermMonths = o.optInt("minTermMonths", 0),
        renewalMonths = o.optInt("renewalMonths", 1),
        noticeValue = o.optInt("noticeValue", 1),
        noticeUnit = enumOr(o.optString("noticeUnit"), NoticeUnit.MONTHS),
        cancelAnytime = o.optBoolean("cancelAnytime", false),
        contractNumber = o.optString("contractNumber", ""),
        rarelyUsed = o.optBoolean("rarelyUsed", false),
        sourceTag = o.optString("sourceTag", "Von Hand"),
        status = enumOr(o.optString("status"), ContractStatus.ACTIVE),
        sentDate = o.optDateOrNull("sentDate"),
        confirmedDate = o.optDateOrNull("confirmedDate"),
        note = o.optString("note", "")
    )

    private fun mailToJson(m: EmailMessage) = JSONObject().apply {
        put("id", m.id)
        putOpt("contractId", m.contractId)
        put("contractName", m.contractName)
        put("toAddress", m.toAddress)
        put("ccAddress", m.ccAddress)
        put("subject", m.subject)
        put("body", m.body)
        put("folder", m.folder.name)
        put("date", m.date.toString())
        put("deliveryMode", m.deliveryMode)
    }

    private fun mailFromJson(o: JSONObject) = EmailMessage(
        id = o.getString("id"),
        contractId = if (o.isNull("contractId")) null else o.optString("contractId"),
        contractName = o.optString("contractName", ""),
        toAddress = o.optString("toAddress", ""),
        ccAddress = o.optString("ccAddress", ""),
        subject = o.optString("subject", ""),
        body = o.optString("body", ""),
        folder = enumOr(o.optString("folder"), MailFolder.SENT),
        date = o.optDateOrNull("date") ?: LocalDate.now(),
        deliveryMode = o.optString("deliveryMode", "")
    )

    private inline fun <reified T : Enum<T>> enumOr(name: String?, default: T): T =
        runCatching { enumValueOf<T>(name ?: "") }.getOrDefault(default)

    private fun JSONObject.optDoubleOrNull(key: String): Double? =
        if (!has(key) || isNull(key)) null else optDouble(key).takeIf { !it.isNaN() }

    private fun JSONObject.optDateOrNull(key: String): LocalDate? =
        if (!has(key) || isNull(key)) null else runCatching { LocalDate.parse(getString(key)) }.getOrNull()
}
