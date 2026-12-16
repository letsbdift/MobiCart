# Preserve Firebase data models and reflection annotations
-keepattributes *Annotation*
-keepclassmembers class * {
    @com.google.firebase.firestore.DocumentId *;
    @com.google.firebase.firestore.PropertyName *;
}
-keep class com.mobicart.data.model.** { *; }
-dontwarn com.google.firebase.**
