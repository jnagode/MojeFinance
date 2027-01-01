package si.mojefinance.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class ApiError(val code: Int, message: String) : Exception(message)

/** Neposredni klici Google Drive in Google Sheets REST API (brez dodatnih knjižnic). */
class GoogleApi(private val token: String) {

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private fun call(
        method: String,
        url: String,
        body: ByteArray? = null,
        contentType: String = "application/json; charset=UTF-8",
    ): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = 20_000
            conn.readTimeout = 60_000
            conn.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", contentType)
                conn.outputStream.use { it.write(body) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                val msg = try {
                    JSONObject(text).getJSONObject("error").optString("message", text)
                } catch (_: Exception) {
                    text.take(300)
                }
                throw ApiError(code, "Google ($code): $msg")
            }
            return text
        } finally {
            conn.disconnect()
        }
    }

    private fun json(obj: Any) = obj.toString().toByteArray(Charsets.UTF_8)

    // ---------------- Drive ----------------

    fun userEmail(): String? = try {
        JSONObject(call("GET", "https://www.googleapis.com/drive/v3/about?fields=user(emailAddress)"))
            .getJSONObject("user").optString("emailAddress")
    } catch (_: Exception) {
        null
    }

    private fun findOne(q: String): String? {
        val url = "https://www.googleapis.com/drive/v3/files?q=${enc(q)}&fields=files(id,name)&spaces=drive"
        val files = JSONObject(call("GET", url)).optJSONArray("files") ?: return null
        return if (files.length() > 0) files.getJSONObject(0).getString("id") else null
    }

    fun findFolder(name: String): String? = findOne(
        "name = '${name.replace("'", "\\'")}' and mimeType = 'application/vnd.google-apps.folder' and trashed = false"
    )

    fun createFolder(name: String): String {
        val body = JSONObject().put("name", name).put("mimeType", "application/vnd.google-apps.folder")
        return JSONObject(call("POST", "https://www.googleapis.com/drive/v3/files?fields=id", json(body)))
            .getString("id")
    }

    fun findSpreadsheet(name: String, folderId: String): String? = findOne(
        "name = '${name.replace("'", "\\'")}' and '$folderId' in parents and " +
            "mimeType = 'application/vnd.google-apps.spreadsheet' and trashed = false"
    )

    fun fileExists(id: String): Boolean = try {
        val o = JSONObject(call("GET", "https://www.googleapis.com/drive/v3/files/$id?fields=id,trashed"))
        !o.optBoolean("trashed", false)
    } catch (e: ApiError) {
        if (e.code == 404) false else throw e
    }

    /** Naloži predlogo .xlsx in jo Google pretvori v Google Sheets. */
    fun uploadAsSpreadsheet(name: String, folderId: String, xlsx: ByteArray): String {
        val boundary = "mojefinance${System.currentTimeMillis()}"
        val meta = JSONObject()
            .put("name", name)
            .put("parents", JSONArray().put(folderId))
            .put("mimeType", "application/vnd.google-apps.spreadsheet")
        val out = ByteArrayOutputStream()
        fun w(s: String) = out.write(s.toByteArray(Charsets.UTF_8))
        w("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n")
        w(meta.toString())
        w("\r\n--$boundary\r\nContent-Type: application/vnd.openxmlformats-officedocument.spreadsheetml.sheet\r\n\r\n")
        out.write(xlsx)
        w("\r\n--$boundary--\r\n")
        val res = call(
            "POST",
            "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id",
            out.toByteArray(),
            "multipart/related; boundary=$boundary",
        )
        return JSONObject(res).getString("id")
    }

    // ---------------- Sheets ----------------

    private fun sheetsUrl(id: String) = "https://sheets.googleapis.com/v4/spreadsheets/$id"

    /** Vrne vrstice obsega (prazne vrstice na koncu Google izpusti). */
    fun get(id: String, range: String, render: String = "UNFORMATTED_VALUE"): JSONArray {
        val url = "${sheetsUrl(id)}/values/${enc(range)}?valueRenderOption=$render&dateTimeRenderOption=SERIAL_NUMBER"
        return JSONObject(call("GET", url)).optJSONArray("values") ?: JSONArray()
    }

    fun batchGet(id: String, ranges: List<String>, render: String = "UNFORMATTED_VALUE"): List<JSONArray> {
        val q = ranges.joinToString("&") { "ranges=${enc(it)}" }
        val url = "${sheetsUrl(id)}/values:batchGet?$q&valueRenderOption=$render&dateTimeRenderOption=SERIAL_NUMBER"
        val vr = JSONObject(call("GET", url)).optJSONArray("valueRanges") ?: JSONArray()
        return (0 until ranges.size).map { i ->
            if (i < vr.length()) vr.getJSONObject(i).optJSONArray("values") ?: JSONArray() else JSONArray()
        }
    }

    fun update(id: String, range: String, values: JSONArray, input: String = "RAW") {
        val body = JSONObject().put("range", range).put("majorDimension", "ROWS").put("values", values)
        call("PUT", "${sheetsUrl(id)}/values/${enc(range)}?valueInputOption=$input", json(body))
    }

    fun batchUpdate(id: String, data: List<Pair<String, JSONArray>>, input: String = "USER_ENTERED") {
        if (data.isEmpty()) return
        val arr = JSONArray()
        data.forEach { (r, v) -> arr.put(JSONObject().put("range", r).put("majorDimension", "ROWS").put("values", v)) }
        val body = JSONObject().put("valueInputOption", input).put("data", arr)
        call("POST", "${sheetsUrl(id)}/values:batchUpdate", json(body))
    }

    /** Imena listov -> njihovi notranji ID-ji (potrebni za vstavljanje stolpcev in zamenjave). */
    fun sheetIds(id: String): Map<String, Int> {
        val o = JSONObject(call("GET", "${sheetsUrl(id)}?fields=sheets.properties(sheetId,title)"))
        val sheets = o.optJSONArray("sheets") ?: return emptyMap()
        val m = mutableMapOf<String, Int>()
        for (i in 0 until sheets.length()) {
            val p = sheets.getJSONObject(i).getJSONObject("properties")
            m[p.getString("title")] = p.getInt("sheetId")
        }
        return m
    }

    fun spreadsheetBatchUpdate(id: String, requests: JSONArray) {
        if (requests.length() == 0) return
        call("POST", "${sheetsUrl(id)}:batchUpdate", json(JSONObject().put("requests", requests)))
    }

    fun batchClear(id: String, ranges: List<String>) {
        val body = JSONObject().put("ranges", JSONArray(ranges))
        call("POST", "${sheetsUrl(id)}/values:batchClear", json(body))
    }
}
