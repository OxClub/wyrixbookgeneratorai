@file:Suppress("PackageDirectoryMismatch")
package com.wyrix.bookgenerator

import android.content.*
import com.sun.jna.platform.win32.Crypt32Util
import org.json.*
import java.io.File
import java.util.Base64

// API keys Windows DPAPI se encrypt hoti hain
object Prefs {
    class Keys(private val p: SharedPreferences) {
        fun getString(k: String, d: String) = p.getString(k, null)?.takeIf { it.isNotEmpty() }
            ?.let { String(Crypt32Util.cryptUnprotectData(Base64.getDecoder().decode(it))) } ?: d
        fun set(k: String, v: String) = p.putString(k, if (v.isBlank()) "" else
            Base64.getEncoder().encodeToString(Crypt32Util.cryptProtectData(v.trim().toByteArray()))).apply()
    }
    fun keys(c: Context) = Keys(c.getSharedPreferences("keys", 0))
}

data class Book(val id: Long, val prompt: String, val lang: String, val pages: Int, val title: String = "",
    val bible: String = "", val summary: String = "", val status: String = "NEW", val genre: String = "Story")
data class Section(val id: Long = 0, val bookId: Long, val idx: Int, val chIdx: Int, val chTitle: String,
    val chSummary: String, val part: Int, val text: String = "", val text2: String = "", val status: String = "PENDING")

// Har book ek JSON file, isliye band karke dobara resume ho sakta hai
object Db {
    private val dir = File(android.content.appDir, "books").apply { mkdirs() }
    fun get(c: Context) = this
    fun dao() = this
    private val books = HashMap<Long, Book>()
    private val parts = HashMap<Long, MutableList<Section>>()
    init {
        dir.listFiles()?.forEach { f ->
            val j = JSONObject(f.readText())
            fun JSONObject.s(k: String) = optString(k)
            val id = j.getLong("id")
            books[id] = Book(id, j.s("prompt"), j.s("lang"), j.getInt("pages"), j.s("title"), j.s("bible"), j.s("summary"), j.s("status"), j.s("genre"))
            val a = j.getJSONArray("parts")
            parts[id] = MutableList(a.length()) { i -> a.getJSONObject(i).let {
                Section(0, id, it.getInt("idx"), it.getInt("chIdx"), it.s("chTitle"), it.s("chSummary"), it.getInt("part"), it.s("text"), it.s("text2"), it.s("status"))
            } }
        }
    }
    private fun write(id: Long) {
        val b = books[id] ?: return
        val j = JSONObject().put("id", id).put("prompt", b.prompt).put("lang", b.lang).put("pages", b.pages).put("title", b.title)
            .put("bible", b.bible).put("summary", b.summary).put("status", b.status).put("genre", b.genre)
        j.put("parts", JSONArray(sections(id).map { JSONObject().put("idx", it.idx).put("chIdx", it.chIdx).put("chTitle", it.chTitle)
            .put("chSummary", it.chSummary).put("part", it.part).put("text", it.text).put("text2", it.text2).put("status", it.status) }))
        File(dir, "$id.json").writeText(j.toString())
    }
    fun all() = books.values.sortedByDescending { it.id }
    fun book(id: Long) = books[id]
    fun saveBook(b: Book) { books[b.id] = b; write(b.id) }
    fun sections(id: Long): List<Section> = parts[id].orEmpty()
    fun totalNow(id: Long) = sections(id).size
    fun addSections(s: List<Section>) { s.firstOrNull()?.let { parts[it.bookId] = s.toMutableList(); write(it.bookId) } }
    fun saveSection(s: Section) { parts[s.bookId]!![s.idx - 1] = s; write(s.bookId) }
    fun setStatus(id: Long, v: String) { books[id]?.let { if (it.status != "DONE") saveBook(it.copy(status = v)) } }
    fun next(id: Long) = sections(id).firstOrNull { it.status != "DONE" }
    fun at(id: Long, i: Int) = sections(id).getOrNull(i - 1)
    fun chapter(id: Long, ch: Int) = sections(id).filter { it.chIdx == ch }
    fun delete(id: Long) { books.remove(id); parts.remove(id); File(dir, "$id.json").delete() }
}
