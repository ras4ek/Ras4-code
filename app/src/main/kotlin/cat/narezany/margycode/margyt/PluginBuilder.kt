package cat.narezany.margycode.margyt

import android.content.Context
import android.os.Build
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.PrintStream
import java.io.PrintWriter
import java.io.StringWriter
import java.lang.reflect.InvocationTargetException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import dalvik.system.DexClassLoader

/**
 * Builds MargyT's .mtp plugins on the phone: ECJ compiles the Java sources against the
 * Android stubs and the plugin api, D8 turns the classes into classes.dex, and the result
 * is packed with manifest.json and an optional icon.png.
 */
class PluginBuilder(private val context: Context) {
    private val toolkit get() = File(context.filesDir, "toolkit")
    private val lock = Any()

    private fun assetDir() = toolkit

    @Synchronized
    fun ensureToolkit(): File {
        val dir = toolkit
        dir.mkdirs()
        val marker = File(dir, ".version")
        val stamp = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime.toString()
        val assets = context.assets.list("toolkit").orEmpty().toList()
        val present = listOf("d8.dex.jar", "ecj.dex.jar", "android-stubs.jar", "margyt-plugin-api.jar", "plugins.md")
            .all { File(dir, it).isFile }
        if (present && marker.takeIf { it.isFile }?.readText() == stamp) return dir
        for (name in assets) {
            if (name.contains('/')) continue
            val out = File(dir, name)
            runCatching {
                context.assets.open("toolkit/$name").use { input ->
                    out.outputStream().use { output -> input.copyTo(output) }
                }
            }
        }
        // If assets.list returned nothing (some builds hide subfolders), copy the known files.
        for (name in listOf("d8.dex.jar", "ecj.dex.jar", "android-stubs.jar", "margyt-plugin-api.jar", "plugins.md")) {
            val out = File(dir, name)
            if (!out.isFile || out.length() == 0L) {
                context.assets.open("toolkit/$name").use { input ->
                    out.outputStream().use { output -> input.copyTo(output) }
                }
            }
        }
        marker.writeText(stamp)
        return dir
    }

    fun docs(): String = File(ensureToolkit(), "plugins.md").readText()

    fun newPlugin(folder: File, id: String, name: String, description: String, author: String): String {
        val clean = id.trim()
        if (clean.isEmpty() || !clean.matches(Regex("[A-Za-z0-9._-]+"))) {
            error("The plugin's id must be latin letters, digits, dots, dashes or underscores: $clean")
        }
        val manifestFile = File(folder, "manifest.json")
        if (manifestFile.exists()) error("There's already a manifest.json in ${folder.absolutePath}")
        val raw = clean.lowercase().replace(Regex("[^a-z0-9_]"), "_").ifEmpty { "plugin" }
        val safe = if (raw[0].isDigit()) "p_$raw" else raw
        val pkg = "com.ras4ek.plugins.$safe"
        val entry = "$pkg.Plugin"
        folder.mkdirs()
        val manifest = JSONObject()
            .put("id", clean)
            .put("name", name.trim().ifEmpty { clean })
            .put("version", "1.0")
            .put("author", author.trim().ifEmpty { "ras4ek" })
            .put("description", description.trim().ifEmpty { "A MargyT plugin." })
            .put("entry", entry)
            .put("min_api", 1)
        manifestFile.writeText(manifest.toString(2) + "\n")
        val javaFile = File(folder, "java/" + pkg.replace('.', '/') + "/Plugin.java")
        javaFile.parentFile?.mkdirs()
        javaFile.writeText(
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
            """.trimIndent() + "\n"
        )
        return "Created plugin folder ${folder.absolutePath}\n" +
            "Manifest: ${manifestFile.absolutePath}\n" +
            "Java: ${javaFile.absolutePath}\n" +
            "Edit the Java under java/, then call margyt_plugin_build with this folder."
    }

    fun build(folder: File): String = synchronized(lock) {
        val manifestFile = File(folder, "manifest.json")
        if (!manifestFile.isFile) error("There's no manifest.json in ${folder.absolutePath}")
        if (manifestFile.length() > 64 * 1024) error("manifest.json is larger than 64 KiB")
        val manifest = try {
            JSONObject(manifestFile.readText())
        } catch (e: Exception) {
            error("manifest.json doesn't parse: ${e.message}")
        }
        fun required(key: String): String {
            val v = manifest.optString(key).trim()
            if (v.isEmpty()) error("manifest.json has no $key")
            return v
        }
        val id = required("id")
        required("name")
        required("version")
        required("author")
        val entry = required("entry")
        val safeId = id.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val javaRoot = File(folder, "java")
        val sources = javaRoot.walkTopDown().filter { it.isFile && it.extension == "java" }.toList()
        if (sources.isEmpty()) error("There's no .java under ${javaRoot.absolutePath}")

        val tools = ensureToolkit()
        val ecjJar = File(tools, "ecj.dex.jar")
        val d8Jar = File(tools, "d8.dex.jar")
        val stubs = File(tools, "android-stubs.jar")
        val api = File(tools, "margyt-plugin-api.jar")
        val work = File(context.cacheDir, "plugin-build/$safeId")
        work.deleteRecursively()
        val classes = File(work, "classes").apply { mkdirs() }
        val dexDir = File(work, "dex").apply { mkdirs() }

        // ECJ
        val ecjOpt = File(context.codeCacheDir, "ecj").apply { mkdirs() }
        val ecjLoader = DexClassLoader(ecjJar.absolutePath, ecjOpt.absolutePath, null, javaClass.classLoader)
        val ecjArgs = mutableListOf(
            "-1.8", "-bootclasspath", stubs.absolutePath, "-classpath", api.absolutePath,
            "-d", classes.absolutePath, "-nowarn", "-proc:none", "-encoding", "UTF-8",
        )
        for (s in sources) ecjArgs.add(s.absolutePath)
        val (compiled, compilerOut) = runEcj(ecjLoader, ecjArgs.toTypedArray())
        if (!compiled) {
            val text = compilerOut.trim().ifEmpty { "javac failed without a message" }
            error("Compilation failed:\n" + text.take(12_000))
        }

        val entryClass = File(classes, entry.replace('.', '/') + ".class")
        if (!entryClass.isFile) error("The manifest's entry, $entry, isn't a class compiled from java/.")

        // Pack class files into a jar for D8.
        val inputJar = File(work, "plugin.jar")
        val base = classes.toPath()
        java.util.jar.JarOutputStream(FileOutputStream(inputJar)).use { jos ->
            for (f in classes.walkTopDown().filter { it.isFile && it.extension == "class" }) {
                val rel = base.relativize(f.toPath()).toString().replace(File.separatorChar, '/')
                jos.putNextEntry(java.util.jar.JarEntry(rel))
                f.inputStream().use { it.copyTo(jos) }
                jos.closeEntry()
            }
        }

        // D8
        val d8Opt = File(context.codeCacheDir, "d8").apply { mkdirs() }
        val d8Loader = DexClassLoader(d8Jar.absolutePath, d8Opt.absolutePath, null, javaClass.classLoader)
        val d8Args = arrayOf(
            "--release", "--min-api", "28",
            "--lib", stubs.absolutePath,
            "--classpath", api.absolutePath,
            "--output", dexDir.absolutePath,
            inputJar.absolutePath,
        )
        val d8Out = runD8(d8Loader, d8Args)
        val dex = File(dexDir, "classes.dex")
        if (!dex.isFile) {
            error("D8 didn't produce classes.dex." + if (d8Out.isNotBlank()) "\n" + d8Out.trim().take(4000) else "")
        }
        if (dex.length() > 16L * 1024 * 1024) error("classes.dex is larger than 16 MiB")

        val icon = File(folder, "icon.png")
        if (icon.isFile && icon.length() > 1024 * 1024) error("icon.png is larger than 1 MiB")
        val outFile = File(folder, "margyt.$safeId.mtp")
        ZipOutputStream(FileOutputStream(outFile)).use { zip ->
            fun add(name: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
            add("manifest.json", manifestFile.readBytes())
            add("classes.dex", dex.readBytes())
            if (icon.isFile) add("icon.png", icon.readBytes())
        }
        "Built ${outFile.absolutePath} (${outFile.length()} bytes).\n" +
            (if (d8Out.isNotBlank()) d8Out.trim().take(2000) + "\n" else "")
    }

    private fun runEcj(loader: ClassLoader, args: Array<String>): Pair<Boolean, String> {
        val cls = loader.loadClass("org.eclipse.jdt.internal.compiler.batch.Main")
        val arrayClass = Class.forName("[Ljava.lang.String;")
        val compile = cls.getMethod("compile", arrayClass)
        val writerCtor = cls.constructors.firstOrNull {
            it.parameterTypes.size == 3 && it.parameterTypes[2] == Boolean::class.javaPrimitiveType &&
                it.parameterTypes[0] == PrintWriter::class.java && it.parameterTypes[1] == PrintWriter::class.java
        }
        val streamCtor = cls.constructors.firstOrNull {
            it.parameterTypes.size == 3 && it.parameterTypes[2] == Boolean::class.javaPrimitiveType &&
                it.parameterTypes[0] == PrintStream::class.java && it.parameterTypes[1] == PrintStream::class.java
        }
        if (writerCtor != null) {
            val sw = StringWriter()
            val pw = PrintWriter(sw, true)
            val main = writerCtor.newInstance(pw, pw, false)
            val ok = try {
                compile.invoke(main, args as Any) as? Boolean ?: false
            } catch (e: InvocationTargetException) {
                sw.write("\n" + (e.cause?.toString() ?: e.toString()))
                false
            } catch (e: Throwable) {
                sw.write("\n" + (e.toString()))
                false
            } finally {
                pw.flush()
            }
            return ok to sw.toString()
        }
        if (streamCtor != null) {
            val outBytes = ByteArrayOutputStream()
            val errBytes = ByteArrayOutputStream()
            val out = PrintStream(outBytes, true, "UTF-8")
            val err = PrintStream(errBytes, true, "UTF-8")
            val main = streamCtor.newInstance(out, err, false)
            val ok = try {
                compile.invoke(main, args as Any) as? Boolean ?: false
            } catch (e: InvocationTargetException) {
                err.println(e.cause?.toString() ?: e.toString())
                false
            } catch (e: Throwable) {
                err.println(e.toString())
                false
            } finally {
                out.flush()
                err.flush()
            }
            return ok to (outBytes.toString("UTF-8") + errBytes.toString("UTF-8"))
        }
        error("The compiler's Main class has no usable constructor.")
    }

    private fun runD8(loader: ClassLoader, args: Array<String>): String {
        val cls = loader.loadClass("com.android.tools.r8.D8")
        val main = cls.getMethod("main", Class.forName("[Ljava.lang.String;"))
        val oldOut = System.out
        val oldErr = System.err
        val outBytes = ByteArrayOutputStream()
        val errBytes = ByteArrayOutputStream()
        val out = PrintStream(outBytes, true, "UTF-8")
        val err = PrintStream(errBytes, true, "UTF-8")
        System.setOut(out)
        System.setErr(err)
        var failure: Throwable? = null
        try {
            main.invoke(null, args as Any)
        } catch (e: InvocationTargetException) {
            failure = e.cause ?: e
        } catch (e: Throwable) {
            failure = e
        } finally {
            out.flush()
            err.flush()
            System.setOut(oldOut)
            System.setErr(oldErr)
        }
        val text = (outBytes.toString("UTF-8") + errBytes.toString("UTF-8")).trim()
        if (failure != null) {
            error("D8 failed:\n" + listOf(text, failure.message ?: failure.toString()).filter { it.isNotBlank() }.joinToString("\n").take(8000))
        }
        return text
    }
}
