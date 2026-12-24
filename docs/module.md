# Module gradle-build-viewer

Gradle plugins for self-reporting, aggregating, and serving composite Gradle build metadata as JSON.

# Package dev.fnc314.gradle.plugins.buildviewer.model

Serializable data models representing workspace build reports, included builds, projects, extensions, dependencies, and tasks.

# Package dev.fnc314.gradle.plugins.buildviewer.settings

Gradle `Settings` plugin capturing composite `includeBuild(...)` topology and optional project auto-application.

# Package dev.fnc314.gradle.plugins.buildviewer.project

Gradle `Project` and Root plugins for emitting `project-report.json`, aggregating `workspace-report.json`, and serving reports over loopback HTTP.
