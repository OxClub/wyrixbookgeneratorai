@file:Suppress("PackageDirectoryMismatch")
package android.content

import java.io.File
import java.util.Properties

val appDir = File(System.getenv("APPDATA") ?: System.getProperty("user.home"), "WyrixBook").apply { mkdirs() }

class SharedPreferences(name: String) {
    private val f = File(appDir, "$name.properties")
    private val p = Properties().apply { if (f.exists()) f.reader().use { load(it) } }
    fun getString(k: String, d: String?): String? = p.getProperty(k) ?: d
    fun getLong(k: String, d: Long) = p.getProperty(k)?.toLong() ?: d
    fun contains(k: String) = p.containsKey(k)
    fun edit() = this
    fun putString(k: String, v: String) = apply { p.setProperty(k, v) }
    fun putLong(k: String, v: Long) = putString(k, v.toString())
    fun apply() { f.writer().use { p.store(it, null) } }
}
class Context {
    fun getSharedPreferences(n: String, m: Int) = SharedPreferences(n)
}
