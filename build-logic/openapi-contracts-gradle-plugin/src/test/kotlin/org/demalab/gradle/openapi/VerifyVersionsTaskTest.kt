package org.demalab.gradle.openapi

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.doesNotContain
import org.eclipse.jgit.api.Git
import org.gradle.testkit.runner.GradleRunner
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * +----------------------------------------------------------+
 * | Runs the version check in a throwaway git repository     |
 * | with two commits and watches which contracts it blames   |
 * | for changing without a new info version.                 |
 * +----------------------------------------------------------+
 */
class VerifyVersionsTaskTest {

    private fun word() = "a" + UUID.randomUUID().toString().take(6).filter { it.isLetter() }

    private fun spec(dir: File, product: String, service: String, version: String, body: String = "paths: {}") {
        val file = File(dir, "docs/microservices/$product/$service/api/openapi/$service.yaml")
        file.parentFile.mkdirs()
        file.writeText("openapi: 3.0.3\ninfo:\n  title: $service\n  version: $version\n$body\n")
    }

    private fun commit(dir: File): String =
        Git.open(dir).use { git ->
            git.add().addFilepattern(".").call()
            git.commit().setMessage("commit").setSign(false).call().name
        }

    private fun repository(dir: File, product: String, service: String, version: String): String {
        Git.init().setDirectory(dir).call().close()
        File(dir, "settings.gradle.kts").writeText("rootProject.name = \"sample\"\n")
        File(dir, "build.gradle.kts").writeText(
            "plugins {\n    id(\"org.demalab.openapi-contracts\")\n}\n\n" +
                "openapiContracts {\n    group = \"ru.easyway.contracts\"\n}\n",
        )
        spec(dir, product, service, version)
        return commit(dir)
    }

    private fun runner(dir: File, base: String?) =
        GradleRunner.create()
            .withProjectDir(dir)
            .withPluginClasspath()
            .withArguments(listOfNotNull("verifyContractVersions", base?.let { "-Pbase=$it" }))

    private fun failure(dir: File, base: String): String = runner(dir, base).buildAndFail().output

    @Test
    @Timeout(value = 10, unit = TimeUnit.MINUTES)
    fun `changed spec without a version bump fails the check`(@TempDir dir: File) {
        val product = word()
        val base = repository(dir, product, "demo", "1.0.0")
        spec(dir, product, "demo", "1.0.0", "paths:\n  /changed: {}")
        commit(dir)
        assertThat(
            failure(dir, base),
            "Check did not blame the unbumped spec",
        ).contains("Contracts changed without an info.version bump: [$product-demo-client]")
    }

    @Test
    @Timeout(value = 10, unit = TimeUnit.MINUTES)
    fun `changed spec with a version bump passes the check`(@TempDir dir: File) {
        val product = word()
        val base = repository(dir, product, "demo", "1.0.0")
        spec(dir, product, "demo", "1.1.0", "paths:\n  /changed: {}")
        commit(dir)
        assertThat(runner(dir, base).build().output, "Check blamed a bumped spec").doesNotContain("without an info.version bump")
    }

    @Test
    @Timeout(value = 10, unit = TimeUnit.MINUTES)
    fun `change in a referenced file of the spec counts as a change`(@TempDir dir: File) {
        val product = word()
        val base = repository(dir, product, "demo", "1.0.0")
        File(dir, "docs/microservices/$product/demo/api/openapi/schemas/item.yaml")
            .apply { parentFile.mkdirs() }
            .writeText("type: object\n")
        commit(dir)
        assertThat(failure(dir, base), "Check ignored a changed referenced file").contains("[$product-demo-client]")
    }

    @Test
    @Timeout(value = 10, unit = TimeUnit.MINUTES)
    fun `spec that is new since base passes the check`(@TempDir dir: File) {
        val product = word()
        val base = repository(dir, product, "demo", "1.0.0")
        spec(dir, product, "fresh", "0.1.0")
        commit(dir)
        assertThat(
            runner(dir, base).build().output,
            "Check blamed a spec that is new since base",
        ).doesNotContain("without an info.version bump")
    }

    @Test
    @Timeout(value = 10, unit = TimeUnit.MINUTES)
    fun `untouched spec passes the check`(@TempDir dir: File) {
        val product = word()
        val base = repository(dir, product, "demo", "1.0.0")
        spec(dir, product, "other", "2.0.0")
        commit(dir)
        assertThat(runner(dir, base).build().output, "Check blamed an untouched spec").doesNotContain("without an info.version bump")
    }

    @Test
    @Timeout(value = 10, unit = TimeUnit.MINUTES)
    fun `untouched spec with crlf line endings passes the check`(@TempDir dir: File) {
        val product = word()
        val base = repository(dir, product, "demo", "1.0.0")
        File(dir, "docs/microservices/$product/demo/api/openapi/demo.yaml").let { it.writeText(it.readText().replace("\n", "\r\n")) }
        assertThat(
            runner(dir, base).build().output,
            "Check blamed a spec that only changed line endings",
        ).doesNotContain("without an info.version bump")
    }

    @Test
    @Timeout(value = 10, unit = TimeUnit.MINUTES)
    fun `check without a base property fails and names it`(@TempDir dir: File) {
        repository(dir, word(), "demo", "1.0.0")
        assertThat(
            runner(dir, null).buildAndFail().output,
            "Check did not name the missing base property",
        ).contains("Property base is not set")
    }
}
