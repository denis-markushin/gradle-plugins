package org.demalab.gradle

import assertk.assertThat
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isTrue
import org.demalab.gradle.kotlinlibrary.VersionCatalog
import org.gradle.api.JavaVersion
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Test

class KotlinPluginTest {

    private fun buildProject() = ProjectBuilder.builder().build().also { project ->
        project.plugins.apply(KotlinPlugin::class.java)
    }

    @Test
    fun `plugin applies kotlin-jvm plugin`() {
        val project = buildProject()

        assertThat(project.plugins.hasPlugin("org.jetbrains.kotlin.jvm")).isTrue()
    }

    @Test
    fun `plugin declares no project repositories`() {
        val project = buildProject()
        assertThat(project.repositories.map { it.name }, "plugin hides repositories declared in settings").isEmpty()
    }

    @Test
    fun `plugin configures Java source compatibility`() {
        val project = buildProject()

        val javaExtension = project.extensions.getByType(JavaPluginExtension::class.java)
        assertThat(javaExtension.sourceCompatibility).isEqualTo(JavaVersion.toVersion(VersionCatalog.JAVA_VERSION))
    }

    @Test
    fun `plugin configures Java target compatibility`() {
        val project = buildProject()

        val javaExtension = project.extensions.getByType(JavaPluginExtension::class.java)
        assertThat(javaExtension.targetCompatibility).isEqualTo(JavaVersion.toVersion(VersionCatalog.JAVA_VERSION))
    }
}
