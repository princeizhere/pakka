package app.pakka.llm

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Finds on-device model files. Pakka has no INTERNET permission, so models arrive one of two ways:
 *  1. `adb push model.litertlm /sdcard/Android/data/app.pakka/files/models/`
 *  2. picked once with the system file picker (Storage Access Framework) and copied in.
 */
class ModelStore(private val context: Context) {

    /** Sideload folder (adb push). */
    val pushDir: File? get() = context.getExternalFilesDir("models")
    /** Private copy of a model picked in the app. */
    private val importDir: File get() = File(context.filesDir, "models").apply { mkdirs() }

    private fun all(ext: String): List<File> =
        listOfNotNull(pushDir, importDir).flatMap { d -> d.listFiles { f -> f.name.endsWith(ext, ignoreCase = true) }.orEmpty().toList() }

    /** The LiteRT-LM model, preferring a Gemma build when several are present. */
    fun litertlm(): File? = all(".litertlm").sortedByDescending { it.name.contains("gemma", true) }.firstOrNull()

    /** A sherpa-onnx speech model folder (contains tokens.txt + model .onnx). */
    fun speechDir(): File? =
        listOfNotNull(pushDir, importDir).flatMap { d -> d.listFiles { f -> f.isDirectory }.orEmpty().toList() }
            .firstOrNull { File(it, "tokens.txt").exists() && it.listFiles { f -> f.name.endsWith(".onnx") }.orEmpty().isNotEmpty() }

    /** Manifest for the NPU model bundle (snapdragon flavour). */
    fun npuManifest(): File? = listOfNotNull(pushDir, importDir).map { File(it, "npu/pakka-npu.json") }.firstOrNull { it.exists() }

    /** Copy a user-picked model into private storage. Returns the new file. */
    suspend fun import(uri: Uri, name: String): File = withContext(Dispatchers.IO) {
        val out = File(importDir, name)
        val tmp = File(importDir, "$name.part")
        context.contentResolver.openInputStream(uri)!!.use { input -> tmp.outputStream().use { input.copyTo(it, 1 shl 20) } }
        check(tmp.renameTo(out)) { "Couldn't save the model" }
        out
    }
}
