package com.isro.itantra.ml

import android.content.Context
import com.isro.itantra.codec.LanguageRegistry
import com.isro.itantra.codec.LanguageSpec
import org.json.JSONObject
import java.io.File

data class LanguagePackInfo(
    val spec: LanguageSpec,
    val sttModelName: String,
    val ttsModelName: String,
    val approxSizeMb: Int,
    val isInstalledLocally: Boolean
)

/**
 * Manages the 10 Indian languages + English modular INT8 ONNX language packs.
 * Defaults (en, hi, ta) resolve from assets/models or filesDir/models; remaining 8 packs
 * are swappable from external/app-private filesDir/models/<pack>.
 */
class LanguagePackRegistry(private val context: Context) {

    fun listPacks(): List<LanguagePackInfo> {
        val modelsRoot = File(context.filesDir, "models")
        val jsonStr = context.assets.open("models/language_packs.json").bufferedReader().use { it.readText() }
        val root = JSONObject(jsonStr)
        val arr = root.getJSONArray("language_packs")
        val assetList = context.assets.list("models")?.toSet() ?: emptySet()

        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val langId = obj.getInt("lang_id")
                val spec = LanguageRegistry.fromId(langId)
                val sttDir = obj.getString("stt_model")
                val ttsDir = obj.getString("tts_model")
                val sizeMb = obj.getInt("approx_size_mb")
                val installed = File(modelsRoot, sttDir).exists() || assetList.contains(sttDir)
                add(
                    LanguagePackInfo(
                        spec = spec,
                        sttModelName = sttDir,
                        ttsModelName = ttsDir,
                        approxSizeMb = sizeMb,
                        isInstalledLocally = installed
                    )
                )
            }
        }
    }

    fun resolveModelDir(modelFolderName: String): File {
        val localDir = File(context.filesDir, "models/$modelFolderName")
        if (localDir.exists()) return localDir
        return File(context.filesDir, "models_cache/$modelFolderName")
    }

    fun ensureBundledAssetsExtracted(assetFolder: String = "models"): File {
        val targetRoot = File(context.filesDir, "models_cache")
        if (!targetRoot.exists()) targetRoot.mkdirs()
        val entries = context.assets.list(assetFolder) ?: return targetRoot
        for (name in entries) {
            val subPath = "$assetFolder/$name"
            val children = context.assets.list(subPath)
            if (children.isNullOrEmpty()) {
                val outFile = File(targetRoot, name)
                if (!outFile.exists()) {
                    context.assets.open(subPath).use { input ->
                        outFile.outputStream().use { output -> input.copyTo(output) }
                    }
                }
            }
        }
        return targetRoot
    }
}
