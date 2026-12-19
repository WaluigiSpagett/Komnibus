package uy.kohesive.injekt

import java.util.concurrent.ConcurrentHashMap

/**
 * Minimal clean-room Injekt registry shim so Mihon extensions calling
 * `Injekt.get<NetworkHelper>()` or `injectLazy()` resolve Komibus host services cleanly.
 */
object Injekt {
    private val singletons = ConcurrentHashMap<Class<*>, Any>()

    fun <T : Any> register(clazz: Class<T>, instance: T) {
        singletons[clazz] = instance
    }

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> get(clazz: Class<T>): T =
        singletons[clazz] as? T
            ?: error("No service registered in Komibus Mihon bridge for ${clazz.name}")

    inline fun <reified T : Any> get(): T = get(T::class.java)
}

inline fun <reified T : Any> injectLazy(): Lazy<T> = lazy { Injekt.get(T::class.java) }
