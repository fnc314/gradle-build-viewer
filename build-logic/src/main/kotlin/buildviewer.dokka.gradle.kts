import java.net.URI

plugins {
  id("org.jetbrains.dokka")
}

dokka {
  moduleName.set("gradle-build-viewer")
  dokkaPublications.html {
    outputDirectory.set(layout.buildDirectory.dir("dokka/html"))
  }
  pluginsConfiguration.html {
    homepageLink.set("https://gradle-build-viewer.fnc314.dev/")
  }
  dokkaSourceSets.configureEach {
    includes.from(rootProject.layout.projectDirectory.file("docs/module.md"))
    sourceLink {
      localDirectory.set(project.layout.projectDirectory.dir("src/main/kotlin"))
      remoteUrl.set(URI("https://github.com/fnc314/gradle-build-viewer/blob/main/gradle-build-viewer/src/main/kotlin"))
      remoteLineSuffix.set("#L")
    }
    externalDocumentationLinks.register("gradle") {
      url.set(URI("https://docs.gradle.org/${gradle.gradleVersion}/javadoc/"))
      packageListUrl.set(URI("https://docs.gradle.org/${gradle.gradleVersion}/javadoc/element-list"))
    }
    externalDocumentationLinks.register("kotlinx-serialization") {
      url.set(URI("https://kotlinlang.org/api/kotlinx.serialization/"))
    }
  }
}

tasks.register<Jar>("dokkaHtmlJar") {
  group = "documentation"
  description = "Packages Dokka HTML API documentation into a JAR."
  dependsOn(tasks.named("dokkaGeneratePublicationHtml"))
  from(layout.buildDirectory.dir("dokka/html"))
  archiveClassifier.set("dokka")
}

tasks.register<Sync>("buildDocsSite") {
  group = "documentation"
  description = "Generates Dokka HTML API docs and syncs them into docs/api/."
  dependsOn(tasks.named("dokkaGeneratePublicationHtml"))
  from(layout.buildDirectory.dir("dokka/html"))
  into(rootProject.layout.projectDirectory.dir("docs/api"))
}
