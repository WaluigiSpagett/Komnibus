package uy.kohesive.injekt.api

import java.lang.reflect.ParameterizedType
import java.lang.reflect.Type

interface TypeReference<T> {
    val type: Type
}

abstract class FullTypeReference<T> protected constructor() : TypeReference<T> {
    override val type: Type = javaClass.genericSuperclass.let { superClass ->
        if (superClass is ParameterizedType) {
            superClass.actualTypeArguments[0]
        } else {
            Any::class.java
        }
    }
}

interface InjektFactory {
    fun <T : Any> getInstance(forType: Type): T
    fun <T : Any> getInstance(forType: TypeReference<T>): T
    fun <T : Any> get(clazz: Class<T>): T
}

interface InjektRegistrar {
    fun <T : Any> register(clazz: Class<T>, instance: T)
    fun <T : Any> addSingleton(forType: TypeReference<T>, singleInstance: T)
}

interface InjektScope : InjektFactory, InjektRegistrar

abstract class InjektMain {
    abstract fun InjektRegistrar.registerInjectables()
}
