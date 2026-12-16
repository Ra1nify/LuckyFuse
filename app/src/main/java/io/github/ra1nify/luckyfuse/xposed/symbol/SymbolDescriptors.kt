package io.github.ra1nify.luckyfuse.xposed.symbol

import org.json.JSONArray
import org.json.JSONObject
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/** Symbol descriptors cached and restored by the symbol pipeline. */

/** Fully qualified class name. */
data class ClassDescriptor(val className: String) {

    fun restore(classLoader: ClassLoader): Class<*>? =
        runCatching { Class.forName(className, false, classLoader) }.getOrNull()

    fun toJson(): JSONObject = JSONObject().put(KEY_CLASS, className)

    companion object {
        private const val KEY_CLASS = "class"

        fun of(clazz: Class<*>): ClassDescriptor = ClassDescriptor(clazz.name)

        fun fromJson(obj: JSONObject?): ClassDescriptor? {
            val name = obj?.optString(KEY_CLASS, "").orEmpty()
            return if (name.isEmpty()) null else ClassDescriptor(name)
        }
    }
}

/** Method descriptor; restore validates class, params, return type and static requirement. */
data class MethodDescriptor(
    val className: String,
    val methodName: String,
    val returnType: String,
    val parameterTypes: List<String>
) {

    fun restore(classLoader: ClassLoader, requireStatic: Boolean = true): Method? {
        val clazz = ClassDescriptor(className).restore(classLoader) ?: return null
        val params = parameterTypes.map { DescriptorTypes.resolve(it, classLoader) ?: return null }
        val method = runCatching {
            clazz.getDeclaredMethod(methodName, *params.toTypedArray())
        }.getOrNull() ?: return null
        if (method.returnType.name != returnType) return null
        if (requireStatic && !Modifier.isStatic(method.modifiers)) return null
        runCatching { method.isAccessible = true }
        return method
    }

    fun toJson(): JSONObject = JSONObject()
        .put(KEY_CLASS, className)
        .put(KEY_METHOD, methodName)
        .put(KEY_RETURN, returnType)
        .put(KEY_PARAMS, JSONArray(parameterTypes))

    companion object {
        private const val KEY_CLASS = "class"
        private const val KEY_METHOD = "method"
        private const val KEY_RETURN = "return"
        private const val KEY_PARAMS = "params"

        fun of(method: Method): MethodDescriptor = MethodDescriptor(
            className = method.declaringClass.name,
            methodName = method.name,
            returnType = method.returnType.name,
            parameterTypes = method.parameterTypes.map { it.name }
        )

        fun fromJson(obj: JSONObject?): MethodDescriptor? {
            if (obj == null) return null
            val className = obj.optString(KEY_CLASS, "")
            val methodName = obj.optString(KEY_METHOD, "")
            val returnType = obj.optString(KEY_RETURN, "")
            if (className.isEmpty() || methodName.isEmpty() || returnType.isEmpty()) return null
            val params = obj.optJSONArray(KEY_PARAMS)?.let { arr ->
                (0 until arr.length()).map { arr.optString(it) }
            }.orEmpty()
            return MethodDescriptor(className, methodName, returnType, params)
        }
    }
}

/** Field descriptor: class, name and declared type. */
data class FieldDescriptor(
    val className: String,
    val fieldName: String,
    val fieldType: String
) {

    fun restore(classLoader: ClassLoader): Field? {
        val clazz = ClassDescriptor(className).restore(classLoader) ?: return null
        val field = runCatching { clazz.getDeclaredField(fieldName) }.getOrNull() ?: return null
        if (field.type.name != fieldType) return null
        runCatching { field.isAccessible = true }
        return field
    }

    fun toJson(): JSONObject = JSONObject()
        .put(KEY_CLASS, className)
        .put(KEY_FIELD, fieldName)
        .put(KEY_TYPE, fieldType)

    companion object {
        private const val KEY_CLASS = "class"
        private const val KEY_FIELD = "field"
        private const val KEY_TYPE = "type"

        fun of(field: Field): FieldDescriptor = FieldDescriptor(
            className = field.declaringClass.name,
            fieldName = field.name,
            fieldType = field.type.name
        )

        fun fromJson(obj: JSONObject?): FieldDescriptor? {
            if (obj == null) return null
            val className = obj.optString(KEY_CLASS, "")
            val fieldName = obj.optString(KEY_FIELD, "")
            val fieldType = obj.optString(KEY_TYPE, "")
            if (className.isEmpty() || fieldName.isEmpty() || fieldType.isEmpty()) return null
            return FieldDescriptor(className, fieldName, fieldType)
        }
    }
}

/** Type-name / Class resolution shared by descriptors (primitives never touch the loader). */
object DescriptorTypes {

    fun resolve(name: String, classLoader: ClassLoader): Class<*>? = when (name) {
        "int" -> java.lang.Integer.TYPE
        "long" -> java.lang.Long.TYPE
        "boolean" -> java.lang.Boolean.TYPE
        "short" -> java.lang.Short.TYPE
        "byte" -> java.lang.Byte.TYPE
        "char" -> java.lang.Character.TYPE
        "float" -> java.lang.Float.TYPE
        "double" -> java.lang.Double.TYPE
        "void" -> java.lang.Void.TYPE
        else -> runCatching { Class.forName(name, false, classLoader) }.getOrNull()
    }

    /** Descriptor name for a parameter type: primitives keep their short JVM name. */
    fun nameOf(type: Class<*>): String = type.name
}
