package org.demalab.gradle.openapi

import assertk.assertThat
import assertk.assertions.contains
import org.gradle.testkit.runner.GradleRunner
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * +----------------------------------------------------------+
 * | Runs a real publish of a contract against a file         |
 * | registry through TestKit and checks that a version       |
 * | already there is skipped, also with configuration cache. |
 * +----------------------------------------------------------+
 */
@Timeout(10, unit = TimeUnit.MINUTES)
class ContractsRegistryFunctionalTest {

    private fun word() = "a" + UUID.randomUUID().toString().take(6).filter { it.isLetter() }

    private fun run(dir: File, registry: File, repository: String, vararg arguments: String): String {
        val product = word()
        val service = word()
        val name = product + service.replaceFirstChar { it.uppercase() }
        File(dir, "settings.gradle.kts").writeText("rootProject.name = \"sample\"\n")
        File(dir, "build.gradle.kts").writeText(
            """
            plugins {
                id("org.demalab.openapi-contracts")
            }

            openapiContracts {
                group = "ru.easyway.contracts"
            }

            publishing {
                repositories {
                    maven {
                        name = "registry"
                        url = uri("${registry.toURI()}")
                        $repository
                    }
                }
            }
            """.trimIndent(),
        )
        val spec = File(dir, "docs/microservices/$product/$service/api/openapi/$service.yaml")
        spec.parentFile.mkdirs()
        spec.writeText("openapi: 3.0.3\ninfo:\n  title: $service\n  version: 1.2.3\npaths: {}\n")
        val metadata = File(registry, "ru/easyway/contracts/$product-$service-client/maven-metadata.xml")
        metadata.parentFile.mkdirs()
        metadata.writeText("<metadata><versioning><versions><version>1.2.3</version></versions></versioning></metadata>")
        val title = name.replaceFirstChar { it.uppercase() }
        return GradleRunner.create()
            .withProjectDir(dir)
            .withPluginClasspath()
            .withArguments(
                *arguments.map { it.replace("PUBLISH", "publish${title}PublicationToRegistryRepository") }.toTypedArray(),
                "-x", "${name}Jar",
                "-x", "${name}SourcesJar",
                "-x", "generatePomFileFor${title}Publication",
            )
            .build()
            .output
    }

    private fun publish(dir: File, registry: File, vararg flags: String) = run(dir, registry, "", "PUBLISH", *flags)

    @Test
    fun `build without a header token still configures`(@TempDir dir: File, @TempDir registry: File) {
        val repository = "credentials(HttpHeaderCredentials::class) { name = \"Job-Token\" }\n" +
            "authentication { create<HttpHeaderAuthentication>(\"header\") }"
        assertThat(run(dir, registry, repository, "help"), "Missing header token broke a non-publish task").contains("BUILD SUCCESSFUL")
    }

    @Test
    fun `publish skips a version the registry already has`(@TempDir dir: File, @TempDir registry: File) {
        assertThat(publish(dir, registry), "Skip of the known version was not announced").contains("is already in registry, skipped")
    }

    @Test
    fun `publish works with configuration cache`(@TempDir dir: File, @TempDir registry: File) {
        assertThat(
            publish(dir, registry, "--configuration-cache"),
            "Configuration cache rejected the publish task",
        ).contains("Configuration cache entry stored")
    }
}
