import org.gradle.plugin.compatibility.compatibility

dependencies {
    implementation(project(":kotlin"))
    implementation(libs.snakeyaml)
}

gradlePlugin {
    plugins {
        create("openapiContractsGradlePlugin") {
            id = "org.demalab.openapi-contracts"
            implementationClass = "org.demalab.gradle.openapi.ContractsPlugin"
            displayName = "OpenAPI contracts convention plugin"
            description = "Publishes every OpenAPI spec found under a docs tree as its own " +
                "versioned client artifact."
            tags.set(listOf("openapi", "contracts", "convention-plugin", "kotlin"))
            compatibility {
                features {
                    configurationCache = false
                }
            }
        }
    }
}
