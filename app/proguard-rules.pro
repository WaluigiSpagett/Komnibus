# Keep Komibus public extension & serialization contracts intact under R8
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-keep class app.komibus.source.api.** { *; }
-keep class app.komibus.core.model.** { *; }
