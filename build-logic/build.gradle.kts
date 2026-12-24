plugins {
  `kotlin-dsl`
}

dependencies {
  implementation(libs.kotlin.gradle.plugin)
  implementation(libs.kotlin.serialization.plugin)
  implementation(libs.gradle.plugin.publish)
  implementation(libs.dokka.gradle.plugin)
  implementation(libs.detekt.gradle.plugin)
}
