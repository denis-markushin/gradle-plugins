package org.demalab.gradle.openapi

import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.api.tasks.SourceSet
import org.gradle.api.tasks.SourceSetContainer
import org.gradle.api.tasks.bundling.Jar
import org.gradle.kotlin.dsl.create
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.register

/**
 * +----------------------------------------------------------+
 * | Turns every OpenAPI spec under the docs tree into its    |
 * | own source set, jars and Maven publication, so each      |
 * | service contract is released as a separate artifact.     |
 * +----------------------------------------------------------+
 */
abstract class ContractsPlugin : Plugin<Project> {

    override fun apply(target: Project): Unit = with(target) {
        plugins.apply("org.demalab.kotlin")
        plugins.apply("maven-publish")
        val ext = extensions.create<ContractsExtension>(ContractsExtension.NAME)
        ext.root.convention(layout.projectDirectory.dir("docs/microservices"))
        ext.packageRoot.convention(ext.group)
        afterEvaluate {
            if (!ext.group.isPresent) throw GradleException("Property openapiContracts.group is not set in project $path")
            contracts(ext.root.get().asFile).forEach { register(it, ext.group.get()) }
        }
    }

    private fun Project.register(contract: Contract, group: String) {
        val sourceSet = extensions.getByType<SourceSetContainer>().create(contract.name)
        val jar = tasks.register<Jar>("${contract.name}Jar") {
            archiveBaseName.set(contract.artifact)
            archiveVersion.set(contract.version)
            from(sourceSet.output)
        }
        val sources = tasks.register<Jar>("${contract.name}SourcesJar") {
            archiveBaseName.set(contract.artifact)
            archiveVersion.set(contract.version)
            archiveClassifier.set("sources")
            from(sourceSet.allSource)
        }
        extensions.getByType<PublishingExtension>().publications.create<MavenPublication>(contract.name) {
            groupId = group
            artifactId = contract.artifact
            version = contract.version
            artifact(jar)
            artifact(sources)
        }
    }
}
