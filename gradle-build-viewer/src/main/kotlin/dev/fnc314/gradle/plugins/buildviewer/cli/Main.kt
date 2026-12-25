package dev.fnc314.gradle.plugins.buildviewer.cli

import com.github.ajalt.clikt.core.main

/**
 * Main entrypoint launching [GradleBuildViewerCommand].
 *
 * @param args CLI arguments passed from the launcher script.
 */
public fun main(args: Array<String>) {
  GradleBuildViewerCommand().main(args)
}
