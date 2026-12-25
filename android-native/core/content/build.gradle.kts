import com.android.build.api.variant.LibraryAndroidComponentsExtension
import groovy.json.JsonSlurper
import java.io.DataOutputStream
import java.io.File

plugins { id("daura.library") }

/**
 * The content both apps use has one source: ios/Daura/Resources. It is copied into the assets at build time. The large
 * Qur'an files become compact binary ones in `quran/`, which open in a few milliseconds; `QuranFiles.kt` reads them.
 */
abstract class CopyContent @Inject constructor(private val files: FileSystemOperations) : DefaultTask() {
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE) abstract val from: DirectoryProperty
    @get:OutputDirectory abstract val into: DirectoryProperty

    @TaskAction fun copy() {
        files.sync {
            from(this@CopyContent.from)
            into(this@CopyContent.into)
            // The speech model for Core ML, and the texts of the hidden 2D animation (agreed rule A4).
            exclude("recite-model/**", "salah-steps.json", ".DS_Store", "**/.DS_Store")
            // Written by quran() instead.
            exclude("mushaf-*.json")
            // quran/tajweed-shapes.json has it for this app, see tools/tajweed_shapes.py.
            exclude("tajweed.json")
        }
        quran(from.get().asFile, into.get().dir("quran").asFile.apply { mkdirs() })
    }

    @Suppress("UNCHECKED_CAST")
    private fun json(file: File) = JsonSlurper().parse(file, "UTF-8") as Map<String, Any>
    private fun ints(value: Any?) = (value as List<*>).map { (it as Number).toInt() }
    private fun rows(value: Any?) = (value as List<*>).map(::ints)
    private fun strings(value: Any?) = (value as List<*>).map { it as String }
    private fun write(file: File, body: DataOutputStream.() -> Unit) = DataOutputStream(file.outputStream().buffered()).use(body)

    /** How many, where each begins, and then all of them in UTF-8. */
    private fun words(file: File, words: List<String>) = write(file) {
        val bytes = words.map { it.toByteArray() }
        writeInt(bytes.size)
        var at = 0
        bytes.forEach { writeInt(at); at += it.size }
        writeInt(at)
        bytes.forEach { write(it) }
    }

    private fun quran(source: File, target: File) {
        val text = json(source.resolve("mushaf-text.json"))
        words(target.resolve("indopak.bin"), strings(text["words"]))
        val madinah = json(source.resolve("mushaf-madinah-words.json"))
        words(target.resolve("hafs.bin"), strings(madinah["hafs"]))
        words(target.resolve("glyphs.bin"), strings(madinah["glyphs"]))
        val ayat = (1..114).flatMap { surah ->
            (json(source.resolve("recite-sounds/recite-%03d.json".format(surah)))["ayat"] as List<*>).map(::strings)
        }
        words(target.resolve("uthmani.bin"), ayat.flatten())
        // Surahs revealed in Madinah, as Quran.com lists them. The bundled text does not say.
        val inMadinah = setOf(2, 3, 4, 5, 8, 9, 13, 22, 24, 33, 47, 48, 49, 55, 57, 58, 59, 60, 61, 62, 63, 64, 65, 66, 76, 98, 99, 110)
        write(target.resolve("index.bin")) {
            val verses = rows(text["verses"])
            check(verses.size == ayat.size)
            writeInt(verses.size)
            var uthmani = 1
            verses.forEachIndexed { index, verse -> verse.forEach(::writeInt); writeInt(uthmani); uthmani += ayat[index].size }
            val chapters = text["chapters"] as List<*>
            writeInt(chapters.size)
            for (row in chapters) {
                val chapter = row as List<*>
                val id = (chapter[0] as Number).toInt()
                writeInt(id); writeUTF(chapter[1] as String); writeUTF(chapter[2] as String)
                writeInt((chapter[3] as Number).toInt()); writeUTF(chapter[4] as String); writeBoolean(id in inMadinah)
            }
            val juz = rows(text["juz"])
            writeInt(juz.size)
            juz.forEach { it.forEach(::writeInt) }
        }
        for (kind in listOf("15", "16", "madinah")) write(target.resolve("layout-$kind.bin")) {
            val layout = json(source.resolve("mushaf-$kind.json"))
            writeInt((layout["pages"] as Number).toInt()); writeInt((layout["lines"] as Number).toInt())
            val lines = rows(layout["rows"])
            writeInt(lines.size)
            lines.forEach { it.forEach(::writeInt) }
        }
    }
}

val copyContent = tasks.register<CopyContent>("copyContent") {
    from = rootProject.layout.projectDirectory.dir("../ios/Daura/Resources")
}

extensions.getByType<LibraryAndroidComponentsExtension>().onVariants { variant ->
    variant.sources.assets?.addGeneratedSourceDirectory(copyContent, CopyContent::into)
}

dependencies {
    implementation(project(":core:data"))
    // The six hadith books: the search needs FTS5, which the SQLite of Android itself does not have, and the texts are packed with xz.
    implementation(libs.sqlite.bundled)
    implementation(libs.xz)
    // The rules that are explained here.
    api(project(":recite-engine"))
}
