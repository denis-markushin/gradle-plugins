package org.demalab.gradle.openapi

/**
 * +----------------------------------------------------------+
 * | Fixed openapi-generator settings shared by every spec:   |
 * | a blocking Spring HTTP interface client on Jackson 3,    |
 * | with nothing generated that the compiler does not need.  |
 * +----------------------------------------------------------+
 */
internal object Generator {

    const val NAME = "kotlin-spring"

    private const val NO_FILE = "none"

    fun options(): Map<String, String> = mapOf(
        "library" to "spring-declarative-http-interface",
        "useSpringBoot4" to "true",
        "useJackson3" to "true",
        "reactive" to "false",
        "useFlowForArrayReturnType" to "false",
        "annotationLibrary" to "none",
        "documentationProvider" to "none",
        "useBeanValidation" to "false",
        "generateJsonIncludeAnnotations" to "true",
        "serializableModel" to "false",
        "useTags" to "true",
        "openApiNullable" to "false",
    )

    fun properties(): Map<String, String> = mapOf("apis" to "", "models" to "", "supportingFiles" to NO_FILE)
}
