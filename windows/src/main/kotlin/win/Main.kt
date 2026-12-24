package win

import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import com.wyrix.bookgenerator.*
import kotlinx.coroutines.*
import java.awt.*
import java.io.File
import java.net.URI
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.zip.*

fun web(u: String) = Desktop.getDesktop().browse(URI(u))

fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace(Regex("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]"), "")
fun paras(s: String) = s.split("\n").filter { it.isNotBlank() }.joinToString("") { "<p>${esc(it)}</p>" }
fun chapters(b: Book) = Db.sections(b.id).groupBy { it.chIdx }.values.map { c ->
    "<h2>${esc(c[0].chTitle)}</h2>" + c.joinToString("") { paras(it.text) + paras(it.text2) }
}

fun pick(ext: String): File? {
    val d = FileDialog(null as Frame?, "Save book", FileDialog.SAVE).apply { file = "book.$ext"; isVisible = true }
    val n = d.file ?: return null
    return File(d.directory, if (n.endsWith(".$ext", true)) n else "$n.$ext")
}

// PDF Microsoft Edge se banta hai, taaki Hindi matras sahi dikhein
fun pdf(b: Book, out: File) {
    val edge = listOfNotNull(System.getenv("ProgramFiles(x86)"), System.getenv("ProgramFiles"))
        .map { File(it, "Microsoft/Edge/Application/msedge.exe") }.firstOrNull { it.exists() } ?: error("Microsoft Edge not found")
    val tmp = kotlin.io.path.createTempDirectory("wyrix").toFile()
    try {
        val html = File(tmp, "book.html")
        html.writeText("<meta charset=\"utf-8\"><style>body{font:12pt/1.6 'Nirmala UI',serif}h2{break-before:page}@page{size:A5;margin:16mm}</style><h1>${esc(b.title)}</h1>" + chapters(b).joinToString(""))
        out.delete()
        ProcessBuilder(edge.path, "--headless", "--disable-gpu", "--no-pdf-header-footer", "--user-data-dir=${File(tmp, "edge")}",
            "--print-to-pdf=${out.absolutePath}", html.toURI().toString())
            .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start().waitFor()
        check(out.exists()) { "PDF could not be created" }
    } finally { tmp.deleteRecursively() }
}

fun epub(b: Book, out: File) = ZipOutputStream(out.outputStream()).use { z ->
    fun add(n: String, t: String, stored: Boolean = false) {
        val bytes = t.toByteArray()
        val e = ZipEntry(n)
        if (stored) { e.method = ZipEntry.STORED; e.size = bytes.size.toLong(); e.crc = CRC32().apply { update(bytes) }.value }
        z.putNextEntry(e); z.write(bytes); z.closeEntry()
    }
    fun page(body: String) = "<?xml version=\"1.0\" encoding=\"utf-8\"?><html xmlns=\"http://www.w3.org/1999/xhtml\" xmlns:epub=\"http://www.idpf.org/2007/ops\"><head><title>${esc(b.title)}</title></head><body>$body</body></html>"
    val ch = chapters(b)
    val sec = Db.sections(b.id).distinctBy { it.chIdx }
    add("mimetype", "application/epub+zip", true)
    add("META-INF/container.xml", "<?xml version=\"1.0\"?><container version=\"1.0\" xmlns=\"urn:oasis:names:tc:opendocument:xmlns:container\"><rootfiles><rootfile full-path=\"book.opf\" media-type=\"application/oebps-package+xml\"/></rootfiles></container>")
    ch.forEachIndexed { i, c -> add("c$i.xhtml", page(c)) }
    add("nav.xhtml", page("<nav epub:type=\"toc\"><ol>" + sec.mapIndexed { i, s -> "<li><a href=\"c$i.xhtml\">${esc(s.chTitle)}</a></li>" }.joinToString("") + "</ol></nav>"))
    add("book.opf", "<?xml version=\"1.0\"?><package xmlns=\"http://www.idpf.org/2007/opf\" version=\"3.0\" unique-identifier=\"id\"><metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\"><dc:identifier id=\"id\">wyrix-${b.id}</dc:identifier><dc:title>${esc(b.title)}</dc:title><dc:language>${if (b.lang == "en") "en" else "hi"}</dc:language><meta property=\"dcterms:modified\">${Instant.now().truncatedTo(ChronoUnit.SECONDS)}</meta></metadata><manifest><item id=\"nav\" href=\"nav.xhtml\" media-type=\"application/xhtml+xml\" properties=\"nav\"/>" +
        ch.indices.joinToString("") { "<item id=\"c$it\" href=\"c$it.xhtml\" media-type=\"application/xhtml+xml\"/>" } + "</manifest><spine>" + ch.indices.joinToString("") { "<itemref idref=\"c$it\"/>" } + "</spine></package>")
}

fun main() = application {
    Window(onCloseRequest = ::exitApplication, title = "WYRIX AI Book Generator") {
        MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xFF1D4ED8))) { Surface(Modifier.fillMaxSize()) { App() } }
    }
}

@Composable
fun App() {
    val ctx = remember { Context() }
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<Job?>(null) }
    var msg by remember { mutableStateOf("") }
    var prompt by remember { mutableStateOf("") }
    var pages by remember { mutableStateOf("100") }
    var lang by remember { mutableStateOf("hi") }
    var keys by remember { mutableStateOf(false) }
    var tick by remember { mutableStateOf(0) }

    fun start(id: Long) {
        job = scope.launch {
            try { Engine.run(ctx, id) { msg = it; tick++ }; msg = "Book complete" }
            catch (e: CancellationException) { msg = "Paused" }
            catch (e: Exception) { msg = e.message ?: "Something went wrong. Try Resume." }
            finally { job = null; tick++ }
        }
    }

    Column(Modifier.padding(24.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
        TextButton({ keys = !keys }) { Text(if (keys) "Hide API keys" else "Add API keys") }
        if (keys) Providers.provs.forEach { p ->
            var v by remember { mutableStateOf(Prefs.keys(ctx).getString(p.id, "")) }
            Row {
                OutlinedTextField(v, { v = it; Prefs.keys(ctx).set(p.id, it) }, Modifier.weight(1f), label = { Text("${p.name} key") },
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(), singleLine = true)
                TextButton({ web(p.keyUrl) }) { Text("Get key") }
            }
        }
        OutlinedTextField(prompt, { prompt = it }, Modifier.fillMaxWidth(), label = { Text("Describe your book or story") }, minLines = 3)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(pages, { pages = it.filter(Char::isDigit) }, label = { Text("Pages (100 to 1000)") })
            listOf("hi" to "Hindi", "en" to "English", "both" to "Both").forEach { (k, n) -> FilterChip(lang == k, { lang = k }, { Text(n) }) }
        }
        Button({
            if (ContentFilter.blocked(prompt)) msg = "This content is not allowed"
            else {
                val id = System.currentTimeMillis()
                Db.saveBook(Book(id, prompt, lang, (pages.toIntOrNull() ?: 100).coerceIn(100, 1000)))
                start(id)
            }
        }, enabled = job == null && prompt.isNotBlank()) { Text("Write book") }
        Text(msg)
        if (job != null) TextButton({ job?.cancel() }) { Text("Pause") }
        key(tick) {
            Db.all().forEach { b ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(b.title.ifBlank { b.prompt.take(40) }, Modifier.weight(1f))
                    if (b.status != "DONE") TextButton({ start(b.id) }, enabled = job == null) { Text("Resume") }
                    listOf("pdf", "epub").forEach { x ->
                        TextButton({
                            pick(x)?.let { f -> scope.launch {
                                msg = "Saving..."
                                msg = try { withContext(Dispatchers.IO) { if (x == "pdf") pdf(b, f) else epub(b, f) }; "Saved ${f.name}" }
                                catch (e: Exception) { e.message ?: "Export failed" }
                            } }
                        }, enabled = job == null) { Text(x.uppercase()) }
                    }
                    TextButton({ Db.delete(b.id); tick++ }, enabled = job == null) { Text("Delete") }
                }
            }
        }
        Row {
            TextButton({ web("https://wyrix.in/windows-privacy-policy.html") }) { Text("Privacy policy") }
            TextButton({ web("mailto:oxclub@proton.me?subject=Report%20content") }) { Text("Report content") }
        }
    }
}
