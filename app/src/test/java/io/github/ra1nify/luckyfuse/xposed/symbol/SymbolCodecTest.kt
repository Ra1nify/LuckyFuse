package io.github.ra1nify.luckyfuse.xposed.symbol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SymbolCodecTest {

    @Test
    fun methodDescriptorJsonRoundTrip() {
        val descriptor = MethodDescriptor(
            className = "com.example.Host",
            methodName = "check",
            returnType = "boolean",
            parameterTypes = listOf("int", "java.lang.String", "[I")
        )
        assertEquals(descriptor, MethodDescriptor.fromJson(descriptor.toJson()))
    }

    @Test
    fun classAndFieldDescriptorJsonRoundTrip() {
        val clazz = ClassDescriptor("com.example.Host\$Inner")
        assertEquals(clazz, ClassDescriptor.fromJson(clazz.toJson()))

        val field = FieldDescriptor("com.example.Host", "flag", "boolean")
        assertEquals(field, FieldDescriptor.fromJson(field.toJson()))
    }

    @Test
    fun descriptorFromJsonRejectsEmpty() {
        assertNull(ClassDescriptor.fromJson(null))
        assertNull(MethodDescriptor.fromJson(null))
        assertNull(FieldDescriptor.fromJson(null))
    }

    @Test
    fun hookPointsJsonRoundTrip() {
        val points = listOf(
            HookPoint("gate", HookPointStatus.FOUND, "hooked"),
            HookPoint("toast", HookPointStatus.MISSING, "no match"),
            HookPoint("optional-point", HookPointStatus.OPTIONAL)
        )
        assertEquals(points, HookPointReport.pointsFromJson(HookPointReport.pointsToJson(points)))
    }

    @Test
    fun primitiveTypesResolveWithoutClassLoader() {
        val ld = this.javaClass.classLoader!!
        assertEquals(java.lang.Integer.TYPE, DescriptorTypes.resolve("int", ld))
        assertEquals(java.lang.Boolean.TYPE, DescriptorTypes.resolve("boolean", ld))
        assertEquals(java.lang.Void.TYPE, DescriptorTypes.resolve("void", ld))
    }
}
