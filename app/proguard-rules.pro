-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep class com.booru.app.core.database.** { *; }
-dontwarn androidx.room.paging.**

-keep class com.booru.app.core.model.** { *; }
-keepclassmembers class com.booru.app.core.model.** { *; }
-keep class com.booru.app.feature.update.AppUpdateInfo { *; }
-keepclassmembers class com.booru.app.feature.update.AppUpdateInfo { *; }

-dontwarn okhttp3.**
-dontwarn okio.**

-dontwarn coil3.**

-dontwarn androidx.media3.**

-dontwarn org.jsoup.**

-dontwarn androidx.security.crypto.**

-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
