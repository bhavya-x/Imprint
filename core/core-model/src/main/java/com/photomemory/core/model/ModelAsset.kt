package com.photomemory.core.model

/**
 * Compile-time safe model asset paths. All paths are relative to `assets/`.
 * Models ship inside the APK — they are NEVER downloaded at runtime.
 */
sealed class ModelAsset(val assetPath: String) {

    /** SigLIP image encoder ONNX (int8 or fp16). Input: NCHW [1,3,224,224]. Output: [1,512]. */
    data object SiglipImageEncoder : ModelAsset("models/siglip_image_encoder_int8.onnx")

    /** SigLIP text encoder ONNX. Input: input_ids [1,64] int64, attention_mask [1,64] int64. Output: [1,512]. */
    data object SiglipTextEncoder : ModelAsset("models/siglip_text_encoder_int8.onnx")

    /** SentencePiece BPE model used by the SigLIP tokenizer. */
    data object SiglipTokenizer : ModelAsset("models/siglip_tokenizer.model")

    /** MobileFaceNet ONNX. Input: NCHW [1,3,112,112]. Output: [1,128]. */
    data object MobileFaceNet : ModelAsset("models/mobilefacenet_int8.onnx")

    /** MediaPipe Face Detection (short-range) Tasks model. */
    data object FaceDetectionShortRange : ModelAsset("models/face_detection_short_range.tflite")

    companion object {
        val ALL: List<ModelAsset> = listOf(
            SiglipImageEncoder,
            SiglipTextEncoder,
            SiglipTokenizer,
            MobileFaceNet,
            FaceDetectionShortRange,
        )
    }
}
