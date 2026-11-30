# Room entities are accessed via generated code; keep names for backup JSON clarity.
-keep class com.kasbokar.radar.data.** { *; }

# RADAR Research wire DTOs (kotlinx.serialization) — keep for safety; small package.
-keep class com.kasbokar.radar.research.** { *; }
