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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.sp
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

val Muted = Color(0xFFB7C8EE)
val Gold = Color(0xFFFFC53D)
val Grad = Brush.horizontalGradient(listOf(Color(0xFF38BDF8), Color(0xFF8B5CF6), Color(0xFFEC4899)))

fun main() = application {
    Window(onCloseRequest = ::exitApplication, title = "WYRIX AI Book Generator") {
        MaterialTheme(colorScheme = darkColorScheme(
            primary = Color(0xFF60A5FA), background = Color(0xFF0A1433), surface = Color(0xFF0A1433),
            surfaceVariant = Color(0xFF172554), surfaceContainerHighest = Color(0xFF172554),
            secondaryContainer = Color(0xFF1D4ED8), onSecondaryContainer = Color.White)) {
            Surface(Modifier.fillMaxSize()) { App() }
        }
    }
}

@Composable
fun Panel(content: @Composable ColumnScope.() -> Unit) = Card(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(18.dp), Arrangement.spacedBy(8.dp), content = content)
}

@Composable
fun App() {
    val ctx = remember { Context() }
    val scope = rememberCoroutineScope()
    val clip = LocalClipboardManager.current
    var screen by remember { mutableStateOf("home") }
    var job by remember { mutableStateOf<Job?>(null) }
    var msg by remember { mutableStateOf("") }
    var tick by remember { mutableStateOf(0) }
    var reading by remember { mutableStateOf<Book?>(null) }
    var report by remember { mutableStateOf(false) }
    var prompt by remember { mutableStateOf("") }
    var pages by remember { mutableStateOf("100") }
    var lang by remember { mutableStateOf("hi") }
    var genre by remember { mutableStateOf("Story") }

    fun start(id: Long) {
        screen = "home"
        job = scope.launch {
            try { Engine.run(ctx, id) { msg = it; tick++ }; msg = "Book complete" }
            catch (e: CancellationException) { msg = "Paused" }
            catch (e: Exception) { msg = e.message ?: "Something went wrong. Try Resume." }
            finally { job = null; tick++ }
        }
    }
    fun save(b: Book, x: String) {
        pick(x)?.let { f -> scope.launch {
            msg = "Saving..."
            msg = try { withContext(Dispatchers.IO) { if (x == "pdf") pdf(b, f) else epub(b, f) }; "Saved ${f.name}" }
            catch (e: Exception) { e.message ?: "Export failed" }
        } }
    }

    if (report) AlertDialog({ report = false },
        title = { Text("Report content") },
        text = { Text("Email oxclub@proton.me with the book title and the text you want to report.") },
        confirmButton = { Button({ runCatching { web("mailto:oxclub@proton.me?subject=Report%20content") } }) { Text("Open email app") } },
        dismissButton = { TextButton({ clip.setText(AnnotatedString("oxclub@proton.me")); msg = "Email address copied"; report = false }) { Text("Copy address") } })

    Column(Modifier.fillMaxSize().padding(24.dp), Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text("WYRIX", style = TextStyle(brush = Grad, fontSize = 36.sp, fontWeight = FontWeight.Bold))
                Text("AI BOOK GENERATOR & STORY WRITER", color = Gold, fontSize = 13.sp)
            }
            listOf("home" to "Library", "keys" to "Settings", "about" to "About").forEach { (k, n) ->
                FilledTonalButton({ screen = k }) { Text(n) }
            }
        }
        if (msg.isNotBlank()) Text(msg, color = Gold)
        key(screen) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(14.dp)) {
            when (screen) {
                "home" -> {
                    Button({ screen = "new" }, Modifier.fillMaxWidth().height(56.dp), enabled = job == null) { Text("+ Create new book", fontSize = 18.sp) }
                    if (job != null) OutlinedButton({ job?.cancel() }) { Text("Pause writing") }
                    key(tick) {
                        if (Db.all().isEmpty()) Text("No books yet. Add an API key in Settings, then create your first book.", color = Muted)
                        Db.all().forEach { b -> Panel {
                            val s = Db.sections(b.id)
                            val done = s.count { it.status == "DONE" }
                            Text(b.title.ifBlank { b.prompt.take(60) }, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Text("${b.genre} • ${b.pages} pages • ${b.lang} • ${if (b.status == "DONE") "DONE" else "$done/${s.size} sections"}", color = Muted)
                            if (s.isNotEmpty()) LinearProgressIndicator({ done.toFloat() / s.size }, Modifier.fillMaxWidth())
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (b.status != "DONE") TextButton({ start(b.id) }, enabled = job == null) { Text("Resume") }
                                TextButton({ reading = b; screen = "read" }) { Text("Read") }
                                TextButton({ save(b, "pdf") }) { Text("PDF") }
                                TextButton({ save(b, "epub") }) { Text("EPUB") }
                                TextButton({ Db.delete(b.id); tick++ }, enabled = job == null) { Text("Delete") }
                            }
                        } }
                    }
                }
                "new" -> {
                    OutlinedTextField(prompt, { prompt = it }, Modifier.fillMaxWidth(), label = { Text("Describe your book or story") }, minLines = 4)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Story", "Novel", "Self-help", "Kids").forEach { g -> FilterChip(genre == g, { genre = g }, { Text(g) }) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("hi" to "Hindi", "en" to "English", "both" to "Both").forEach { (k, n) -> FilterChip(lang == k, { lang = k }, { Text(n) }) }
                    }
                    OutlinedTextField(pages, { pages = it.filter(Char::isDigit) }, label = { Text("Pages (100 to 1000)") })
                    Button({
                        if (!Providers.hasKeys(ctx)) { msg = "Add an API key in Settings first"; screen = "keys" }
                        else if (ContentFilter.blocked(prompt)) msg = "This content is not allowed"
                        else {
                            val id = System.currentTimeMillis()
                            Db.saveBook(Book(id, prompt, lang, (pages.toIntOrNull() ?: 100).coerceIn(100, 1000), genre = genre))
                            start(id)
                        }
                    }, enabled = job == null && prompt.isNotBlank()) { Text("Write book") }
                }
                "keys" -> {
                    key(tick) { Panel { Text("Total models", color = Muted); Text("${Providers.totalCached(ctx)}", color = Gold, fontSize = 30.sp) } }
                    Providers.provs.forEach { p -> key(p.id) { Panel {
                        var v by remember { mutableStateOf(Prefs.keys(ctx).getString(p.id, "")) }
                        var help by remember { mutableStateOf(false) }
                        var state by remember { mutableStateOf("${Providers.cachedCount(ctx, p)} models") }
                        Text("${p.name}  •  $state", fontWeight = FontWeight.Bold)
                        OutlinedTextField(v, { v = it; Prefs.keys(ctx).set(p.id, it) }, Modifier.fillMaxWidth(), label = { Text("API key") },
                            visualTransformation = PasswordVisualTransformation(), singleLine = true)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button({ scope.launch {
                                state = "Fetching..."
                                state = try { "${Providers.refresh(ctx, p, v.trim())} models" } catch (e: Exception) { "Could not fetch. Check the key." }
                                tick++
                            } }, enabled = v.isNotBlank()) { Text("Fetch models") }
                            TextButton({ help = !help }) { Text("How to get this key") }
                            TextButton({ web(p.keyUrl) }) { Text("Open website") }
                        }
                        if (help) Text(p.steps, color = Muted)
                    } } }
                }
                "about" -> {
                    Panel { Text("WYRIX - AI Book Generator & Story Writer", fontWeight = FontWeight.Bold); Text("Write one prompt and get a book in Hindi, English or both, exported as PDF or EPUB.", color = Muted) }
                    Panel {
                        Text("Privacy", fontWeight = FontWeight.Bold)
                        Text("Prompts and book text go to the AI providers whose keys you add. Keys are stored encrypted on this PC and books stay on this PC.", color = Muted)
                        OutlinedButton({ web("https://wyrix.in/windows-privacy-policy.html") }) { Text("Full privacy policy") }
                    }
                    Panel {
                        Text("AI content notice", fontWeight = FontWeight.Bold)
                        Text("AI text can contain mistakes or unsuitable passages. Review it before you share or publish.", color = Muted)
                        OutlinedButton({ report = true }) { Text("Report offensive content / send feedback") }
                    }
                }
                "read" -> reading?.let { b ->
                    Text(b.title, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    var ch by remember(b.id) { mutableStateOf(0) }
                    val all = Db.sections(b.id).groupBy { it.chIdx }.values.toList()
                    all.getOrNull(ch)?.let { c ->
                        Text(c[0].chTitle, color = Gold)
                        SelectionContainer { Text(c.joinToString("\n\n") { listOf(it.text, it.text2).filter(String::isNotBlank).joinToString("\n\n") }) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button({ ch-- }, enabled = ch > 0) { Text("Previous") }
                        Button({ ch++ }, enabled = ch < all.size - 1) { Text("Next chapter") }
                    }
                }
            }
        } }
    }
}
