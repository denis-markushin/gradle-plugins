package org.demalab.gradle

import assertk.assertThat
import assertk.assertions.isFalse
import org.junit.jupiter.api.Test
import java.io.File

class TemporaryRootTest {

    @Test
    fun `testkit cache lives outside the temporary root removed after the run`() {
        val kit = File(System.getProperty("org.gradle.testkit.dir", System.getProperty("java.io.tmpdir")))
        assertThat(kit.startsWith(File(System.getProperty("java.io.tmpdir"))), "testkit cache dies with the temporary root").isFalse()
    }
}
