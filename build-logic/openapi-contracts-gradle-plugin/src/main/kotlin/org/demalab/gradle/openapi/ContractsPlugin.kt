package org.demalab.gradle.openapi

import groovy.util.Node
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.repositories.MavenArtifactRepository
import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.api.publish.maven.tasks.PublishToMavenRepository
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.SourceSetContainer
import org.gradle.api.tasks.bundling.Jar
import org.gradle.kotlin.dsl.create
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.named
import org.gradle.kotlin.dsl.register
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import org.openapitools.generator.gradle.plugin.tasks.GenerateTask

/**
 * Turns every OpenAPI spec under the docs tree into its own source set, jars and Maven publication,
 * so each service contract is released as a separate artifact.
 */
abstract class ContractsPlugin : Plugin<Project> {

    override fun apply(target: Project): Unit = with(target) {
        plugins.apply("org.jetbrains.kotlin.jvm")
        plugins.apply("maven-publish")
        extensions.getByType<KotlinJvmProjectExtension>().jvmToolchain(VersionCatalog.JAVA_VERSION)
        val settings = extensions.create<ContractsExtension>(ContractsExtension.NAME)
        settings.root.convention(layout.projectDirectory.dir("docs/microservices"))
        settings.packageRoot.convention(settings.group)
        tasks.register<VerifyVersionsTask>("verifyContractVersions") {
            base.set(providers.gradleProperty("base"))
            root.set(settings.root)
            directory.set(layout.projectDirectory)
        }
        afterEvaluate {
            if (!settings.group.isPresent) throw GradleException("Property openapiContracts.group is not set in project $path")
            contracts(settings.root.get().asFile).forEach { register(it, settings.group.get(), settings.packageRoot.get()) }
        }
    }

    private fun Project.register(contract: Contract, group: String, packageRoot: String) {
        val sourceSet = extensions.getByType<SourceSetContainer>().create(contract.name)
        val output = layout.buildDirectory.dir("generated/openapi/${contract.product}-${contract.service}")
        val generate = tasks.register<GenerateTask>("${contract.name}Generate") {
            inputs.dir(contract.spec.parentFile).withPathSensitivity(PathSensitivity.RELATIVE)
            generatorName.set(Generator.NAME)
            inputSpec.set(contract.spec.absolutePath)
            outputDir.set(output)
            apiPackage.set(contract.pkg(packageRoot) + ".api")
            modelPackage.set(contract.pkg(packageRoot) + ".model")
            configOptions.set(Generator.options())
            globalProperties.set(Generator.properties())
            generateApiDocumentation.set(false)
            generateModelDocumentation.set(false)
            generateApiTests.set(false)
            generateModelTests.set(false)
        }
        extensions.getByType<KotlinJvmProjectExtension>().sourceSets.getByName(contract.name).kotlin
            .srcDir(output.map { it.dir("src/main/kotlin") })
        tasks.named("compile${cap(contract.name)}Kotlin") { dependsOn(generate) }
        dependencies.add("${contract.name}Implementation", dependencies.platform(VersionCatalog.SPRING_BOOT_BOM_DEP))
        RUNTIME.forEach { dependencies.add("${contract.name}Implementation", it) }
        val jar = tasks.register<Jar>("${contract.name}Jar") {
            archiveBaseName.set(contract.artifact)
            archiveVersion.set(contract.version)
            from(sourceSet.output)
        }
        val sources = tasks.register<Jar>("${contract.name}SourcesJar") {
            dependsOn(generate)
            archiveBaseName.set(contract.artifact)
            archiveVersion.set(contract.version)
            archiveClassifier.set("sources")
            from(sourceSet.allSource)
        }
        tasks.named("assemble") { dependsOn(jar, sources) }
        extensions.getByType<PublishingExtension>().publications.create<MavenPublication>(contract.name) {
            groupId = group
            artifactId = contract.artifact
            version = contract.version
            artifact(jar)
            artifact(sources)
            pom.withXml { asNode().apply { appendBom(); appendDependencies() } }
        }
        extensions.getByType<PublishingExtension>().repositories.withType<MavenArtifactRepository>().configureEach {
            val repository = this
            tasks.named<PublishToMavenRepository>("publish${cap(contract.name)}PublicationTo${cap(repository.name)}Repository") {
                val location = location(repository, contract, group)
                val header = header(repository)
                val label = "${contract.artifact}:${contract.version} is already in ${repository.name}"
                onlyIf { unpublished(location, header, contract.version, label) }
            }
        }
    }

    private fun cap(text: String): String = text.replaceFirstChar { it.uppercase() }

    private fun Node.appendBom() {
        val (group, artifact, version) = VersionCatalog.SPRING_BOOT_BOM_DEP.split(":")
        appendNode("dependencyManagement").appendNode("dependencies").appendNode("dependency").apply {
            appendNode("groupId", group)
            appendNode("artifactId", artifact)
            appendNode("version", version)
            appendNode("type", "pom")
            appendNode("scope", "import")
        }
    }

    private fun Node.appendDependencies() {
        val dependencies = appendNode("dependencies")
        RUNTIME.forEach { coordinates ->
            val (group, artifact) = coordinates.split(":")
            dependencies.appendNode("dependency").apply {
                appendNode("groupId", group)
                appendNode("artifactId", artifact)
                appendNode("scope", "compile")
            }
        }
    }

    private companion object {
        val RUNTIME = listOf("org.springframework:spring-web", "com.fasterxml.jackson.core:jackson-annotations")
    }
}
