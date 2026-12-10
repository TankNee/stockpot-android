# kotlinx.serialization：账本模型的序列化器必须留名字和字段，
# 否则 R8 之后读不出 ledger.json —— 这是记账 App 最不能坏的东西。
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**

# 生成的 $$serializer 类整体保留（含描述符里的字段名）
-keep,includedescriptorclasses class cn.neeto.stockpot.**$$serializer { *; }

# data class 的字段名就是 JSON 的 key
-keepclassmembers class cn.neeto.stockpot.core.model.** {
    <fields>;
}

-keepclassmembers class cn.neeto.stockpot.core.model.** {
    *** Companion;
}
-keepclasseswithmembers class cn.neeto.stockpot.core.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# AI 会话（ChatMessage / Block 的 sealed 多态）也在序列化。这里是粗口径保留：
# 坏的方式很安静——聊天记录读不出来、或者 $type 对不上号，
# 用户只看到「AI 页打不开」，而AI 那几个类加起来也就几十 KB，不值得在这里赌。
-keep class cn.neeto.stockpot.core.ai.** { *; }

# AI 会话（ChatMessage / Block 的 sealed 多态）也在序列化。这里是粗口径保留：
# 坏的方式很安静——聊天记录读不出来、或者 $type 对不上号，
# 用户只看到「AI 页打不开」，而AI 那几个类加起来也就几十 KB，不值得在这里赌。
-keep class cn.neeto.stockpot.core.ai.** { *; }
