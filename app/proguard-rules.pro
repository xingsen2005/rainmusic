# 保留数据模型（Gson 反射解析领域模型）
-keep class com.xingsen.rainmusic.data.model.** { *; }

# 许可数据解析模型：字段名即 JSON 的 key，R8 重命名会让解析结果静默变空。
# 原先写的是 data.license.**，该包已不存在（解析类在 data 包内），release 包会丢失整份许可清单。
-keep class com.xingsen.rainmusic.data.RawBundle { *; }
-keep class com.xingsen.rainmusic.data.RawLibrary { *; }

# Gson 需要泛型签名（Map<String, String> / List<RawLibrary>）
-keepattributes Signature

# Media3 / Compose 由 consumer rules 处理，此处不额外 keep。
