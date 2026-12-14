# archive7z consumer rules
# The JNI layer looks up these classes / methods by name from C++.
# R8 must not rename or strip them, otherwise extraction crashes at runtime
# with NoSuchMethodError only in release builds.
-keep class com.galstruo.archive7z.** { *; }
-keepclasseswithmembernames class * { native <methods>; }