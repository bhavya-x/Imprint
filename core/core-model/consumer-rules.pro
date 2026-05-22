# Keep serializable classes
-keepclassmembers class * {
    @kotlinx.serialization.SerialName <fields>;
}
