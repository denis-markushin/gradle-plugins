import com.github.benmanes.gradle.versions.updates.DependencyUpdatesTask
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    `kotlin-dsl` apply false
    alias(libs.plugins.plugin.publish) apply false
    alias(libs.plugins.vercraft)
    alias(libs.plugins.ben.manes.versions)
}

tasks.withType<DependencyUpdatesTask>().configureEach {
    rejectVersionIf {
        val unstableKeywords = listOf("alpha", "beta", "rc", "m", "preview", "snapshot", "eap", "dev")
        val candidateLower = candidate.version.lowercase()
        unstableKeywords.any { kw -> candidateLower.contains(kw) } &&
            !currentVersion.lowercase().let { cur -> unstableKeywords.any { cur.contains(it) } }
    }
    checkConstraints = true
    gradleReleaseChannel = "current"
}

val javaVersion = libs.versions.java.get()
val assertkDep = libs.assertk
val junitJupiterDep = libs.junit.jupiter
val junitLauncherDep = libs.junit.launcher

subprojects {
    plugins.apply("org.gradle.kotlin.kotlin-dsl")
    plugins.apply("com.gradle.plugin-publish")

    extensions.configure<GradlePluginDevelopmentExtension> {
        website.set(property("WEBSITE").toString())
        vcsUrl.set(property("VCS_URL").toString())
    }

    plugins.withType<JavaPlugin> {
        extensions.configure<JavaPluginExtension> {
            toolchain {
                languageVersion.set(JavaLanguageVersion.of(javaVersion))
            }
            withSourcesJar()
            withJavadocJar()
        }
    }

    tasks.withType<KotlinCompile>().configureEach {
        compilerOptions {
            freeCompilerArgs.addAll("-Xjsr305=strict")
            javaParameters = true
            allWarningsAsErrors = true
        }
    }

    tasks.withType<AbstractPublishToMaven>().configureEach {
        doLast {
            publication.apply {
                logger.lifecycle("Published $groupId:$artifactId:$version artifact")
            }
        }
    }

    dependencies {
        "testImplementation"(gradleTestKit())
        "testImplementation"(assertkDep)
        "testImplementation"(junitJupiterDep)
        "testRuntimeOnly"(junitLauncherDep)
    }

    val purge = tasks.register("purgeTestRoot") {
        val root = layout.buildDirectory.dir("tmp/test").get().asFile
        doLast {
            // shortcut: Kotlin daemons spawned by TestKit keep their log open here, so the root survives until they exit
            root.walkBottomUp().forEach { it.setWritable(true); it.delete() }
            if (root.exists()) logger.warn("Test root {} keeps files held by other processes", root)
        }
    }
    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
        systemProperty("org.gradle.testkit.dir", layout.buildDirectory.dir("test-kit").get().asFile.absolutePath)
        finalizedBy(purge)
    }
}
