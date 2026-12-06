-keepattributes *Annotation*
-keep class com.folio.files.data.db.** { *; }
-keep class com.folio.files.update.** { *; }
-keep class com.folio.files.media.** { *; }
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-dontwarn com.folio.files.**
