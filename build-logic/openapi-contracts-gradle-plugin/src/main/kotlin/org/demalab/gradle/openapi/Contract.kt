package org.demalab.gradle.openapi

import org.yaml.snakeyaml.Yaml
import java.io.File

/**
 * +----------------------------------------------------------+
 * | One OpenAPI spec of one service: where it lives, which   |
 * | version it declares and the names derived from it for    |
 * | the artifact, the Gradle objects and the generated code. |
 * +----------------------------------------------------------+
 */
data class Contract(val product: String, val service: String, val spec: File, val version: String) {

    val artifact: String get() = "$product-$service-client"

    val name: String get() = camel(product) + camel(service).replaceFirstChar { it.uppercase() }

    fun pkg(root: String): String = "$root.$product.${service.replace("-", "")}"

    private fun camel(text: String): String =
        text.split("-").mapIndexed { index, word -> if (index == 0) word else word.replaceFirstChar { it.uppercase() } }.joinToString("")
}

fun contracts(root: File): List<Contract> =
    directories(root).flatMap { product ->
        directories(product).mapNotNull { service ->
            File(service, "api/openapi/${service.name}.yaml").takeIf { it.isFile }
                ?.let { Contract(product.name, service.name, it, version(it)) }
        }
    }

private fun directories(parent: File): List<File> =
    parent.listFiles { file -> file.isDirectory && !file.name.startsWith("_") }.orEmpty().sortedBy { it.name }

private fun version(spec: File): String {
    val document = spec.reader().use { Yaml().load<Any?>(it) } as? Map<*, *>
    val info = document?.get("info") as? Map<*, *>
    return info?.get("version")?.toString() ?: error("Spec has no info version: ${spec.path}")
}
