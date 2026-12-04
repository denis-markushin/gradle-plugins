package org.demalab.gradle.openapi

import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.nodes.MappingNode
import org.yaml.snakeyaml.nodes.Node
import org.yaml.snakeyaml.nodes.ScalarNode
import java.io.File

/**
 * One OpenAPI spec of one service: where it lives, which version it declares and the names derived
 * from it for the artifact, the Gradle objects and the generated code.
 */
internal data class Contract(
    val product: String,
    val service: String,
    val spec: File,
    val version: String
) {

    val artifact: String get() = "$product-$service-client"

    val name: String get() = camel(product) + camel(service).replaceFirstChar { it.uppercase() }

    fun pkg(root: String): String = "$root.${product.replace("-", "")}.${service.replace("-", "")}"

    private fun camel(text: String): String =
        text.split("-").mapIndexed { index, word -> if (index == 0) word else word.replaceFirstChar { it.uppercase() } }.joinToString("")
}

internal fun contracts(root: File): List<Contract> =
    directories(root).flatMap { product ->
        directories(product).mapNotNull { service ->
            File(service, "api/openapi/${service.name}.yaml").takeIf { it.isFile }
                ?.let { Contract(product.name, service.name, it, version(it)) }
        }
    }.also { unique(it) }

private fun unique(contracts: List<Contract>) {
    clash(contracts, "contract name") { it.name }
    clash(contracts, "package") { it.pkg("") }
}

private fun clash(contracts: List<Contract>, kind: String, key: (Contract) -> String) {
    contracts.groupBy(key).values.firstOrNull { it.size > 1 }?.let { clash ->
        error("Specs ${clash.joinToString(" and ") { it.spec.path }} map to the same $kind ${key(clash.first())}")
    }
}

private fun directories(parent: File): List<File> =
    parent.listFiles { file -> file.isDirectory && !file.name.startsWith("_") }.orEmpty().sortedBy { it.name }

private fun version(spec: File): String = version(spec.readText(), spec.path)

internal fun version(text: String, origin: String): String {
    val document = Yaml().compose(text.reader()) as? MappingNode
    val info = document?.let { child(it, "info") } as? MappingNode
    val version = info?.let { child(it, "version") } as? ScalarNode
    return version?.value ?: error("Spec has no info version: $origin")
}

private fun child(node: MappingNode, key: String): Node? =
    node.value.firstOrNull { (it.keyNode as? ScalarNode)?.value == key }?.valueNode
