package org.demalab.gradle.openapi

import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property

/**
 * +----------------------------------------------------------+
 * | Settings of the contracts plugin: the docs tree to scan  |
 * | for specs and the coordinates the clients are published  |
 * | under.                                                   |
 * +----------------------------------------------------------+
 */
abstract class ContractsExtension {

    abstract val root: DirectoryProperty

    abstract val group: Property<String>

    abstract val packageRoot: Property<String>

    companion object {
        const val NAME = "openapiContracts"
    }
}
