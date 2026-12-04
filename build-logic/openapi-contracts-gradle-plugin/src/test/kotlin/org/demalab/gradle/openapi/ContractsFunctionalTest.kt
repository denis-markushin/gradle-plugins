package org.demalab.gradle.openapi

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.containsNone
import assertk.assertions.containsOnly
import assertk.assertions.doesNotContain
import assertk.assertions.isEqualTo
import assertk.assertions.isTrue
import org.gradle.testkit.runner.GradleRunner
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import org.w3c.dom.Document
import org.w3c.dom.NodeList
import java.io.DataInputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.xpath.XPathConstants
import javax.xml.xpath.XPathFactory

/**
 * +----------------------------------------------------------+
 * | Builds a throwaway project with one spec through Gradle  |
 * | TestKit and checks the generated client: its place in    |
 * | the jar, its blocking signatures and its bytecode level. |
 * +----------------------------------------------------------+
 */
class ContractsFunctionalTest {

    private fun word() = "a" + UUID.randomUUID().toString().take(6).filter { it.isLetter() }

    private fun write(dir: File, product: String, service: String, version: String) {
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
    }

    private fun run(dir: File, vararg arguments: String) =
        GradleRunner.create().withProjectDir(dir).withPluginClasspath().withArguments(*arguments).build()

    private fun build(dir: File, product: String, service: String, version: String): File {
        write(dir, product, service, version)
        val name = "$product${service.replaceFirstChar { it.uppercase() }}"
        run(
            dir,
            "${name}Jar",
            "${name}SourcesJar",
            "generatePomFileFor${product.replaceFirstChar { it.uppercase() }}${service.replaceFirstChar { it.uppercase() }}Publication",
        )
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
        val source =
            File(dir, "build/generated/openapi/$product-demo/src/main/kotlin/ru/easyway/contracts/$product/demo/api/DemoApi.kt").readText()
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

    private fun pom(dir: File, product: String): Document =
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(dir, "build/publications/${product}Demo/pom-default.xml"))

    private fun Document.values(path: String): List<String> {
        val nodes = XPathFactory.newInstance().newXPath().evaluate(path, this, XPathConstants.NODESET) as NodeList
        return (0 until nodes.length).map { nodes.item(it).textContent }
    }

    @Test
    @Timeout(value = 10, unit = TimeUnit.MINUTES)
    fun `pom declares spring web`(@TempDir dir: File) {
        val product = word()
        build(dir, product, "demo", "1.0.0")
        assertThat(
            pom(dir, product).values("//*[local-name()='project']/*[local-name()='dependencies']/*/*[local-name()='artifactId']"),
            "Pom does not declare spring web",
        ).contains("spring-web")
    }

    @Test
    @Timeout(value = 10, unit = TimeUnit.MINUTES)
    fun `pom declares jackson annotations`(@TempDir dir: File) {
        val product = word()
        build(dir, product, "demo", "1.0.0")
        assertThat(
            pom(dir, product).values("//*[local-name()='project']/*[local-name()='dependencies']/*/*[local-name()='artifactId']"),
            "Pom does not declare jackson annotations",
        ).contains("jackson-annotations")
    }

    @Test
    @Timeout(value = 10, unit = TimeUnit.MINUTES)
    fun `pom dependencies have compile scope`(@TempDir dir: File) {
        val product = word()
        build(dir, product, "demo", "1.0.0")
        assertThat(
            pom(dir, product).values("//*[local-name()='project']/*[local-name()='dependencies']/*/*[local-name()='scope']"),
            "Pom dependencies are not all compile scoped",
        ).containsOnly("compile")
    }

    @Test
    @Timeout(value = 10, unit = TimeUnit.MINUTES)
    fun `pom imports the spring boot bom`(@TempDir dir: File) {
        val product = word()
        build(dir, product, "demo", "1.0.0")
        assertThat(
            pom(dir, product).values("//*[local-name()='dependencyManagement']//*[local-name()='artifactId']"),
            "Pom does not import the spring boot bom",
        ).contains("spring-boot-dependencies")
    }

    @Test
    @Timeout(value = 10, unit = TimeUnit.MINUTES)
    fun `sources jar holds the generated client once`(@TempDir dir: File) {
        val product = word()
        build(dir, product, "demo", "1.0.0")
        val names = ZipFile(File(dir, "build/libs/$product-demo-client-1.0.0-sources.jar")).use { zip ->
            zip.entries().asSequence().map { it.name }.toList()
        }
        assertThat(names.count { it.endsWith("api/DemoApi.kt") }, "Sources jar does not hold DemoApi exactly once").isEqualTo(1)
    }

    @Test
    @Timeout(value = 10, unit = TimeUnit.MINUTES)
    fun `generation writes no supporting files`(@TempDir dir: File) {
        val product = word()
        build(dir, product, "demo", "1.0.0")
        val generated = File(dir, "build/generated/openapi/$product-demo")
        val names = checkNotNull(generated.listFiles()) { "Generated directory is missing for $product" }.map { it.name }
        assertThat(names, "Generation wrote supporting files").containsNone("gradlew", "pom.xml", "README.md")
    }

    @Test
    @Timeout(value = 10, unit = TimeUnit.MINUTES)
    fun `assemble builds the contract jar`(@TempDir dir: File) {
        val product = word()
        write(dir, product, "demo", "1.0.0")
        run(dir, "assemble")
        assertThat(File(dir, "build/libs/$product-demo-client-1.0.0.jar").isFile, "Assemble did not build the contract jar").isTrue()
    }

    @Test
    @Timeout(value = 10, unit = TimeUnit.MINUTES)
    fun `check does not run kover`(@TempDir dir: File) {
        write(dir, word(), "demo", "1.0.0")
        assertThat(run(dir, "check", "--dry-run").output, "Check pulled kover onto generated code").doesNotContain("kover")
    }

    @Test
    @Timeout(value = 10, unit = TimeUnit.MINUTES)
    fun `editing a referenced schema file regenerates the model`(@TempDir dir: File) {
        val product = word()
        val field = word()
        write(dir, product, "demo", "1.0.0")
        val spec = File(dir, "docs/microservices/$product/demo/api/openapi/demo.yaml")
        val head = spec.readText().substringBefore("components:")
        spec.writeText(head + "components:\n  schemas:\n    Item:\n      ${'$'}ref: \"Item.yaml\"\n")
        val part = File(spec.parentFile, "Item.yaml")
        part.writeText("type: object\nrequired: [status]\nproperties:\n  status:\n    type: string\n")
        run(dir, "${product}DemoGenerate")
        part.writeText(part.readText() + "  $field:\n    type: string\n")
        run(dir, "${product}DemoGenerate")
        val model = File(dir, "build/generated/openapi/$product-demo/src/main/kotlin/ru/easyway/contracts/$product/demo/model/Item.kt")
        assertThat(model.readText(), "Model did not pick up the edited schema file").contains(field)
    }
}
