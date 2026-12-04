package org.demalab.gradle.openapi

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import com.sun.net.httpserver.HttpServer
import org.gradle.api.artifacts.repositories.MavenArtifactRepository
import org.gradle.api.credentials.HttpHeaderCredentials
import org.gradle.authentication.http.HttpHeaderAuthentication
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * +----------------------------------------------------------+
 * | Checks that the registry lookup tells a version already  |
 * | published under a group from a version not seen there.   |
 * +----------------------------------------------------------+
 */
@Timeout(30, unit = TimeUnit.SECONDS)
class RegistryTest {

    private fun word() = "a" + UUID.randomUUID().toString().take(6).filter { it.isLetter() }

    private fun version() = "${(1..9).random()}.${(0..99).random()}.${(0..99).random()}"

    private fun contract(version: String) = Contract(word(), word(), File("spec.yaml"), version)

    private fun metadata(versions: List<String>) =
        "<metadata><groupId>g</groupId><artifactId>a</artifactId><versioning><latest>${versions.last()}</latest>" +
            "<versions>${versions.joinToString("") { "<version>$it</version>" }}</versions></versioning></metadata>"

    private fun repository(address: String, header: String? = null): MavenArtifactRepository {
        val repository = ProjectBuilder.builder().build().repositories.maven { setUrl(address) }
        if (header != null) {
            repository.credentials(HttpHeaderCredentials::class.java) {
                name = "Job-Token"
                value = header
            }
            repository.authentication.create("header", HttpHeaderAuthentication::class.java)
        }
        return repository
    }

    private fun publish(root: File, contract: Contract, group: String, versions: List<String>) {
        val file = File(root, "${group.replace('.', '/')}/${contract.artifact}/maven-metadata.xml")
        file.parentFile.mkdirs()
        file.writeText(metadata(versions))
    }

    private fun serve(status: Int, body: String, seen: MutableList<String?> = mutableListOf()): HttpServer =
        HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
            createContext("/") { exchange ->
                seen.add(exchange.requestHeaders.getFirst("Job-Token"))
                exchange.sendResponseHeaders(status, if (body.isEmpty()) -1 else body.length.toLong())
                if (body.isNotEmpty()) exchange.responseBody.use { it.write(body.toByteArray()) }
                exchange.close()
            }
            start()
        }

    private fun HttpServer.address() = "http://${address.address.hostAddress}:${address.port}/api/packages/maven"

    @Test
    fun `version already in the repository is not published again`(@TempDir dir: File) {
        val contract = contract(version())
        publish(dir, contract, "ru.easyway.contracts", listOf("0.0.1", contract.version))
        assertThat(
            published(repository(dir.toURI().toString()), contract, "ru.easyway.contracts"),
            "Known version would be published twice",
        )
            .isTrue()
    }

    @Test
    fun `new version is published`(@TempDir dir: File) {
        val contract = contract("2.0.0")
        publish(dir, contract, "ru.easyway.contracts", listOf("1.0.0", "1.9.9"))
        assertThat(published(repository(dir.toURI().toString()), contract, "ru.easyway.contracts"), "New version would be skipped")
            .isFalse()
    }

    @Test
    fun `missing metadata means nothing is published yet`(@TempDir dir: File) {
        assertThat(
            published(repository(dir.toURI().toString()), contract(version()), "ru.easyway.contracts"),
            "Empty registry reported a version",
        )
            .isFalse()
    }

    @Test
    fun `missing package over http means nothing is published yet`() {
        val server = serve(404, "")
        try {
            assertThat(
                published(repository(server.address()), contract(version()), "ru.easyway.contracts"),
                "Absent package reported a version",
            )
                .isFalse()
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `version served over http is not published again`() {
        val contract = contract(version())
        val server = serve(200, metadata(listOf("0.0.1", contract.version)))
        try {
            assertThat(
                published(repository(server.address()), contract, "ru.easyway.contracts"),
                "Version served over http would be published twice",
            )
                .isTrue()
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `redirect to the package file is followed`() {
        val contract = contract(version())
        val target = serve(200, metadata(listOf("0.0.1", contract.version)))
        val origin = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
            createContext("/") { exchange ->
                exchange.responseHeaders.add("Location", target.address() + exchange.requestURI.path.removePrefix("/api/packages/maven"))
                exchange.sendResponseHeaders(302, -1)
                exchange.close()
            }
            start()
        }
        try {
            assertThat(
                published(repository(origin.address()), contract, "ru.easyway.contracts"),
                "Redirect to object storage was not followed",
            )
                .isTrue()
        } finally {
            origin.stop(0)
            target.stop(0)
        }
    }

    @Test
    fun `header credentials reach the registry`() {
        val token = UUID.randomUUID().toString()
        val seen = mutableListOf<String?>()
        val server = serve(200, metadata(listOf("1.0.0")), seen)
        try {
            published(repository(server.address(), token), contract("1.0.0"), "ru.easyway.contracts")
            assertThat(seen.single(), "Registry did not receive the job token").isEqualTo(token)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `unreachable registry fails with the url`() {
        val port = ServerSocket(0, 0, InetAddress.getLoopbackAddress()).use { it.localPort }
        val failure =
            runCatching {
                published(repository("http://127.0.0.1:$port/api/packages/maven"), contract(version()), "ru.easyway.contracts")
            }.exceptionOrNull()
        assertThat(
            failure?.message.orEmpty().contains("127.0.0.1:$port/api/packages/maven/ru/easyway/contracts/"),
            "Failure did not name the unreachable url",
        ).isTrue()
    }

    @Test
    fun `unexpected status fails with the url`() {
        val server = serve(500, "")
        try {
            val failure =
                runCatching { published(repository(server.address()), contract(version()), "ru.easyway.contracts") }.exceptionOrNull()
            assertThat(
                failure?.message.orEmpty().contains("/api/packages/maven/ru/easyway/contracts/"),
                "Failure did not name the url",
            ).isTrue()
        } finally {
            server.stop(0)
        }
    }
}
