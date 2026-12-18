# R8 / ProGuard keep rules for Velora.
# Every rule below is scoped to a concrete runtime reflection or JNI contract.

# ------------------------------------------------------------------------------
# 1. Stack trace line numbers (keep source file names hidden)
# ------------------------------------------------------------------------------
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# ------------------------------------------------------------------------------
# 2. Room database (entities, DAOs, generated *_Impl classes)
# ------------------------------------------------------------------------------
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**
-keep @androidx.room.Entity class *
-keep @androidx.room.Fts4 class *
-keep @androidx.room.DatabaseView class *
-keep class com.ayomidade.journal.android.data.local.**_Impl { *; }
-keepclassmembers class * {
    @androidx.room.TypeConverter *;
}

# ------------------------------------------------------------------------------
# 3. SQLCipher (JNI callbacks and native SQLite wrapper)
# ------------------------------------------------------------------------------
-keep,includedescriptorclasses class net.zetetic.database.** { *; }
-keep,includedescriptorclasses class net.sqlcipher.** { *; }
-dontwarn net.sqlcipher.**

# ------------------------------------------------------------------------------
# 4. kotlinx.serialization (backup JSON, PIN vault payloads, Navigation routes)
# ------------------------------------------------------------------------------
-keepattributes *Annotation*, InnerClasses, EnclosingMethod, Signature
-keep,includedescriptorclasses class com.ayomidade.journal.android.backup.**$$serializer { *; }
-keep,includedescriptorclasses class com.ayomidade.journal.android.ui.navigation.**$$serializer { *; }
-keep,includedescriptorclasses class com.ayomidade.journal.android.security.**$$serializer { *; }
-keepclassmembers class com.ayomidade.journal.android.backup.** {
    *** Companion;
}
-keepclassmembers class com.ayomidade.journal.android.ui.navigation.** {
    *** Companion;
}
-keepclassmembers class com.ayomidade.journal.android.security.** {
    *** Companion;
}
-keepclasseswithmembers class * {
    @kotlinx.serialization.SerialName <fields>;
}
-keep,includedescriptorclasses class *$$serializer {
    kotlinx.serialization.descriptors.SerialDescriptor descriptor;
}
-keepclassmembers class *$$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclassmembers class * {
    kotlinx.serialization.KSerializer serializer(...);
}
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}
-if @kotlinx.serialization.Serializable class **
-keepclasseswithmembers class <1>$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep @kotlinx.serialization.Serializable class com.ayomidade.journal.android.ui.navigation.** { *; }

# ------------------------------------------------------------------------------
# 5. Android manifest entry points (Application, Activity, Receivers, Widget)
# ------------------------------------------------------------------------------
-keep public class com.ayomidade.journal.android.VeloraApplication
-keep public class com.ayomidade.journal.android.MainActivity
-keep public class com.ayomidade.journal.android.reminders.ReminderAlarmReceiver
-keep public class com.ayomidade.journal.android.reminders.ReminderRescheduleReceiver
-keep public class com.ayomidade.journal.android.widget.QuickCaptureWidgetProvider
-keep public class com.ayomidade.journal.android.backup.AutomaticBackupWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
