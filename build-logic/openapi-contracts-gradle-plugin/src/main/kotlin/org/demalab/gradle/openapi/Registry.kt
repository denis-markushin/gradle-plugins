package org.demalab.gradle.openapi

import org.gradle.api.artifacts.repositories.MavenArtifactRepository
import org.gradle.api.credentials.HttpHeaderCredentials
import org.gradle.api.logging.Logging
import org.gradle.authentication.http.HttpHeaderAuthentication
import org.w3c.dom.Element
import java.io.File
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import javax.xml.parsers.DocumentBuilderFactory

/**
 * +----------------------------------------------------------+
 * | Tells whether a Maven repository already lists the       |
 * | version of a contract, by reading the package metadata,  |
 * | so a release is never published twice.                   |
 * +----------------------------------------------------------+
 */
internal fun published(repository: MavenArtifactRepository, contract: Contract, group: String): Boolean =
    published(location(repository, contract, group), header(repository), contract.version)

internal fun location(repository: MavenArtifactRepository, contract: Contract, group: String): String =
    repository.url.toString().trimEnd('/') + "/${group.replace('.', '/')}/${contract.artifact}/maven-metadata.xml"

internal fun header(repository: MavenArtifactRepository): Pair<String?, String?>? =
    if (repository.authentication.any { it is HttpHeaderAuthentication }) {
        repository.getCredentials(HttpHeaderCredentials::class.java).let { it.name to it.value }
    } else {
        null
    }

internal fun published(location: String, header: Pair<String?, String?>?, version: String): Boolean =
    metadata(URI.create(location), header)?.let { version in versions(it) } ?: false

internal fun unpublished(location: String, header: Pair<String?, String?>?, version: String, label: String): Boolean {
    val present = published(location, header, version)
    if (present) Logging.getLogger("org.demalab.gradle.openapi.Registry").lifecycle("Contract $label, skipped")
    return !present
}

private fun metadata(location: URI, header: Pair<String?, String?>?): String? =
    if (location.scheme == "file") File(location).takeIf { it.isFile }?.readText() else download(location, header)

private fun download(location: URI, header: Pair<String?, String?>?): String? {
    val request = HttpRequest.newBuilder(location).timeout(Duration.ofSeconds(30)).GET()
    header?.let {
        request.header(
            requireNotNull(it.first) { "Header credentials for $location have no name" },
            requireNotNull(it.second) { "Header credentials for $location have no value" },
        )
    }
    val client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(10)).build()
    val response = try {
        client.send(request.build(), HttpResponse.BodyHandlers.ofString())
    } catch (failure: IOException) {
        throw IllegalStateException("Registry is unreachable at $location", failure)
    }
    return when (response.statusCode()) {
        200 -> response.body()
        404 -> null
        else -> error("Registry answered ${response.statusCode()} for $location")
    }
}

private fun versions(xml: String): List<String> {
    val factory = DocumentBuilderFactory.newInstance()
        .apply { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
    val listed = factory.newDocumentBuilder().parse(xml.byteInputStream()).getElementsByTagName("versions")
    return (0 until listed.length).flatMap { index ->
        val children = (listed.item(index) as Element).getElementsByTagName("version")
        (0 until children.length).map { children.item(it).textContent.trim() }
    }
}
