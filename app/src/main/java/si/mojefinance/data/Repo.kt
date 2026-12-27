package si.mojefinance.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import si.mojefinance.notif.Notifier
import java.time.LocalDate

/** Vsa logika med telefonom in tabelo na Google Drivu. */
object Repo {
    const val FOLDER = "Moje Finance"
    fun fileName(year: Int) = "Moje Finance $year"

    // Položaji v predlogi (glej predloga.xlsx)
    private const val FIRST_ROW = 3
    private const val LAST_ROW = 302
    private const val RULES_FIRST = 4
    private const val RULES_LAST = 503

    /** Obsegi, ki se ob novem letu prenesejo iz lanske datoteke. */
    private val CARRY_OVER = listOf(
        "Nastavitve!A4:O503",
        "Fiksni!A5:I34",
        "Načrt!B8:B27",
        "Načrt!B33:B42",
        "Načrt!A57:I64",
        "Projekti!A5:E24",
    )

    sealed class SyncResult {
        object Ok : SyncResult()
        object NeedsAuth : SyncResult()
        data class Error(val message: String) : SyncResult()
    }

    private val mutex = Mutex()

    // ------------------------------------------------------------------
    // Javne funkcije
    // ------------------------------------------------------------------

    /** Shrani vnos na telefon in ga poskusi takoj poslati v tabelo. */
    suspend fun addEntry(ctx: Context, e: Entry, notify: Boolean = true): SyncResult {
        Store.enqueue(e)
        return sync(ctx, refresh = false, notify = notify)
    }

    /**
     * Pripravi mapo in letno datoteko, pošlje čakajoče vnose, zapiše pravila
     * trgovcev, doda fiksne stroške in osveži kategorije.
     */
    suspend fun sync(ctx: Context, refresh: Boolean = true, notify: Boolean = true): SyncResult =
        withContext(Dispatchers.IO) {
        mutex.withLock {
            val token = GoogleAuth.silentToken(ctx)
            if (token == null) {
                if (notify) Notifier.needsLogin(ctx)
                return@withLock SyncResult.NeedsAuth
            }
            try {
                runSync(ctx, GoogleApi(token), refresh)
                Store.lastError = null
                SyncResult.Ok
            } catch (e: ApiError) {
                if (e.code == 401) {
                    GoogleAuth.invalidate(ctx, token)
                    val again = GoogleAuth.silentToken(ctx) ?: return@withLock SyncResult.NeedsAuth
                    try {
                        runSync(ctx, GoogleApi(again), refresh)
                        Store.lastError = null
                        SyncResult.Ok
                    } catch (e2: Exception) {
                        fail(e2)
                    }
                } else if (e.code == 404) {
                    // Datoteko ali mapo je nekdo izbrisal: ustvari znova.
                    Store.fileId = null
                    Store.folderId = null
                    try {
                        runSync(ctx, GoogleApi(token), refresh)
                        SyncResult.Ok
                    } catch (e2: Exception) {
                        fail(e2)
                    }
                } else fail(e)
            } catch (e: Exception) {
                fail(e)
            }
        }
    }

    private fun fail(e: Exception): SyncResult {
        val msg = when (e) {
            is java.net.UnknownHostException, is java.net.SocketTimeoutException, is java.net.ConnectException ->
                "Ni internetne povezave. Vnosi so shranjeni na telefonu in bodo poslani pozneje."
            else -> e.message ?: e.javaClass.simpleName
        }
        Store.lastError = msg
        return SyncResult.Error(msg)
    }

    /** Plačilo iz obvestila: znan trgovec gre takoj v tabelo, neznan čaka na kategorijo. */
    suspend fun handlePayment(ctx: Context, merchant: String, amount: Double, source: String) {
        val rule = Store.ruleFor(merchant)
        val today = LocalDate.now().toEpochDay()
        if (rule != null && Store.autoSaveKnown) {
            val e = Entry(
                type = EntryType.ODHODEK, name = merchant, amount = amount, dateEpochDay = today,
                category = rule, payment = "Kartica", comment = "Samodejno ($source)",
            )
            Notifier.saved(ctx, merchant, amount, rule)
            addEntry(ctx, e)
        } else {
            val p = PendingPayment(merchant = merchant, amount = amount, dateEpochDay = today, source = source)
            Store.addPending(p)
            Notifier.categorize(ctx, p)
        }
    }

    /** Razvrstitev čakajočega plačila. */
    suspend fun categorize(
        ctx: Context, p: PendingPayment, name: String, category: String, remember: Boolean, project: String,
        notify: Boolean = false,
    ): SyncResult {
        if (remember) Store.setRule(p.merchant, category)
        Store.removePending(p.id)
        Notifier.cancelFor(ctx, p.id)
        val e = Entry(
            type = EntryType.ODHODEK, name = name.ifBlank { p.merchant }, amount = p.amount,
            dateEpochDay = p.dateEpochDay, category = category, payment = "Kartica",
            comment = "Iz obvestila (${p.source})", project = project,
        )
        return addEntry(ctx, e, notify)
    }

    // ------------------------------------------------------------------
    // Notranje
    // ------------------------------------------------------------------

    private fun runSync(ctx: Context, api: GoogleApi, refresh: Boolean) {
        if (Store.accountEmail == null) Store.accountEmail = api.userEmail()
        val fileId = ensureYearFile(ctx, api)
        flushQueue(ctx, api, fileId)
        writeRules(api, fileId)
        val today = LocalDate.now().toEpochDay()
        if (Store.lastFixedCheck != today) {
            applyFixed(api, fileId)
            flushQueue(ctx, api, fileId)
            Store.lastFixedCheck = today
        }
        if (refresh || Store.projects.isEmpty()) refreshLists(api, fileId)
    }

    private fun ensureFolder(api: GoogleApi): String {
        Store.folderId?.let { return it }
        val id = api.findFolder(FOLDER) ?: api.createFolder(FOLDER)
        Store.folderId = id
        return id
    }

    /** Letna datoteka za tekoče leto; ob novem letu jo ustvari in prenese nastavitve. */
    private fun ensureYearFile(ctx: Context, api: GoogleApi): String {
        val year = LocalDate.now().year
        val current = Store.fileId
        if (current != null && Store.fileYear == year) return current
        val folder = ensureFolder(api)
        val existing = api.findSpreadsheet(fileName(year), folder)
        val id = existing ?: createYearFile(ctx, api, folder, year, previous = current.takeIf { Store.fileYear == year - 1 })
        Store.fileId = id
        Store.fileYear = year
        refreshLists(api, id)
        return id
    }

    private fun createYearFile(ctx: Context, api: GoogleApi, folder: String, year: Int, previous: String?): String {
        val bytes = ctx.assets.open("predloga.xlsx").use { it.readBytes() }
        val id = api.uploadAsSpreadsheet(fileName(year), folder, bytes)
        api.update(id, "Povzetek!B2", JSONArray().put(JSONArray().put(year)))
        val prev = previous ?: api.findSpreadsheet(fileName(year - 1), folder)
        if (prev != null) {
            try {
                val values = api.batchGet(prev, CARRY_OVER, render = "FORMULA")
                val data = CARRY_OVER.zip(values).filter { it.second.length() > 0 }
                if (data.isNotEmpty()) {
                    api.batchClear(id, data.map { it.first })
                    api.batchUpdate(id, data, input = "USER_ENTERED")
                }
            } catch (_: Exception) {
                // Prenos ni nujen; nova datoteka deluje tudi brez njega.
            }
        }
        return id
    }

    /** Pravilna datoteka za leto vnosa (npr. vnos za nazaj v lanskem decembru). */
    private fun fileForYear(api: GoogleApi, year: Int, currentId: String): String {
        if (year == Store.fileYear) return currentId
        val folder = ensureFolder(api)
        return api.findSpreadsheet(fileName(year), folder) ?: currentId
    }

    private fun flushQueue(ctx: Context, api: GoogleApi, fileId: String) {
        for (e in Store.queue) {
            val target = fileForYear(api, e.date.year, fileId)
            writeEntry(api, target, e)
            Store.removeFromQueue(e.id)
        }
    }

    private fun serial(epochDay: Long): Long = epochDay + 25569L

    private fun nextRow(api: GoogleApi, fileId: String, month: String, firstCol: String, secondCol: String): Int {
        val rows = api.get(fileId, "$month!$firstCol$FIRST_ROW:$secondCol$LAST_ROW")
        var last = -1
        for (i in 0 until rows.length()) {
            val r = rows.optJSONArray(i) ?: continue
            val filled = (0 until r.length()).any { r.opt(it)?.toString()?.isNotBlank() == true }
            if (filled) last = i
        }
        val row = FIRST_ROW + last + 1
        if (row > LAST_ROW) throw IllegalStateException("List $month je poln (več kot ${LAST_ROW - FIRST_ROW + 1} vnosov).")
        return row
    }

    private fun writeEntry(api: GoogleApi, fileId: String, e: Entry) {
        val month = MONTHS[e.date.monthValue - 1]
        if (e.type == EntryType.ODHODEK) {
            val r = nextRow(api, fileId, month, "A", "B")
            val values = JSONArray().put(
                JSONArray().put(e.name).put(e.amount).put(serial(e.dateEpochDay)).put(e.category)
                    .put(e.subcategory).put(e.payment).put(e.comment).put(e.project)
            )
            api.update(fileId, "$month!A$r:H$r", values)
        } else {
            val r = nextRow(api, fileId, month, "I", "J")
            val values = JSONArray().put(
                JSONArray().put(e.name).put(e.amount).put(serial(e.dateEpochDay)).put(e.category)
                    .put(e.subcategory).put(e.payment).put(e.comment).put(e.status)
            )
            api.update(fileId, "$month!I$r:P$r", values)
        }
    }

    private fun writeRules(api: GoogleApi, fileId: String) {
        val toWrite = Store.rulesToWrite
        if (toWrite.isEmpty()) return
        val rows = api.get(fileId, "Nastavitve!N$RULES_FIRST:O$RULES_LAST")
        val existing = mutableMapOf<String, Int>()
        var lastFilled = -1
        for (i in 0 until rows.length()) {
            val name = rows.optJSONArray(i)?.optString(0).orEmpty()
            if (name.isNotBlank()) {
                existing[Store.normalizeMerchant(name)] = RULES_FIRST + i
                lastFilled = i
            }
        }
        var next = RULES_FIRST + lastFilled + 1
        val data = mutableListOf<Pair<String, JSONArray>>()
        for ((merchant, category) in toWrite) {
            val row = existing[Store.normalizeMerchant(merchant)] ?: next++
            if (row > RULES_LAST) break
            data += "Nastavitve!N$row:O$row" to JSONArray().put(JSONArray().put(merchant).put(category))
        }
        api.batchUpdate(fileId, data, input = "RAW")
        Store.rulesToWrite = emptyMap()
    }

    /** Aktivni fiksni stroški in prihodki se enkrat na mesec dodajo v mesečni list. */
    private fun applyFixed(api: GoogleApi, fileId: String) {
        val today = LocalDate.now()
        val month = MONTHS[today.monthValue - 1]
        val fixed = api.get(fileId, "Fiksni!A5:I34")
        if (fixed.length() == 0) return
        val monthData = api.batchGet(fileId, listOf("$month!A3:H302", "$month!I3:P302"))
        fun alreadyThere(rows: JSONArray, name: String): Boolean = (0 until rows.length()).any { i ->
            val r = rows.optJSONArray(i) ?: return@any false
            r.optString(0).trim().equals(name.trim(), ignoreCase = true) && r.optString(6).contains("Fiksni")
        }
        for (i in 0 until fixed.length()) {
            val r = fixed.optJSONArray(i) ?: continue
            val name = r.optString(0).trim()
            val type = r.optString(1)
            val amount = r.opt(2)?.toString()?.let { parseAmount(it) } ?: continue
            val active = r.optString(7).equals("Da", ignoreCase = true)
            if (name.isEmpty() || amount <= 0 || !active) continue
            val day = (r.opt(5)?.toString()?.toDoubleOrNull()?.toInt() ?: 1).coerceIn(1, today.lengthOfMonth())
            if (today.dayOfMonth < day) continue
            val isIncome = type.equals("Prihodek", ignoreCase = true)
            val rows = if (isIncome) monthData[1] else monthData[0]
            if (alreadyThere(rows, name)) continue
            if (Store.queue.any { it.name.equals(name, true) && it.comment.contains("Fiksni") && it.date.monthValue == today.monthValue }) continue
            Store.enqueue(
                Entry(
                    type = if (isIncome) EntryType.PRIHODEK else EntryType.ODHODEK,
                    name = name, amount = amount, dateEpochDay = today.withDayOfMonth(day).toEpochDay(),
                    category = r.optString(3), subcategory = r.optString(4), payment = r.optString(6),
                    comment = "Fiksni",
                )
            )
        }
    }

    private fun refreshLists(api: GoogleApi, fileId: String) {
        val v = api.batchGet(
            fileId,
            listOf(
                "Nastavitve!A4:A23", "Nastavitve!D4:D13", "Nastavitve!G4:G8",
                "Nastavitve!N$RULES_FIRST:O$RULES_LAST", "Projekti!A5:A24",
            ),
        )
        fun col(a: JSONArray) = (0 until a.length()).mapNotNull { a.optJSONArray(it)?.optString(0)?.trim() }
            .filter { it.isNotEmpty() }
        col(v[0]).takeIf { it.isNotEmpty() }?.let { Store.expenseCategories = it }
        col(v[1]).takeIf { it.isNotEmpty() }?.let { Store.incomeCategories = it }
        col(v[2]).takeIf { it.isNotEmpty() }?.let { Store.paymentMethods = it }
        Store.projects = col(v[4])
        val sheetRules = mutableMapOf<String, String>()
        for (i in 0 until v[3].length()) {
            val r = v[3].optJSONArray(i) ?: continue
            val m = r.optString(0).trim()
            val c = r.optString(1).trim()
            if (m.isNotEmpty() && c.isNotEmpty()) sheetRules[m] = c
        }
        Store.rules = sheetRules + Store.rulesToWrite
    }
}
