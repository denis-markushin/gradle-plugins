package org.demalab.gradle.openapi

import org.gradle.api.artifacts.repositories.MavenArtifactRepository
import org.gradle.api.credentials.HttpHeaderCredentials
import org.gradle.authentication.http.HttpHeaderAuthentication
import org.w3c.dom.Element
import java.io.File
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
fun published(repository: MavenArtifactRepository, contract: Contract, group: String): Boolean {
    val location = repository.url.toString().trimEnd('/') + "/${group.replace('.', '/')}/${contract.artifact}/maven-metadata.xml"
    return metadata(repository, URI.create(location))?.let { contract.version in versions(it) } ?: false
}

private fun metadata(repository: MavenArtifactRepository, location: URI): String? =
    if (location.scheme == "file") File(location).takeIf { it.isFile }?.readText() else download(repository, location)

private fun download(repository: MavenArtifactRepository, location: URI): String? {
    val request = HttpRequest.newBuilder(location).timeout(Duration.ofSeconds(30)).GET()
    if (repository.authentication.any { it is HttpHeaderAuthentication }) {
        repository.getCredentials(HttpHeaderCredentials::class.java).let { request.header(it.name!!, it.value!!) }
    }
    val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()
    val response = client.send(request.build(), HttpResponse.BodyHandlers.ofString())
    return when (response.statusCode()) {
        200 -> response.body()
        404 -> null
        else -> error("Registry answered ${response.statusCode()} for $location")
    }
}

private fun versions(xml: String): List<String> {
    val factory = DocumentBuilderFactory.newInstance().apply { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
    val listed = factory.newDocumentBuilder().parse(xml.byteInputStream()).getElementsByTagName("versions")
    return (0 until listed.length).flatMap { index ->
        val children = (listed.item(index) as Element).getElementsByTagName("version")
        (0 until children.length).map { children.item(it).textContent.trim() }
    }
}
