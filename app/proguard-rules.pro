# 默认 ProGuard 规则：Compose / Kotlin 由官方规则处理，这里只保留必要条目。

# 保留 BuildConfig 版本信息（关于页使用反射以外的方式读取，仍保留以防裁剪异常）
-keep class person.lancelotgaronne.gstickers.BuildConfig { *; }

# org.json 由 Android 平台提供
-dontwarn org.json.**
