package si.mojefinance.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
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
    private const val EXPENSE_RANGE = "Nastavitve!A4:C23"
    private const val INCOME_RANGE = "Nastavitve!D4:F13"
    private const val PAYMENTS_RANGE = "Nastavitve!G4:G8"
    private const val RULES_RANGE = "Nastavitve!N4:O503"
    private const val PROJECTS_RANGE = "Projekti!A5:E24"
    private const val FIXED_RANGE = "Fiksni!A5:K34"

    /** Obsegi, ki se ob novem letu prenesejo iz lanske datoteke. */
    private val CARRY_OVER = listOf(
        "Nastavitve!A4:O503",
        "Fiksni!A5:K34",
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
        ensureSchema(api, fileId)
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
                ensureSchema(api, prev)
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
        val fixed = api.get(fileId, FIXED_RANGE)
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
            val period = FixedDef(name, false, amount, "", from = r.optString(8), to = r.optString(9))
            if (!period.appliesIn(today.monthValue)) continue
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
                EXPENSE_RANGE, INCOME_RANGE, PAYMENTS_RANGE,
                "Nastavitve!N$RULES_FIRST:O$RULES_LAST", "Projekti!A5:A24",
            ),
        )
        fun col(a: JSONArray) = (0 until a.length()).mapNotNull { a.optJSONArray(it)?.optString(0)?.trim() }
            .filter { it.isNotEmpty() }
        val exp = categories(v[0])
        val inc = categories(v[1])
        if (exp.isNotEmpty()) {
            Store.expenseCategories = exp.map { it.name }
            Store.setCategoryMeta(false, exp)
        }
        if (inc.isNotEmpty()) {
            Store.incomeCategories = inc.map { it.name }
            Store.setCategoryMeta(true, inc)
        }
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

    // ------------------------------------------------------------------
    // Nadgradnja starejših tabel (v1.0 -> v1.1)
    // ------------------------------------------------------------------

    private val schemaChecked = mutableSetOf<String>()

    /** Starejši tabeli doda stolpca Od/Do na listu Fiksni in stolpca Ikona na listu Nastavitve. */
    private fun ensureSchema(api: GoogleApi, fileId: String) {
        if (fileId in schemaChecked) return
        val v = api.batchGet(fileId, listOf("Fiksni!I4", "Nastavitve!C3", "Nastavitve!F3"))
        val hasPeriod = v[0].optJSONArray(0)?.optString(0).orEmpty().trim().equals("Od", true)
        if (!hasPeriod) {
            val ids = api.sheetIds(fileId)
            val fixedId = ids["Fiksni"]
            if (fixedId != null) {
                val req = JSONArray()
                req.put(JSONObject().put("insertDimension", JSONObject()
                    .put("range", JSONObject().put("sheetId", fixedId).put("dimension", "COLUMNS")
                        .put("startIndex", 8).put("endIndex", 10))
                    .put("inheritFromBefore", true)))
                req.put(JSONObject().put("setDataValidation", JSONObject()
                    .put("range", JSONObject().put("sheetId", fixedId).put("startRowIndex", 4).put("endRowIndex", 34)
                        .put("startColumnIndex", 8).put("endColumnIndex", 10))
                    .put("rule", JSONObject()
                        .put("condition", JSONObject().put("type", "ONE_OF_RANGE")
                            .put("values", JSONArray().put(JSONObject().put("userEnteredValue", "=Nastavitve!\$L\$4:\$L\$15"))))
                        .put("showCustomUi", true).put("strict", false))))
                api.spreadsheetBatchUpdate(fileId, req)
                api.update(fileId, "Fiksni!I4:J4", JSONArray().put(JSONArray().put("Od").put("Do")))
            }
        }
        val data = mutableListOf<Pair<String, JSONArray>>()
        if (v[1].length() == 0) data += "Nastavitve!C3" to JSONArray().put(JSONArray().put("Ikona"))
        if (v[2].length() == 0) data += "Nastavitve!F3" to JSONArray().put(JSONArray().put("Ikona"))
        api.batchUpdate(fileId, data, input = "RAW")
        schemaChecked += fileId
    }

    private fun categories(a: JSONArray): List<CategoryDef> = (0 until a.length()).mapNotNull { i ->
        val r = a.optJSONArray(i) ?: return@mapNotNull null
        val name = r.optString(0).trim()
        if (name.isEmpty()) null else CategoryDef(name, splitSubs(r.optString(1)), r.optString(2).trim())
    }

    // ------------------------------------------------------------------
    // Urejanje nastavitev iz aplikacije
    // ------------------------------------------------------------------

    class OpResult<T>(val value: T?, val error: String?)

    private suspend fun <T> op(ctx: Context, block: (GoogleApi, String) -> T): OpResult<T> =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val token = GoogleAuth.silentToken(ctx)
                    ?: return@withLock OpResult<T>(null, "Potrebna je ponovna prijava z Googlom.")
                try {
                    val api = GoogleApi(token)
                    val id = ensureYearFile(ctx, api)
                    ensureSchema(api, id)
                    OpResult(block(api, id), null)
                } catch (e: ApiError) {
                    if (e.code == 401) GoogleAuth.invalidate(ctx, token)
                    OpResult<T>(null, if (e.code == 401) "Prijava je potekla. Poskusi znova." else e.message)
                } catch (e: Exception) {
                    val msg = when (e) {
                        is java.net.UnknownHostException, is java.net.SocketTimeoutException,
                        is java.net.ConnectException -> "Ni internetne povezave."
                        else -> e.message ?: e.javaClass.simpleName
                    }
                    OpResult<T>(null, msg)
                }
            }
        }

    suspend fun loadSettings(ctx: Context): OpResult<SettingsData> = op(ctx) { api, id ->
        val v = api.batchGet(id, listOf(EXPENSE_RANGE, INCOME_RANGE, PAYMENTS_RANGE, PROJECTS_RANGE, FIXED_RANGE, RULES_RANGE))
        fun cell(r: JSONArray, i: Int) = r.opt(i)?.toString()?.trim().orEmpty()
        val payments = (0 until v[2].length()).mapNotNull { v[2].optJSONArray(it)?.let { r -> cell(r, 0) } }
            .filter { it.isNotEmpty() }
        val projects = (0 until v[3].length()).mapNotNull { i ->
            val r = v[3].optJSONArray(i) ?: return@mapNotNull null
            val n = cell(r, 0)
            if (n.isEmpty()) null else ProjectDef(
                n, cell(r, 1), cell(r, 2), !cell(r, 3).equals("Ne", true), parseAmount(cell(r, 4)),
            )
        }
        val fixed = (0 until v[4].length()).mapNotNull { i ->
            val r = v[4].optJSONArray(i) ?: return@mapNotNull null
            val n = cell(r, 0)
            if (n.isEmpty()) null else FixedDef(
                name = n,
                isIncome = cell(r, 1).equals("Prihodek", true),
                amount = parseAmount(cell(r, 2)) ?: 0.0,
                category = cell(r, 3), subcategory = cell(r, 4),
                day = cell(r, 5).toDoubleOrNull()?.toInt() ?: 1,
                payment = cell(r, 6), active = cell(r, 7).equals("Da", true),
                from = cell(r, 8), to = cell(r, 9), note = cell(r, 10),
            )
        }
        val rules = (0 until v[5].length()).mapNotNull { i ->
            val r = v[5].optJSONArray(i) ?: return@mapNotNull null
            if (cell(r, 0).isEmpty()) null else RuleDef(cell(r, 0), cell(r, 1))
        }
        SettingsData(categories(v[0]), categories(v[1]), payments, projects, fixed, rules)
    }

    /** Zapiše blok fiksne velikosti; odvečne vrstice izprazni. */
    private fun writeBlock(api: GoogleApi, id: String, range: String, rows: List<List<Any>>, size: Int, cols: Int) {
        val arr = JSONArray()
        for (i in 0 until size) {
            val r = JSONArray()
            val src = rows.getOrNull(i)
            for (c in 0 until cols) r.put(src?.getOrNull(c) ?: "")
            arr.put(r)
        }
        api.update(id, range, arr, input = "RAW")
    }

    /** Preimenovanje v obstoječih vnosih: (ime lista, stolpec od 0, prva vrstica od 0, zadnja vrstica). */
    private data class Col(val sheet: String, val col: Int, val fromRow: Int, val toRow: Int)

    private fun renameIn(api: GoogleApi, id: String, renames: Map<String, String>, cols: List<Col>) {
        val real = renames.filter { (o, n) -> o.isNotBlank() && n.isNotBlank() && o != n }
        if (real.isEmpty()) return
        val ids = api.sheetIds(id)
        val req = JSONArray()
        for ((old, new) in real) for (c in cols) {
            val sid = ids[c.sheet] ?: continue
            req.put(JSONObject().put("findReplace", JSONObject()
                .put("find", old).put("replacement", new)
                .put("matchCase", true).put("matchEntireCell", true)
                .put("range", JSONObject().put("sheetId", sid)
                    .put("startRowIndex", c.fromRow).put("endRowIndex", c.toRow)
                    .put("startColumnIndex", c.col).put("endColumnIndex", c.col + 1))))
        }
        api.spreadsheetBatchUpdate(id, req)
    }

    private fun monthCols(col: Int) = MONTHS.map { Col(it, col, FIRST_ROW - 1, LAST_ROW) }

    suspend fun saveCategories(
        ctx: Context, income: Boolean, list: List<CategoryDef>, renames: Map<String, String>,
    ): OpResult<Unit> = op(ctx) { api, id ->
        val max = if (income) 10 else 20
        val rows = list.take(max).map { listOf(it.name, it.subs.joinToString(", "), it.emoji) }
        writeBlock(api, id, if (income) INCOME_RANGE else EXPENSE_RANGE, rows, max, 3)
        val cols = if (income) monthCols(11) + Col("Fiksni", 3, 4, 34)
        else monthCols(3) + Col("Fiksni", 3, 4, 34) + Col("Nastavitve", 14, 3, RULES_LAST) + Col("Nastavitve", 1, 25, 26)
        renameIn(api, id, renames, cols)
        refreshLists(api, id)
    }

    suspend fun savePayments(ctx: Context, list: List<String>, renames: Map<String, String>): OpResult<Unit> =
        op(ctx) { api, id ->
            writeBlock(api, id, PAYMENTS_RANGE, list.take(5).map { listOf(it) }, 5, 1)
            renameIn(api, id, renames, monthCols(5) + monthCols(13) + Col("Fiksni", 6, 4, 34))
            refreshLists(api, id)
        }

    suspend fun saveProjects(ctx: Context, list: List<ProjectDef>, renames: Map<String, String>): OpResult<Unit> =
        op(ctx) { api, id ->
            val rows = list.take(20).map {
                listOf<Any>(it.name, it.description, it.period, if (it.separate) "Da" else "Ne", it.budget ?: "")
            }
            writeBlock(api, id, PROJECTS_RANGE, rows, 20, 5)
            renameIn(api, id, renames, monthCols(7))
            refreshLists(api, id)
        }

    suspend fun saveFixed(ctx: Context, list: List<FixedDef>): OpResult<Unit> = op(ctx) { api, id ->
        val rows = list.take(30).map {
            listOf<Any>(
                it.name, if (it.isIncome) "Prihodek" else "Odhodek", it.amount, it.category, it.subcategory,
                it.day, it.payment, if (it.active) "Da" else "Ne", it.from, it.to, it.note,
            )
        }
        writeBlock(api, id, FIXED_RANGE, rows, 30, 11)
        Store.lastFixedCheck = -1
        applyFixed(api, id)
        flushQueue(ctx, api, id)
        Store.lastFixedCheck = LocalDate.now().toEpochDay()
    }

    suspend fun saveRules(ctx: Context, list: List<RuleDef>): OpResult<Unit> = op(ctx) { api, id ->
        val known = list.map { Store.normalizeMerchant(it.merchant) }.toSet()
        val pending = Store.rulesToWrite.filterKeys { Store.normalizeMerchant(it) !in known }
            .map { RuleDef(it.key, it.value) }
        val rows = (list + pending).take(RULES_LAST - RULES_FIRST + 1).map { listOf(it.merchant, it.category) }
        writeBlock(api, id, RULES_RANGE, rows, RULES_LAST - RULES_FIRST + 1, 2)
        Store.rulesToWrite = emptyMap()
        refreshLists(api, id)
    }
}
