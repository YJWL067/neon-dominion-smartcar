# Secret values are never constants in the APK. Release builds still obfuscate
# implementation names to reduce unnecessary metadata exposure.
-renamesourcefileattribute SourceFile
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault

# Huawei Cloud OBS Android SDK uses reflection for request/response models.
-keep class com.obs.services.** { *; }
-keep class com.obs.log.** { *; }
-keep class com.jamesmurty.utils.** { *; }
