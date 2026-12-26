# ==============================================================================
# Komnibus R8 / ProGuard Release Hardening Rules
# ==============================================================================

-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod, SourceFile, LineNumberTable

# 1. Public Komnibus extension & domain contracts
-keep class app.komnibus.source.api.** { *; }
-keep class app.komnibus.core.model.** { *; }

# 2. Clean-room Mihon / Tachiyomi runtime ABI
# External extension APKs loaded via PathClassLoader bind reflectively to these host runtime types.
-keep class eu.kanade.tachiyomi.** { *; }
-keep class uy.kohesive.injekt.** { *; }
-keep class kotlin.** { *; }
-keep class kotlinx.coroutines.** { *; }
-keep class kotlinx.serialization.** { *; }
-keep class rx.** { *; }
-keep class org.jsoup.** { *; }
-keep class okhttp3.** { *; }
-keep class okio.** { *; }
-keep class com.squareup.zstd.** { *; }
-keep class org.brotli.dec.** { *; }
-keep class androidx.preference.** { *; }

# 3. Kotlinx Serialization (Navigation routes, Community Repos, Sync Snapshots, Sidecars)
-keepattributes RuntimeVisibleAnnotations, AnnotationDefault
-keep,includedescriptorclasses class app.komnibus.ui.**Route** { *; }
-keep,includedescriptorclasses class app.komnibus.engine.metadata.** { *; }
-keep,includedescriptorclasses class app.komnibus.engine.sync.** { *; }
-keep,includedescriptorclasses class app.komnibus.core.datastore.** { *; }
-keep,includedescriptorclasses class app.komnibus.engine.notes.** { *; }
-keep,includedescriptorclasses class app.komnibus.engine.smartpanel.SidecarPanelMap** { *; }
-keep,includedescriptorclasses class app.komnibus.source.mihon.Mihon** { *; }
-keep,includedescriptorclasses class app.komnibus.source.local.LocalFolderConfig** { *; }
-keep,includedescriptorclasses class app.komnibus.source.selfhosted.** { *; }
-keep,includedescriptorclasses class app.komnibus.source.quickjs.** { *; }
-keepclassmembers class **$Companion {
    *** serializer(...);
}

# 4. Native JNI Bridges (QuickJS sandbox & optional ONNX Runtime)
-keep class com.dokar.quickjs.** { *; }
-keep class ai.onnxruntime.** { *; }

# 5. Archive readers & optional server-side transitive annotations
-dontwarn org.apache.commons.compress.**
-dontwarn org.tukaani.xz.**
-dontwarn com.github.junrar.**
-dontwarn javax.annotation.**
-dontwarn javax.lang.model.**
-dontwarn org.slf4j.**
-dontwarn org.codehaus.mojo.animal_sniffer.**
-dontwarn rx.**
-dontwarn sun.misc.Unsafe
