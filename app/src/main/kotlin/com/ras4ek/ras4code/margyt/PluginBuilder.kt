package com.ras4ek.ras4code.margyt

import android.content.Context
import dalvik.system.DexClassLoader
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.PrintStream
import java.io.PrintWriter
import java.io.StringWriter
import java.lang.reflect.InvocationTargetException
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Compiles MargyT `.mtp` plugins on the phone. The toolkit bundled in assets carries ECJ
 * (the Eclipse Java compiler), D8 (the Android dexer), Android stubs and the plugin API.
 * Java sources in the plugin folder are compiled against those, dexed, and packed with
 * manifest.json and an optional icon.png into the final archive.
 */
class PluginBuilder(private val context: Context) {
    private val toolkitDir get() = File(context.filesDir, "toolkit")
    private val buildLock = Any()

    /** Unpacks the bundled compiler tools into private storage once per app update. */
    @Synchronized
    fun ensureToolkit(): File {
        val dir = toolkitDir
        dir.mkdirs()
        val stampFile = File(dir, ".version")
        val stamp = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime.toString()
        }.getOrDefault("")
        val complete = TOOLKIT_FILES.all { File(dir, it).let { f -> f.isFile && f.length() > 0L } }
        if (complete && stampFile.takeIf { it.isFile }?.readText() == stamp) return dir

        val bundled = context.assets.list("toolkit").orEmpty()
            .filter { !it.contains('/') }
            .toSet() + TOOLKIT_FILES
        for (name in bundled) {
            val target = File(dir, name)
            runCatching {
                context.assets.open("toolkit/$name").use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                }
            }.onFailure {
                // Keep a usable file already on disk; missing required ones are caught below.
                if (name in TOOLKIT_FILES && (!target.isFile || target.length() == 0L)) throw it
            }
        }
        stampFile.writeText(stamp)
        return dir
    }

    fun docs(): String = File(ensureToolkit(), "plugins.md").readText()

    /** Creates a minimal plugin project that can be compiled right away. */
    fun newPlugin(folder: File, id: String, name: String, description: String, author: String): String {
        val cleanId = id.trim()
        if (cleanId.isEmpty() || !cleanId.matches(Regex("[A-Za-z0-9._-]+"))) {
            error("The plugin's id may use only latin letters, digits, dots, dashes and underscores: $cleanId")
        }
        val manifestFile = File(folder, "manifest.json")
        if (manifestFile.exists()) error("There's already a manifest.json in ${folder.absolutePath}")

        val baseName = cleanId.lowercase().replace(Regex("[^a-z0-9_]"), "_").ifEmpty { "plugin" }
        val safeName = if (baseName.first().isDigit()) "p_$baseName" else baseName
        val pkg = "com.ras4ek.plugins.$safeName"
        val entry = "$pkg.Plugin"

        folder.mkdirs()
        val manifest = JSONObject()
            .put("id", cleanId)
            .put("name", name.trim().ifEmpty { cleanId })
            .put("version", "1.0")
            .put("author", author.trim().ifEmpty { "ras4ek" })
            .put("description", description.trim().ifEmpty { "A MargyT plugin." })
            .put("entry", entry)
            .put("min_api", 1)
        manifestFile.writeText(manifest.toString(2) + "\n")

        val sourceFile = File(folder, "java/" + pkg.replace('.', '/') + "/Plugin.java")
        sourceFile.parentFile?.mkdirs()
        sourceFile.writeText(
            """
            package $pkg;

            import android.content.Context;
            import cat.narezany.margyt.plugin.MargyPlugin;

            public final class Plugin extends MargyPlugin {
                @Override
                public void onStart(Context context) {
                    margyt().log("started");
                }
            }
            """.trimIndent() + "\n",
        )
        return "Created plugin folder ${folder.absolutePath}\n" +
            "Manifest: ${manifestFile.absolutePath}\n" +
            "Java: ${sourceFile.absolutePath}\n" +
            "Edit the Java under java/, then call margyt_plugin_build with this folder."
    }

    /** Compiles [folder] into `margyt.<id>.mtp` next to its manifest and reports the outcome. */
    fun build(folder: File): String = synchronized(buildLock) {
        val manifestFile = File(folder, "manifest.json")
        if (!manifestFile.isFile) error("There's no manifest.json in ${folder.absolutePath}")
        if (manifestFile.length() > 64 * 1024) error("manifest.json is larger than 64 KiB")
        val manifest = try {
            JSONObject(manifestFile.readText())
        } catch (error: Exception) {
            error("manifest.json doesn't parse: ${error.message}")
        }
        fun need(key: String): String {
            val value = manifest.optString(key).trim()
            if (value.isEmpty()) error("manifest.json has no $key")
            return value
        }
        val id = need("id")
        need("name")
        need("version")
        need("author")
        val entry = need("entry")
        val fileId = id.replace(Regex("[^A-Za-z0-9._-]"), "_")

        val sourceRoot = File(folder, "java")
        val sources = sourceRoot.walkTopDown()
            .filter { it.isFile && it.extension == "java" }
            .sortedBy { it.absolutePath }
            .toList()
        if (sources.isEmpty()) error("There's no .java under ${sourceRoot.absolutePath}")

        val toolkit = ensureToolkit()
        val ecjJar = File(toolkit, "ecj.dex.jar")
        val d8Jar = File(toolkit, "d8.dex.jar")
        val stubs = File(toolkit, "android-stubs.jar")
        val apiJar = File(toolkit, "margyt-plugin-api.jar")

        val work = File(context.cacheDir, "plugin-build/$fileId")
        work.deleteRecursively()
        val classesDir = File(work, "classes").apply { mkdirs() }
        val dexDir = File(work, "dex").apply { mkdirs() }

        // 1. Compile the Java sources with ECJ against the Android stubs and plugin API.
        val ecjLoader = DexClassLoader(
            ecjJar.absolutePath,
            File(context.codeCacheDir, "ecj").apply { mkdirs() }.absolutePath,
            null,
            javaClass.classLoader,
        )
        val ecjArgs = arrayOf(
            "-1.8",
            "-bootclasspath", stubs.absolutePath,
            "-classpath", apiJar.absolutePath,
            "-d", classesDir.absolutePath,
            "-nowarn", "-proc:none", "-encoding", "UTF-8",
            *sources.map { it.absolutePath }.toTypedArray(),
        )
        val (compiled, compilerOutput) = compileWithEcj(ecjLoader, ecjArgs)
        if (!compiled) {
            val details = compilerOutput.trim().ifEmpty { "the compiler stopped without a message" }
            error("Compilation failed:\n" + details.take(12_000))
        }

        val entryClass = File(classesDir, entry.replace('.', '/') + ".class")
        if (!entryClass.isFile) {
            error("The manifest's entry, $entry, isn't a class compiled from java/.")
        }

        // 2. Collect the compiled classes into a jar for D8.
        val inputJar = File(work, "plugin.jar")
        val classRoot = classesDir.toPath()
        JarOutputStream(FileOutputStream(inputJar)).use { jar ->
            val classFiles = classesDir.walkTopDown()
                .filter { it.isFile && it.extension == "class" }
                .sortedBy { it.absolutePath }
            for (classFile in classFiles) {
                val relative = classRoot.relativize(classFile.toPath()).toString()
                    .replace(File.separatorChar, '/')
                jar.putNextEntry(JarEntry(relative))
                classFile.inputStream().use { it.copyTo(jar) }
                jar.closeEntry()
            }
        }

        // 3. Turn the classes into classes.dex with D8.
        val d8Loader = DexClassLoader(
            d8Jar.absolutePath,
            File(context.codeCacheDir, "d8").apply { mkdirs() }.absolutePath,
            null,
            javaClass.classLoader,
        )
        val d8Log = runD8(
            d8Loader,
            arrayOf(
                "--release",
                "--min-api", "28",
                "--lib", stubs.absolutePath,
                "--classpath", apiJar.absolutePath,
                "--output", dexDir.absolutePath,
                inputJar.absolutePath,
            ),
        )
        val dexFile = File(dexDir, "classes.dex")
        if (!dexFile.isFile) {
            val suffix = if (d8Log.isNotBlank()) "\n" + d8Log.trim().take(4000) else ""
            error("D8 didn't produce classes.dex.$suffix")
        }
        if (dexFile.length() > 16L * 1024 * 1024) error("classes.dex is larger than 16 MiB")

        val iconFile = File(folder, "icon.png")
        if (iconFile.isFile && iconFile.length() > 1024 * 1024) error("icon.png is larger than 1 MiB")

        // 4. Pack manifest, dex and optional icon into the .mtp archive.
        val archive = File(folder, "margyt.$fileId.mtp")
        ZipOutputStream(FileOutputStream(archive)).use { zip ->
            fun put(name: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
            put("manifest.json", manifestFile.readBytes())
            put("classes.dex", dexFile.readBytes())
            if (iconFile.isFile) put("icon.png", iconFile.readBytes())
        }
        val notes = if (d8Log.isNotBlank()) d8Log.trim().take(2000) + "\n" else ""
        "Built ${archive.absolutePath} (${archive.length()} bytes).\n$notes"
    }

    private fun compileWithEcj(loader: ClassLoader, args: Array<String>): Pair<Boolean, String> {
        val mainClass = loader.loadClass("org.eclipse.jdt.internal.compiler.batch.Main")
        val stringArray = Class.forName("[Ljava.lang.String;")
        val compile = mainClass.getMethod("compile", stringArray)
        val writers = mainClass.constructors.firstOrNull { ctor ->
            val types = ctor.parameterTypes
            types.size == 3 &&
                types[0] == PrintWriter::class.java &&
                types[1] == PrintWriter::class.java &&
                types[2] == Boolean::class.javaPrimitiveType
        }
        val streams = mainClass.constructors.firstOrNull { ctor ->
            val types = ctor.parameterTypes
            types.size == 3 &&
                types[0] == PrintStream::class.java &&
                types[1] == PrintStream::class.java &&
                types[2] == Boolean::class.javaPrimitiveType
        }
        if (writers != null) {
            val buffer = StringWriter()
            val writer = PrintWriter(buffer, true)
            val compiler = writers.newInstance(writer, writer, false)
            val ok = try {
                compile.invoke(compiler, args as Any) as? Boolean ?: false
            } catch (error: InvocationTargetException) {
                buffer.write("\n" + (error.cause?.toString() ?: error.toString()))
                false
            } catch (error: Throwable) {
                buffer.write("\n" + error.toString())
                false
            } finally {
                writer.flush()
            }
            return ok to buffer.toString()
        }
        if (streams != null) {
            val outBuffer = ByteArrayOutputStream()
            val errBuffer = ByteArrayOutputStream()
            val out = PrintStream(outBuffer, true, "UTF-8")
            val err = PrintStream(errBuffer, true, "UTF-8")
            val compiler = streams.newInstance(out, err, false)
            val ok = try {
                compile.invoke(compiler, args as Any) as? Boolean ?: false
            } catch (error: InvocationTargetException) {
                err.println(error.cause?.toString() ?: error.toString())
                false
            } catch (error: Throwable) {
                err.println(error.toString())
                false
            } finally {
                out.flush()
                err.flush()
            }
            return ok to (outBuffer.toString("UTF-8") + errBuffer.toString("UTF-8"))
        }
        error("The bundled compiler has no usable entry point.")
    }

    private fun runD8(loader: ClassLoader, args: Array<String>): String {
        val mainClass = loader.loadClass("com.android.tools.r8.D8")
        val main = mainClass.getMethod("main", Class.forName("[Ljava.lang.String;"))
        val oldOut = System.out
        val oldErr = System.err
        val outBuffer = ByteArrayOutputStream()
        val errBuffer = ByteArrayOutputStream()
        val out = PrintStream(outBuffer, true, "UTF-8")
        val err = PrintStream(errBuffer, true, "UTF-8")
        System.setOut(out)
        System.setErr(err)
        var failure: Throwable? = null
        try {
            main.invoke(null, args as Any)
        } catch (error: InvocationTargetException) {
            failure = error.cause ?: error
        } catch (error: Throwable) {
            failure = error
        } finally {
            out.flush()
            err.flush()
            System.setOut(oldOut)
            System.setErr(oldErr)
        }
        val output = (outBuffer.toString("UTF-8") + errBuffer.toString("UTF-8")).trim()
        if (failure != null) {
            val details = listOf(output, failure.message ?: failure.toString())
                .filter { it.isNotBlank() }
                .joinToString("\n")
                .take(8000)
            error("D8 failed:\n$details")
        }
        return output
    }

    companion object {
        private val TOOLKIT_FILES = listOf(
            "d8.dex.jar",
            "ecj.dex.jar",
            "android-stubs.jar",
            "margyt-plugin-api.jar",
            "plugins.md",
        )
    }
}
