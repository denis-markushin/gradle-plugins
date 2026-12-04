package org.demalab.gradle.openapi

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.doesNotContain
import assertk.assertions.isEqualTo
import org.gradle.testkit.runner.GradleRunner
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.io.DataInputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile

/**
 * +----------------------------------------------------------+
 * | Builds a throwaway project with one spec through Gradle  |
 * | TestKit and checks the generated client: its place in    |
 * | the jar, its blocking signatures and its bytecode level. |
 * +----------------------------------------------------------+
 */
class ContractsFunctionalTest {

    private fun word() = "a" + UUID.randomUUID().toString().take(6).filter { it.isLetter() }

    private fun build(dir: File, product: String, service: String, version: String): File {
        File(dir, "settings.gradle.kts").writeText("rootProject.name = \"sample\"\n")
        File(dir, "build.gradle.kts").writeText(
            """
            plugins {
                id("org.demalab.openapi-contracts")
            }

            repositories {
                mavenCentral()
            }

            openapiContracts {
                group = "ru.easyway.contracts"
            }
            """.trimIndent(),
        )
        val spec = File(dir, "docs/microservices/$product/$service/api/openapi/$service.yaml")
        spec.parentFile.mkdirs()
        spec.writeText(
            """
            openapi: 3.0.3
            info:
              title: $service
              version: $version
            paths:
              /items/{id}:
                get:
                  tags: [Demo]
                  operationId: getItem
                  parameters:
                    - name: id
                      in: path
                      required: true
                      schema:
                        type: integer
                        format: int64
                  responses:
                    "200":
                      description: ok
                      content:
                        application/json:
                          schema:
                            ${'$'}ref: "#/components/schemas/Item"
            components:
              schemas:
                Item:
                  type: object
                  required: [status]
                  properties:
                    status:
                      type: string
                      enum: [open, closed]
            """.trimIndent(),
        )
        GradleRunner.create()
            .withProjectDir(dir)
            .withPluginClasspath()
            .withArguments("${product}${service.replaceFirstChar { it.uppercase() }}Jar")
            .build()
        return File(dir, "build/libs/$product-$service-client-$version.jar")
    }

    private fun entry(jar: File, name: String): ByteArray = ZipFile(jar).use { it.getInputStream(it.getEntry(name)).readBytes() }

    @Test
    @Timeout(value = 10, unit = TimeUnit.MINUTES)
    fun `build compiles a blocking client into the jar`(@TempDir dir: File) {
        val product = word()
        val jar = build(dir, product, "demo", "1.0.0")
        val names = ZipFile(jar).use { zip -> zip.entries().asSequence().map { it.name }.toList() }
        assertThat(names, "Client interface did not land in the jar").contains("ru/easyway/contracts/$product/demo/api/DemoApi.class")
    }

    @Test
    @Timeout(value = 10, unit = TimeUnit.MINUTES)
    fun `generated client has no suspend functions`(@TempDir dir: File) {
        val product = word()
        build(dir, product, "demo", "1.0.0")
        val source = File(dir, "build/generated/openapi/$product-demo/src/main/kotlin/ru/easyway/contracts/$product/demo/api/DemoApi.kt").readText()
        assertThat(source, "Generated client declares suspend functions").doesNotContain("suspend ")
    }

    @Test
    @Timeout(value = 10, unit = TimeUnit.MINUTES)
    fun `jar targets java 25`(@TempDir dir: File) {
        val product = word()
        val jar = build(dir, product, "demo", "1.0.0")
        val header = DataInputStream(entry(jar, "ru/easyway/contracts/$product/demo/api/DemoApi.class").inputStream())
        header.readInt()
        header.readUnsignedShort()
        assertThat(header.readUnsignedShort(), "Bytecode does not target java 25").isEqualTo(69)
    }

    @Test
    @Timeout(value = 10, unit = TimeUnit.MINUTES)
    fun `pom declares spring web as a compile dependency`(@TempDir dir: File) {
        val product = word()
        build(dir, product, "demo", "1.0.0")
        GradleRunner.create().withProjectDir(dir).withPluginClasspath().withArguments("generatePomFileFor${product.replaceFirstChar { it.uppercase() }}DemoPublication").build()
        val pom = File(dir, "build/publications/${product}Demo/pom-default.xml").readText()
        assertThat(pom, "Pom does not declare spring web").contains("<artifactId>spring-web</artifactId>")
    }
}
