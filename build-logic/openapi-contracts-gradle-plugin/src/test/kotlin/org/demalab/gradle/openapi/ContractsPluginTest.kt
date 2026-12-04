package org.demalab.gradle.openapi

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import assertk.assertions.startsWith
import org.gradle.api.internal.TaskInternal
import org.gradle.api.internal.project.ProjectInternal
import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.api.publish.maven.tasks.PublishToMavenRepository
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.UUID

/**
 * Checks that specs found on disk become separately published client artifacts with their own
 * versions.
 */
class ContractsPluginTest {

    private fun word() = "a" + UUID.randomUUID().toString().take(6).filter { it.isLetter() }

    private fun workspace(dir: File, specs: Map<String, String>): File {
        specs.forEach { (path, version) ->
            val service = path.substringAfterLast("/")
            val spec = File(dir, "docs/microservices/$path/api/openapi/$service.yaml")
            spec.parentFile.mkdirs()
            spec.writeText("openapi: 3.0.3\ninfo:\n  title: $service\n  version: $version\npaths: {}\n")
        }
        return dir
    }

    private fun project(dir: File, group: String?, registry: File? = null): ProjectInternal {
        val project = ProjectBuilder.builder().withProjectDir(dir).build() as ProjectInternal
        project.plugins.apply("org.demalab.openapi-contracts")
        registry?.let { root -> project.extensions.getByType(PublishingExtension::class.java).repositories.maven { setUrl(root.toURI()) } }
        group?.let { project.extensions.getByType(ContractsExtension::class.java).group.set(it) }
        project.evaluate()
        return project
    }

    private fun publication(project: ProjectInternal, name: String): MavenPublication =
        project.extensions.getByType(PublishingExtension::class.java).publications.findByName(name) as MavenPublication

    @Test
    fun `plugin publishes each spec under its own artifact`(@TempDir dir: File) {
        val product = word()
        val project = project(workspace(dir, mapOf("$product/chatwoot" to "1.2.3")), "ru.easyway.contracts")
        assertThat(publication(project, "${product}Chatwoot").artifactId, "Spec was not published as its own client artifact")
            .isEqualTo("$product-chatwoot-client")
    }

    @Test
    fun `artifact version comes from info version`(@TempDir dir: File) {
        val product = word()
        val version = "${(1..9).random()}.${(0..9).random()}.${(0..9).random()}"
        val project = project(workspace(dir, mapOf("$product/yandex-gpt" to version)), "ru.easyway.contracts")
        assertThat(publication(project, "${product}YandexGpt").version, "Publication ignored the spec info version").isEqualTo(version)
    }

    @Test
    fun `underscore directories are not contracts`(@TempDir dir: File) {
        val project = project(workspace(dir, mapOf("_shared/${word()}" to "1.0.0")), "ru.easyway.contracts")
        assertThat(
            project.extensions.getByType(PublishingExtension::class.java).publications.names,
            "Underscore directory was published as a contract",
        )
            .isEmpty()
    }

    @Test
    fun `package drops dashes from the service name`(@TempDir dir: File) {
        val product = word()
        val contract = contracts(workspace(dir, mapOf("$product/yandex-gpt" to "1.0.0")).resolve("docs/microservices")).single()
        assertThat(contract.pkg("ru.easyway.contracts"), "Package kept dashes of the service name")
            .isEqualTo("ru.easyway.contracts.$product.yandexgpt")
    }

    @Test
    fun `package drops dashes from the product name`(@TempDir dir: File) {
        val first = word()
        val second = word()
        val contract = contracts(workspace(dir, mapOf("$first-$second/${word()}" to "1.0.0")).resolve("docs/microservices")).single()
        assertThat(contract.pkg("ru.easyway.contracts"), "Package kept dashes of the product name")
            .startsWith("ru.easyway.contracts.$first$second.")
    }

    @Test
    fun `two specs cannot share one contract name`(@TempDir dir: File) {
        val first = word()
        val second = word()
        val tree = workspace(dir, mapOf("$first-$second/${word()}" to "1.0.0")).resolve("docs/microservices")
        val clash = File(tree, "$first-$second").listFiles()!!.single().name
        workspace(dir, mapOf("$first/$second-$clash" to "1.0.0"))
        val result = runCatching { contracts(tree) }
        val message = messages(result.exceptionOrNull())
        assertThat(
            message.contains("$first-$second") && message.contains("$second-$clash"),
            "Failure did not name both clashing specs",
        ).isTrue()
    }

    @Test
    fun `two specs cannot share one package`(@TempDir dir: File) {
        val first = word()
        val second = word()
        val service = word()
        val tree = workspace(dir, mapOf("$first-$second/$service" to "1.0.0", "$first$second/$service" to "2.0.0"))
            .resolve("docs/microservices")
        val message = messages(runCatching { contracts(tree) }.exceptionOrNull())
        assertThat(
            message.contains("$first-$second") && message.contains("$first$second${File.separator}$service"),
            "Failure did not name both specs that share one package",
        ).isTrue()
    }

    @Test
    fun `plugin cannot run without a group`(@TempDir dir: File) {
        val result = runCatching { project(workspace(dir, mapOf("${word()}/${word()}" to "1.0.0")), null) }
        assertThat(messages(result.exceptionOrNull()), "Failure did not name the missing group property").contains("openapiContracts.group")
    }

    @Test
    fun `plugin cannot run without an info version`(@TempDir dir: File) {
        val service = word()
        val spec = File(dir, "docs/microservices/${word()}/$service/api/openapi/$service.yaml")
        spec.parentFile.mkdirs()
        spec.writeText("openapi: 3.0.3\ninfo:\n  title: $service\npaths: {}\n")
        val result = runCatching { contracts(File(dir, "docs/microservices")) }
        assertThat(messages(result.exceptionOrNull()), "Failure did not name the spec without a version").contains(spec.name)
    }

    @Test
    fun `version 1_10 stays 1_10`(@TempDir dir: File) {
        val contract = contracts(workspace(dir, mapOf("${word()}/${word()}" to "1.10")).resolve("docs/microservices")).single()
        assertThat(contract.version, "Trailing zero of the version was lost").isEqualTo("1.10")
    }

    @Test
    fun `underscore service directories are skipped`(@TempDir dir: File) {
        val contracts = contracts(workspace(dir, mapOf("${word()}/_${word()}" to "1.0.0")).resolve("docs/microservices"))
        assertThat(contracts, "Underscore service directory was taken as a contract").isEmpty()
    }

    @Test
    fun `publishing is skipped for a version the registry already has`(@TempDir dir: File, @TempDir registry: File) {
        val product = word()
        val service = word()
        val metadata = File(registry, "ru/easyway/contracts/$product-$service-client/maven-metadata.xml")
        metadata.parentFile.mkdirs()
        metadata.writeText("<metadata><versioning><versions><version>1.2.3</version></versions></versioning></metadata>")
        val project = project(workspace(dir, mapOf("$product/$service" to "1.2.3")), "ru.easyway.contracts", registry)
        val task = project.tasks.withType(PublishToMavenRepository::class.java).single() as TaskInternal
        assertThat(task.onlyIf.isSatisfiedBy(task), "Publish task would upload a version the registry already has").isFalse()
    }

    @Test
    fun `publish tasks of several specs can be created`(@TempDir dir: File, @TempDir registry: File) {
        val specs = (1..3).associate { "${word()}/${word()}" to "1.0.$it" }
        val project = project(workspace(dir, specs), "ru.easyway.contracts", registry)
        val result = runCatching { project.tasks.withType(PublishToMavenRepository::class.java).toList() }
        assertThat(result.exceptionOrNull(), "Publish tasks of several specs could not be created").isNull()
    }

    private fun messages(failure: Throwable?): String = generateSequence(failure) { it.cause }.joinToString(" ") { it.message.orEmpty() }
}
