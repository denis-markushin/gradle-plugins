import org.gradle.plugin.compatibility.compatibility

plugins {
    alias(libs.plugins.buildconfig)
}

buildConfig {
    className("VersionCatalog")
    packageName("org.demalab.gradle.openapi")
    useKotlinOutput { internalVisibility = true }

    buildConfigField("OPENAPI_GENERATOR_VERSION", libs.versions.openapi.generator.get())
    buildConfigField("SPRING_BOOT_BOM_DEP", libs.spring.boot.dependencies.get().toString())
}

dependencies {
    implementation(project(":kotlin"))
    implementation(plugin(libs.plugins.openapi.generator))
    implementation(libs.snakeyaml)
    implementation(libs.jgit)
}

internal fun plugin(provider: Provider<PluginDependency>) = with(provider.get()) {
    "$pluginId:$pluginId.gradle.plugin:$version"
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
