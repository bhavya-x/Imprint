package com.photomemory.core.util

import android.content.Context
import com.photomemory.core.model.ModelAsset
import java.io.File
import java.io.FileOutputStream

object AssetUtils {

    /** Read an asset fully into a byte array (use for small assets such as tokenizer files). */
    fun readAssetBytes(context: Context, assetPath: String): ByteArray =
        context.assets.open(assetPath).use { it.readBytes() }

    /** Copy an asset to the app's no-backup files directory the first time it's accessed.
     *  ONNX Runtime + MediaPipe expect a real filesystem path. */
    fun stageAssetToFile(context: Context, assetPath: String): File {
        val outDir = File(context.noBackupFilesDir, "models").apply { if (!exists()) mkdirs() }
        val out = File(outDir, assetPath.substringAfterLast('/'))
        if (out.exists() && out.length() > 0) return out
        context.assets.open(assetPath).use { input ->
            FileOutputStream(out).use { output -> input.copyTo(output) }
        }
        return out
    }

    fun stageModel(context: Context, model: ModelAsset): File = stageAssetToFile(context, model.assetPath)

    fun hasModel(context: Context, model: ModelAsset): Boolean = runCatching {
        context.assets.open(model.assetPath).close()
        true
    }.getOrDefault(false)

    fun missingModels(context: Context): List<ModelAsset> =
        ModelAsset.ALL.filter { !hasModel(context, it) }
}
