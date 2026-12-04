package org.demalab.gradle

import assertk.assertThat
import assertk.assertions.isEmpty
import assertk.assertions.isTrue
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Test

class LibraryPluginTest {

    private fun buildProject() = ProjectBuilder.builder().build().also { project ->
        project.plugins.apply(LibraryPlugin::class.java)
    }

    @Test
    fun `plugin applies kotlin-jvm plugin`() {
        val project = buildProject()
        assertThat(project.plugins.hasPlugin("org.jetbrains.kotlin.jvm")).isTrue()
    }

    @Test
    fun `plugin applies kotlin-spring plugin`() {
        val project = buildProject()
        assertThat(project.plugins.hasPlugin("org.jetbrains.kotlin.plugin.spring")).isTrue()
    }

    @Test
    fun `plugin applies java-library plugin`() {
        val project = buildProject()
        assertThat(project.plugins.hasPlugin("java-library")).isTrue()
    }

    @Test
    fun `plugin applies maven-publish plugin`() {
        val project = buildProject()
        assertThat(project.plugins.hasPlugin("maven-publish")).isTrue()
    }

    @Test
    fun `plugin applies vanniktech maven publish plugin`() {
        val project = buildProject()
        assertThat(project.plugins.hasPlugin("com.vanniktech.maven.publish")).isTrue()
    }

    @Test
    fun `plugin applies kover`() {
        val project = buildProject()
        assertThat(project.plugins.hasPlugin("org.jetbrains.kotlinx.kover"), "a library without kover measures no coverage").isTrue()
    }

    @Test
    fun `plugin declares no project repositories`() {
        val project = buildProject()
        assertThat(project.repositories.map { it.name }, "plugin hides repositories declared in settings").isEmpty()
    }
}
