# Winlator (LGPL-2.1) keep rules, applied to the app's R8 run.
# Upstream builds with -dontobfuscate; we scope the same idea to
# com.winlator.** only: JNI (native methods + callbacks by name),
# reflection in xserver request/extension dispatch, and layout-inflated
# custom widgets all need the original class/member names.
-keep class com.winlator.** { *; }
-keepclasseswithmembernames class * { native <methods>; }
-keep class com.github.luben.zstd.** { *; }
-dontwarn com.github.luben.zstd.**
