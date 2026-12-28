import org.jetbrains.changelog.Changelog
import org.jetbrains.changelog.markdownToHTML
import org.jetbrains.intellij.platform.gradle.TestFrameworkType
import org.w3c.dom.Element
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult

plugins {
    id("java") // Java support
    alias(libs.plugins.kotlin) // Kotlin support
    alias(libs.plugins.intelliJPlatform) // IntelliJ Platform Gradle Plugin
    alias(libs.plugins.changelog) // Gradle Changelog Plugin
    alias(libs.plugins.qodana) // Gradle Qodana Plugin
    alias(libs.plugins.kover) // Gradle Kover Plugin
}

group = providers.gradleProperty("pluginGroup").get()
version = providers.gradleProperty("pluginVersion").get()

// Set the JVM language level used to build the project.
kotlin {
    jvmToolchain(25)
}

// Configure project's dependencies
repositories {
    // Janitor builds installed with "mvn install": versions not deployed yet, or when the internal repository is out of reach
    mavenLocal {
        content {
            includeGroupAndSubgroups("com.eischet") // Janitor and its parent POMs from com.eischet.root
        }
    }
    mavenCentral()
    maven {
        url = uri(
            providers.gradleProperty("janitorRepositoryUrl")
                .orElse("https://repo.srv.eischet.net/releases")
                .get()
        )
    }

    // IntelliJ Platform Gradle Plugin Repositories Extension - read more: https://plugins.jetbrains.com/docs/intellij/tools-intellij-platform-gradle-plugin-repositories-extension.html
    intellijPlatform {
        defaultRepositories()
    }
}

// The Janitor dependency version, e.g. "0.9.64-SNAPSHOT" for a prerelease build from the snapshot
// repository, or a plain release version like "0.9.42".
val janitorVersion = providers.gradleProperty("janitorVersion").orElse("0.9.42").get()

// Dependencies are managed with Gradle version catalog - read more: https://docs.gradle.org/current/userguide/version_catalogs.html
dependencies {
    implementation(libs.antlrRuntime)
    implementation("com.eischet.janitor:janitor-repl:$janitorVersion")
    implementation("com.eischet.janitor:janitor-api:$janitorVersion")
    implementation("com.eischet.janitor:janitor-lang:$janitorVersion")
    testImplementation(libs.junit)
    testImplementation(libs.opentest4j)

    // IntelliJ Platform Gradle Plugin Dependencies Extension - read more: https://plugins.jetbrains.com/docs/intellij/tools-intellij-platform-gradle-plugin-dependencies-extension.html
    intellijPlatform {
        intellijIdea(providers.gradleProperty("platformVersion"))

        // Plugin Dependencies. Uses `platformBundledPlugins` property from the gradle.properties file for bundled IntelliJ Platform plugins.
        bundledPlugins(providers.gradleProperty("platformBundledPlugins").map { it.split(',') })

        // Plugin Dependencies. Uses `platformPlugins` property from the gradle.properties file for plugin from JetBrains Marketplace.
        plugins(providers.gradleProperty("platformPlugins").map { it.split(',') })

        // Module Dependencies. Uses `platformBundledModules` property from the gradle.properties file for bundled IntelliJ Platform modules.
        bundledModules(providers.gradleProperty("platformBundledModules").map { it.split(',') })

        testFramework(TestFrameworkType.Platform)
    }
}

// Snapshot repositories commonly prune older snapshot builds as soon as a newer one is deployed.
// Gradle, however, caches the resolved artifact for a "changing" module (any -SNAPSHOT version)
// for 24 hours by default, so after such a prune it keeps requesting a jar that no longer exists
// until that cache expires or `--refresh-dependencies` is passed. Only worth doing when we're
// actually depending on a SNAPSHOT build of Janitor; a release version has no changing modules to
// begin with, so there'd be nothing to gain from disabling the cache.
if (janitorVersion.endsWith("-SNAPSHOT")) {
    configurations.all {
        resolutionStrategy.cacheChangingModulesFor(0, "seconds")
    }
}

// Configure IntelliJ Platform Gradle Plugin - read more: https://plugins.jetbrains.com/docs/intellij/tools-intellij-platform-gradle-plugin-extension.html
intellijPlatform {
    pluginConfiguration {
        name = providers.gradleProperty("pluginName")
        version = providers.gradleProperty("pluginVersion")

        // Extract the <!-- Plugin description --> section from README.md and provide for the plugin's manifest
        description = providers.fileContents(layout.projectDirectory.file("README.md")).asText.map {
            val start = "<!-- Plugin description -->"
            val end = "<!-- Plugin description end -->"

            with(it.lines()) {
                if (!containsAll(listOf(start, end))) {
                    throw GradleException("Plugin description section not found in README.md:\n$start ... $end")
                }
                subList(indexOf(start) + 1, indexOf(end)).joinToString("\n").let(::markdownToHTML)
            }
        }

        val changelog = project.changelog // local variable for configuration cache compatibility
        // Get the latest available change notes from the changelog file
        changeNotes = providers.gradleProperty("pluginVersion").map { pluginVersion ->
            with(changelog) {
                renderItem(
                    (getOrNull(pluginVersion) ?: getUnreleased())
                        .withHeader(false)
                        .withEmptySections(false),
                    Changelog.OutputType.HTML,
                )
            }
        }

        ideaVersion {
            sinceBuild = providers.gradleProperty("pluginSinceBuild")
        }
    }

    signing {
        certificateChain = providers.environmentVariable("CERTIFICATE_CHAIN")
        privateKey = providers.environmentVariable("PRIVATE_KEY")
        password = providers.environmentVariable("PRIVATE_KEY_PASSWORD")
    }

    publishing {
        token = providers.environmentVariable("PUBLISH_TOKEN")
        // The pluginVersion is based on the SemVer (https://semver.org) and supports pre-release labels, like 2.1.7-alpha.3
        // Specify pre-release label to publish the plugin in a custom Release Channel automatically. Read more:
        // https://plugins.jetbrains.com/docs/intellij/publishing-plugin.html#specifying-a-release-channel
        channels = providers.gradleProperty("pluginVersion").map { listOf(it.substringAfter('-', "").substringBefore('.').ifEmpty { "default" }) }
    }

    pluginVerification {
        ides {
            recommended()
        }
    }
}

// Configure Gradle Changelog Plugin - read more: https://github.com/JetBrains/gradle-changelog-plugin
changelog {
    groups.empty()
    repositoryUrl = providers.gradleProperty("pluginRepositoryUrl")
}

// Configure Gradle Kover Plugin - read more: https://kotlin.github.io/kotlinx-kover/gradle-plugin/#configuration-details
kover {
    reports {
        total {
            xml {
                onCheck = true
            }
        }
    }
}

/** Writes the index of a custom plugin repository, from which IDEs install the plugin and its updates, and copies both to the server. */
abstract class UpdatePluginsXml : DefaultTask() {
    /** The plugin.xml as it is in the ZIP: the IDE expects the same id, version and builds in both files. */
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val pluginXml: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val archiveFile: RegularFileProperty

    /** The address of the directory on the web server that holds the ZIP. */
    @get:Input
    @get:Optional
    abstract val downloadUrl: Property<String>

    /** The same directory as a local or network path. Nothing is copied without it. */
    @get:Input
    @get:Optional
    abstract val uploadDirectory: Property<String>

    @get:OutputFile
    abstract val outputFile: RegularFileProperty

    init {
        // Gradle does not know what is on the server, so always copy
        outputs.upToDateWhen { !(it as UpdatePluginsXml).uploadDirectory.isPresent }
    }

    @TaskAction
    fun write() {
        val baseUrl = downloadUrl.orNull?.trim()?.trimEnd('/')
        if (baseUrl.isNullOrEmpty()) {
            throw GradleException("Set pluginDownloadUrl to the address of the directory with the ZIP, e.g. -PpluginDownloadUrl=https://your-server/idea-plugins")
        }
        val builder = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        val source = builder.parse(pluginXml.get().asFile).documentElement
        fun child(name: String): Element = source.childNodes.let { nodes -> (0 until nodes.length).map(nodes::item) }
            .filterIsInstance<Element>().firstOrNull { it.tagName == name } ?: throw GradleException("plugin.xml has no <$name>")

        val document = builder.newDocument()
        val plugin = document.createElement("plugin")
        plugin.setAttribute("id", child("id").textContent.trim())
        plugin.setAttribute("url", "$baseUrl/${archiveFile.get().asFile.name}")
        plugin.setAttribute("version", child("version").textContent.trim())
        plugin.appendChild(document.importNode(child("idea-version"), true))
        listOf("name", "description", "change-notes").forEach { name ->
            plugin.appendChild(document.createElement(name)).textContent = child(name).textContent.trim()
        }
        document.appendChild(document.createElement("plugins")).appendChild(plugin)

        TransformerFactory.newInstance().newTransformer().apply {
            setOutputProperty(OutputKeys.INDENT, "yes")
            setOutputProperty(OutputKeys.CDATA_SECTION_ELEMENTS, "description change-notes")
            transform(DOMSource(document), StreamResult(outputFile.get().asFile))
        }
        upload()
    }

    private fun upload() {
        val path = uploadDirectory.orNull?.trim()
        if (path.isNullOrEmpty()) return
        val directory = File(path)
        if (!directory.isDirectory) {
            throw GradleException("pluginUploadDirectory is not an existing directory: $path (in gradle.properties, write network paths with slashes: //server/share/directory)")
        }
        // The ZIP first: the index must never point to a file that is not there yet
        listOf(archiveFile, outputFile).map { it.get().asFile.toPath() }.forEach { file ->
            Files.copy(file, directory.toPath().resolve(file.fileName), StandardCopyOption.REPLACE_EXISTING)
            logger.lifecycle("Copied ${file.fileName} to $directory")
        }
    }
}

tasks {
    register<UpdatePluginsXml>("updatePluginsXml") {
        group = "intellij platform"
        description = "Builds the plugin and writes updatePlugins.xml for a custom plugin repository, and copies both to pluginUploadDirectory if set."
        dependsOn(buildPlugin)
        pluginXml = patchPluginXml.flatMap { it.outputFile }
        archiveFile = buildPlugin.flatMap { it.archiveFile }
        downloadUrl = providers.gradleProperty("pluginDownloadUrl")
        uploadDirectory = providers.gradleProperty("pluginUploadDirectory")
        outputFile = layout.buildDirectory.file("distributions/updatePlugins.xml")
    }

    wrapper {
        gradleVersion = providers.gradleProperty("gradleVersion").get()
    }

    publishPlugin {
        dependsOn(patchChangelog)
    }
}

intellijPlatformTesting {
    runIde {
        register("runIdeForUiTests") {
            task {
                jvmArgumentProviders += CommandLineArgumentProvider {
                    listOf(
                        "-Drobot-server.port=8082",
                        "-Dide.mac.message.dialogs.as.sheets=false",
                        "-Djb.privacy.policy.text=<!--999.999-->",
                        "-Djb.consents.confirmation.enabled=false",
                    )
                }
            }

            plugins {
                robotServerPlugin()
            }
        }
    }
}
