@file:JvmName("InjektKt")

package uy.kohesive.injekt

import uy.kohesive.injekt.api.FullTypeReference
import uy.kohesive.injekt.api.InjektScope
import uy.kohesive.injekt.api.TypeReference
import java.lang.reflect.ParameterizedType
import java.lang.reflect.Type
import java.util.concurrent.ConcurrentHashMap

/**
 * Clean-room binary-compatible Injekt ABI bridge so compiled Mihon/Tachiyomi extensions
 * calling `InjektKt.getInjekt().get(FullTypeReference)` or `injectLazy<T>()` resolve cleanly.
 */
@JvmField
val Injekt: InjektScope = DefaultInjektScope()

class DefaultInjektScope : InjektScope {
    private val singletons = ConcurrentHashMap<Type, Any>()

    override fun <T : Any> register(clazz: Class<T>, instance: T) {
        singletons[clazz] = instance
    }

    override fun <T : Any> addSingleton(forType: TypeReference<T>, singleInstance: T) {
        singletons[forType.type] = singleInstance
        (forType.type as? Class<*>)?.let { singletons[it] = singleInstance }
    }

    @Suppress("UNCHECKED_CAST")
    override fun <T : Any> getInstance(forType: Type): T {
        singletons[forType]?.let { return it as T }
        val raw = when (forType) {
            is Class<*> -> forType
            is ParameterizedType -> forType.rawType as? Class<*>
            else -> null
        }
        if (raw != null) {
            singletons[raw]?.let { return it as T }
            singletons.entries.firstOrNull { (k, _) ->
                (k as? Class<*>)?.let { raw.isAssignableFrom(it) } == true
            }?.value?.let { return it as T }
        }
        error("No service registered in Komibus Mihon bridge for $forType")
    }

    override fun <T : Any> getInstance(forType: TypeReference<T>): T = getInstance(forType.type)

    override fun <T : Any> get(clazz: Class<T>): T = getInstance(clazz)
}

inline fun <reified T : Any> InjektScope.get(): T = getInstance(object : FullTypeReference<T>() {})

inline fun <reified T : Any> injectLazy(): Lazy<T> = lazy {
    Injekt.getInstance(object : FullTypeReference<T>() {})
}
