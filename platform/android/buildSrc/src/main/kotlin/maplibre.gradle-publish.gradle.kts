import com.android.build.api.dsl.LibraryExtension
import com.android.build.api.variant.LibraryAndroidComponentsExtension
import org.gradle.api.Task
import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.external.javadoc.StandardJavadocDocletOptions
import org.gradle.kotlin.dsl.get
import java.util.Locale

plugins {
    `maven-publish`
    signing
    id("com.android.library")
    id("com.vanniktech.maven.publish.base")
    id("maplibre.artifact-settings")
}

val androidComponents = extensions.getByType<LibraryAndroidComponentsExtension>()
val androidLibrary = extensions.getByType<LibraryExtension>()

androidLibrary.publishing {
    singleVariant("vulkanRelease")
    singleVariant("vulkanDebug")
    singleVariant("openglRelease")
    singleVariant("openglDebug")
    singleVariant("multiBackendRelease")
    singleVariant("multiBackendDebug")
}

afterEvaluate {
    mavenPublishing {
        publishToMavenCentral(true)
        // D-ICE fork: signing needs the release keys, which fork builds do not
        // have. Only require it when a key is actually configured.
        if (project.findProperty("signingInMemoryKey") != null || project.findProperty("signing.keyId") != null) {
            signAllPublications()
        }
    }
}

// D-ICE fork: publish to a GitLab Maven Package Registry.
//   ./gradlew :MapLibreAndroid:publishVulkanreleasePublicationToGitLabRepository \
//       -Pmaplibre.abis="arm64-v8a armeabi-v7a" -Pmaplibre.noPrefab=true \
//       -PgitlabMavenUrl=https://<host>/api/v4/projects/<id-or-path>/packages/maven \
//       -PgitlabMavenTokenName=Deploy-Token|Private-Token|Job-Token \
//       -PgitlabMavenToken=<token>
// (each -P can also come from the environment: GITLAB_MAVEN_URL / GITLAB_MAVEN_TOKEN_NAME / GITLAB_MAVEN_TOKEN)
fun gitlabSetting(property: String, env: String): String? =
    (project.findProperty(property) as String?) ?: System.getenv(env)

gitlabSetting("gitlabMavenUrl", "GITLAB_MAVEN_URL")?.let { gitlabUrl ->
    publishing {
        repositories {
            maven {
                name = "GitLab"
                url = uri(gitlabUrl)
                credentials(HttpHeaderCredentials::class) {
                    name = gitlabSetting("gitlabMavenTokenName", "GITLAB_MAVEN_TOKEN_NAME") ?: "Deploy-Token"
                    value = gitlabSetting("gitlabMavenToken", "GITLAB_MAVEN_TOKEN")
                }
                authentication {
                    create<HttpHeaderAuthentication>("header")
                }
            }
        }
    }
}

// Configure task dependencies after all tasks are created
gradle.projectsEvaluated {
    // Explicitly configure publish tasks to depend on their corresponding signing tasks
    // This fixes Gradle's implicit dependency validation warnings
    // Since some publications may share components (e.g., defaultdebug and opengldebug both use openglDebug),
    // we ensure all signing tasks complete before any publish task
    tasks.filter { it.name.startsWith("publish") && it.name.endsWith("PublicationToMavenCentralRepository") }.forEach { publishTask ->
        tasks.filter { it.name.startsWith("sign") && it.name.endsWith("Publication") }.forEach { signingTask ->
            publishTask.dependsOn(signingTask)
        }
    }
}

tasks.register<Javadoc>("androidJavadocs") {
    source = fileTree("src/main/java")
    classpath = files()
    isFailOnError = false
}

tasks.register<Jar>("androidJavadocsJar") {
    archiveClassifier.set("javadoc")
    from(tasks.named("androidJavadocs", Javadoc::class.java).map { it.destinationDir!! })
    dependsOn(tasks.named("androidJavadocs"))
}

tasks.register<Jar>("androidSourcesJar") {
    archiveClassifier.set("sources")
    from("src/main/java")
}

tasks.withType<Javadoc>().configureEach {
    options.encoding = "UTF-8"
    (options as StandardJavadocDocletOptions).apply {
        charSet = "UTF-8"
        docEncoding = "UTF-8"
    }
}

artifacts {
    add("archives", tasks.named("androidSourcesJar"))
    add("archives", tasks.named("androidJavadocsJar"))
}

project.logger.lifecycle(project.extra["versionName"].toString())

version = project.extra["versionName"] as String
group = project.extra["mapLibreArtifactGroupId"] as String

fun configureMavenPublication(
    renderer: String,
    publicationName: String,
    artifactIdPostfix: String,
    descriptionPostfix: String,
    buildType: String = "Release"
) {
    publishing {
        publications {
            create<MavenPublication>(publicationName) {
                groupId = project.group.toString()
                artifactId = "${project.extra["mapLibreArtifactId"]}$artifactIdPostfix"
                version = project.version.toString()

                val componentName = "${renderer}${buildType}"
                val component = components.findByName(componentName)
                    ?: components.find { it.name.equals(componentName, ignoreCase = true) }
                if (component != null) {
                    from(component)
                } else {
                    project.logger.warn(
                        "Skipping publication '$publicationName' because component '$componentName' was not found. " +
                            "Available components: ${components.map { it.name }.sorted()}"
                    )
                }

                pom {
                    name.set("${project.extra["mapLibreArtifactTitle"]}$descriptionPostfix")
                    description.set("${project.extra["mapLibreArtifactTitle"]}$descriptionPostfix")
                    url.set(project.extra["mapLibreArtifactUrl"].toString())
                    licenses {
                        license {
                            name.set(project.extra["mapLibreArtifactLicenseName"].toString())
                            url.set(project.extra["mapLibreArtifactLicenseUrl"].toString())
                        }
                    }
                    developers {
                        developer {
                            id.set(project.extra["mapLibreDeveloperId"].toString())
                            name.set(project.extra["mapLibreDeveloperName"].toString())
                            email.set("team@maplibre.org")
                        }
                    }
                    scm {
                        connection.set(project.extra["mapLibreArtifactScmUrl"].toString())
                        developerConnection.set(project.extra["mapLibreArtifactScmUrl"].toString())
                        url.set(project.extra["mapLibreArtifactUrl"].toString())
                    }
                }
            }
        }
    }
}

afterEvaluate {
    configureMavenPublication("vulkan", "defaultrelease", "", "")
    configureMavenPublication("vulkan", "defaultdebug", "-debug", " (Debug)", "Debug")
    configureMavenPublication("vulkan", "vulkanrelease", "-vulkan", "(Vulkan)")
    configureMavenPublication("vulkan", "vulkandebug", "-vulkan-debug", "(Vulkan, Debug)", "Debug")
    // Right now this is the same as the first, but in the future we might release a major version
    // which defaults to Vulkan (or has support for multiple backends). We will keep using only
    // OpenGL ES with this artifact ID if that happens.
    configureMavenPublication("opengl", "openglrelease", "-opengl", " (OpenGL ES)")
    configureMavenPublication("opengl", "opengldebug", "-opengl-debug", " (OpenGL ES, Debug)", "Debug")
    configureMavenPublication("multiBackend", "multibackendrelease", "-vulkan-opengl", " (Vulkan + OpenGL ES)")
    configureMavenPublication("multiBackend", "multibackenddebug", "-vulkan-opengl-debug", " (Vulkan + OpenGL ES, Debug)", "Debug")
}

// Wire per-variant compile classpaths into the Javadoc task.
// Replaces the removed `android.libraryVariants` API with the new AndroidComponents API,
// looking up the generated JavaCompile task by its conventional name.
androidComponents.onVariants { variant ->
    val capitalizedName = variant.name.replaceFirstChar {
        if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString()
    }
    val javaCompileTaskName = "compile${capitalizedName}JavaWithJavac"

    tasks.named("androidJavadocs", Javadoc::class.java).configure {
        val javaCompile = tasks.named(javaCompileTaskName, JavaCompile::class.java)
        dependsOn(javaCompile)
        doFirst {
            classpath = classpath.plus(files(javaCompile.get().classpath))
        }
    }
}
