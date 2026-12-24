import org.gradle.api.artifacts.VersionCatalogsExtension

plugins {
  id("org.jetbrains.kotlin.jvm")
  id("org.jetbrains.kotlin.plugin.serialization")
}

private val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")
private val jdkVersion = libs.findVersion("jdk").get().requiredVersion.toInt()

kotlin {
  explicitApi()
  jvmToolchain(jdkVersion)
}

tasks.withType<Test>().configureEach {
  useJUnitPlatform()
}
