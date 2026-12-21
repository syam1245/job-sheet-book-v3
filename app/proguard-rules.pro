# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# Release safety attributes for Gson, reflection, and annotations
-keepattributes Signature, *Annotation*, InnerClasses, EnclosingMethod

# ═══════════════════════════════════════════════════════
#  Room — keep all entities, DAOs, and query projection classes
# ═══════════════════════════════════════════════════════
-keep class * extends androidx.room.RoomDatabase
-keep class * extends androidx.room.RoomOpenHelper
-keep @androidx.room.Dao interface * { *; }
-keep @androidx.room.Entity class * { *; }

# Room query projection / result classes (NOT @Entity but mapped by Room via reflection)
-keep class com.example.jobsheetbook.data.local.dao.DashboardSummaryCounts { *; }
-keep class com.example.jobsheetbook.data.local.dao.JobWithDeliveredAt { *; }

# Room TypeConverters — Gson TypeToken uses reflection on generic signatures
-keep class com.example.jobsheetbook.data.local.Converters { *; }

# ═══════════════════════════════════════════════════════
#  Gson — keep serialized fields and TypeToken generic signatures
# ═══════════════════════════════════════════════════════
-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
}
# Keep @Keep-annotated classes (Gson data classes with @SerializedName)
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}

# ═══════════════════════════════════════════════════════
#  App data layer — keep only reflection/serialization targets
# ═══════════════════════════════════════════════════════
-keep class com.example.jobsheetbook.data.local.entities.** { *; }
-keep class com.example.jobsheetbook.data.repository.ChipLevelInfo { *; }
-keep class com.example.jobsheetbook.data.repository.PartsOrderState { *; }
-keep class com.example.jobsheetbook.data.repository.JobNotificationState { *; }

# ═══════════════════════════════════════════════════════
#  Domain models (Gson / Room serialized models only)
# ═══════════════════════════════════════════════════════
-keep class com.example.jobsheetbook.domain.models.** { *; }

# ═══════════════════════════════════════════════════════
#  Hilt / WorkManager
# ═══════════════════════════════════════════════════════
-keep @androidx.hilt.work.HiltWorker class * { *; }
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# ═══════════════════════════════════════════════════════
#  Firebase / Firestore — rely on bundled consumer rules
# ═══════════════════════════════════════════════════════
-dontwarn com.google.firebase.**

# ═══════════════════════════════════════════════════════
#  Kotlin enums (prevent R8 from optimizing away enum entries)
# ═══════════════════════════════════════════════════════
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# ═══════════════════════════════════════════════════════
#  Gson TypeToken — keep generic signatures for deserialization
# ═══════════════════════════════════════════════════════
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken
